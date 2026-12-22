package net.blumonium.frequencylens.scan;

import net.blumonium.frequencylens.FrequencyLens;
import net.blumonium.frequencylens.LensConfig;
import net.blumonium.frequencylens.item.LensData;
import net.blumonium.frequencylens.network.HighlightChannel;
import net.blumonium.frequencylens.network.HighlightPacket;
import net.blumonium.frequencylens.network.HighlightTarget;
import net.blumonium.frequencylens.network.LensNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Owns every running scan. While a player holds a lens (either hand), both highlight channels are kept
 * fresh: the linked frequency, and the search for the lens's item or fluid filter over the storage kinds
 * the lens has switched on. A slice of each scan runs per server tick, and results go to the client,
 * which only draws them while a matching lens is held.
 */
@Mod.EventBusSubscriber(modid = FrequencyLens.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ScanManager {
    private static final Map<UUID, PlayerState> STATES = new HashMap<>();

    /** Per-player scan bookkeeping. */
    private static final class PlayerState {
        final EnumMap<HighlightChannel, ScanJob> jobs = new EnumMap<>(HighlightChannel.class);
        /** Key (frequency or search key) of the scan currently being kept fresh. */
        final EnumMap<HighlightChannel, String> activeKey = new EnumMap<>(HighlightChannel.class);
        /** Key the client was last told about, so "searching" is only sent for a new key. */
        final EnumMap<HighlightChannel, String> sentKey = new EnumMap<>(HighlightChannel.class);
        final EnumMap<HighlightChannel, Long> nextRefresh = new EnumMap<>(HighlightChannel.class);
        /** The last finished scan's targets, which the client is drawing while the lens is held. */
        final EnumMap<HighlightChannel, List<HighlightTarget>> results = new EnumMap<>(HighlightChannel.class);
        /** Search whose result was last announced in the action bar. */
        @Nullable String announcedSearch;

        void reset(HighlightChannel channel) {
            jobs.remove(channel);
            activeKey.remove(channel);
            nextRefresh.remove(channel);
            results.remove(channel);
        }
    }

    private ScanManager() {
    }

    // ---- public API ------------------------------------------------------------------------------

    /**
     * Called when the lens's filter or searched kinds change in the menu: restart the search and announce
     * its result. When there is nothing left to search for, tell the client to drop the old result.
     */
    public static void restartSearch(ServerPlayer player, boolean hasFilter) {
        PlayerState state = state(player);
        state.reset(HighlightChannel.SEARCH);
        state.announcedSearch = null;
        if (!hasFilter) {
            state.sentKey.remove(HighlightChannel.SEARCH);
            LensNetwork.sendTo(player, HighlightPacket.clear(HighlightChannel.SEARCH));
        }
        // Otherwise the next server tick sees the held lens's new settings and starts the scan.
    }

    /**
     * What the player's held lens highlights right now, in the player's dimension: the targets of both
     * channels' last finished scans (a storage in both is listed twice).
     */
    public static List<HighlightTarget> highlighted(ServerPlayer player) {
        PlayerState state = STATES.get(player.getUUID());
        if (state == null || state.results.isEmpty()) {
            return List.of();
        }
        List<HighlightTarget> targets = new ArrayList<>();
        state.results.values().forEach(targets::addAll);
        return targets;
    }

    // ---- events ----------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        MinecraftServer server = event.getServer();
        long now = server.getTickCount();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            PlayerState state = state(player);

            String frequency = LensData.heldFrequency(player);
            keepFresh(player, state, HighlightChannel.FREQUENCY, frequency, now,
                    () -> new ScanJob(HighlightChannel.FREQUENCY, frequency, player.level().dimension(),
                            player.blockPosition(), chunkRadius(player),
                            candidate -> candidate.shared() && candidate.frequency().equals(frequency)));

            ItemStack lens = LensData.heldSearchLens(player);
            LensFilter filter = lens.isEmpty() ? null : LensData.getFilter(lens);
            int sources = lens.isEmpty() ? 0 : LensData.enabledSources(lens);
            String searchKey = filter == null ? null : LensData.searchKey(filter, sources);
            keepFresh(player, state, HighlightChannel.SEARCH, searchKey, now,
                    () -> search(player, searchKey, filter, sources));

            runJobs(player, state, now);
        }
    }

    @SubscribeEvent
    public static void onChangeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        // Results are per dimension; start over so a held lens rescans the new one straight away.
        STATES.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        STATES.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        STATES.clear();
    }

    // ---- internals -------------------------------------------------------------------------------

    /**
     * Keeps one channel's scan in step with what the player is holding. Nothing held: stop scanning
     * (the client stops drawing on its own). Held: rescan when the key changes or the refresh is due.
     */
    private static void keepFresh(ServerPlayer player, PlayerState state, HighlightChannel channel,
                                  @Nullable String heldKey, long now, Supplier<ScanJob> newJob) {
        if (heldKey == null) {
            state.reset(channel);
            return;
        }
        boolean changed = !heldKey.equals(state.activeKey.get(channel));
        boolean due = !state.jobs.containsKey(channel) && now >= state.nextRefresh.getOrDefault(channel, 0L);
        if (!changed && !due) {
            return;
        }
        state.jobs.put(channel, newJob.get());
        state.activeKey.put(channel, heldKey);
        if (!Objects.equals(state.sentKey.get(channel), heldKey)) {
            state.sentKey.put(channel, heldKey);
            LensNetwork.sendTo(player, HighlightPacket.searching(channel, heldKey));
        }
    }

    private static ScanJob search(ServerPlayer player, String key, LensFilter filter, int sources) {
        // Storages on one frequency share their contents, so each frequency is only checked once per scan.
        // Normal drawers don't share anything, so each one is checked itself.
        Map<String, Boolean> cache = new HashMap<>();
        return new ScanJob(HighlightChannel.SEARCH, key, player.level().dimension(),
                player.blockPosition(), chunkRadius(player),
                candidate -> (sources & candidate.type().bit()) != 0
                        && candidate.type().canHold(filter.kind())
                        && (candidate.shared()
                        ? cache.computeIfAbsent(candidate.frequency(), f -> holds(candidate, filter))
                        : holds(candidate, filter)));
    }

    private static boolean holds(Candidate candidate, LensFilter filter) {
        try {
            return candidate.contents().test(filter);
        } catch (RuntimeException e) {
            // Another mod's storage can throw while reporting its contents; skip it instead of stopping the scan.
            FrequencyLens.LOGGER.debug("Could not read the contents of {} at {}", candidate.type(), candidate.pos(), e);
            return false;
        }
    }

    private static void runJobs(ServerPlayer player, PlayerState state, long now) {
        if (state.jobs.isEmpty()) {
            return;
        }
        ServerLevel level = player.serverLevel();
        int budget = LensConfig.SCAN_CHUNKS_PER_TICK.get();
        Iterator<ScanJob> iterator = state.jobs.values().iterator();
        while (iterator.hasNext()) {
            ScanJob job = iterator.next();
            if (!job.dimension().equals(level.dimension())) {
                iterator.remove();
                continue;
            }
            if (!job.step(level, budget)) {
                continue;
            }
            iterator.remove();
            HighlightPacket result = job.result();
            state.results.put(job.channel(), result.targets());
            LensNetwork.sendTo(player, result);
            state.nextRefresh.put(job.channel(), now + LensConfig.REFRESH_TICKS.get());
            if (job.channel() == HighlightChannel.SEARCH && !job.key().equals(state.announcedSearch)) {
                state.announcedSearch = job.key();
                announceSearch(player, job);
            }
        }
    }

    private static void announceSearch(ServerPlayer player, ScanJob job) {
        String filterKey = job.key().substring(0, Math.max(0, job.key().lastIndexOf('@')));
        LensFilter filter = LensFilter.parse(filterKey);
        Component name = filter == null ? Component.literal(filterKey) : filter.displayName();
        Component message = job.foundCount() == 0
                ? Component.translatable("message.frequencylens.search_none", name).withStyle(ChatFormatting.GRAY)
                : job.frequencyCount() == 0
                ? Component.translatable("message.frequencylens.search_found_places", name,
                        LensData.count("places", job.foundCount()).withStyle(ChatFormatting.GOLD))
                        .withStyle(ChatFormatting.YELLOW)
                : Component.translatable("message.frequencylens.search_found", name,
                        LensData.count("places", job.foundCount()).withStyle(ChatFormatting.GOLD),
                        LensData.count("frequencies", job.frequencyCount()).withStyle(ChatFormatting.GOLD))
                        .withStyle(ChatFormatting.YELLOW);
        player.displayClientMessage(message, true);
    }

    private static int chunkRadius(ServerPlayer player) {
        return player.server.getPlayerList().getViewDistance();
    }

    private static PlayerState state(ServerPlayer player) {
        return STATES.computeIfAbsent(player.getUUID(), id -> new PlayerState());
    }
}
