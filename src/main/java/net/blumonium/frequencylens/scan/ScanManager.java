package net.blumonium.frequencylens.scan;

import com.buuz135.functionalstorage.block.tile.EnderDrawerTile;
import net.blumonium.frequencylens.FrequencyLens;
import net.blumonium.frequencylens.LensConfig;
import net.blumonium.frequencylens.item.LensData;
import net.blumonium.frequencylens.network.HighlightChannel;
import net.blumonium.frequencylens.network.HighlightDrawersPacket;
import net.blumonium.frequencylens.network.LensNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Owns every running scan. While a player holds a lens (either hand), both highlight channels are kept
 * fresh: the linked frequency, and the item search for the lens's filter. A slice of each scan runs per
 * server tick, and results go to the client, which only draws them while a matching lens is held.
 */
@Mod.EventBusSubscriber(modid = FrequencyLens.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ScanManager {
    private static final Map<UUID, PlayerState> STATES = new HashMap<>();

    /** Per-player scan bookkeeping. */
    private static final class PlayerState {
        final EnumMap<HighlightChannel, ScanJob> jobs = new EnumMap<>(HighlightChannel.class);
        /** Key (frequency or item id) of the scan currently being kept fresh. */
        final EnumMap<HighlightChannel, String> activeKey = new EnumMap<>(HighlightChannel.class);
        /** Key the client was last told about, so "searching" is only sent for a new key. */
        final EnumMap<HighlightChannel, String> sentKey = new EnumMap<>(HighlightChannel.class);
        final EnumMap<HighlightChannel, Long> nextRefresh = new EnumMap<>(HighlightChannel.class);
        /** Item whose search result was last announced in the action bar. */
        @Nullable String announcedItem;

        void reset(HighlightChannel channel) {
            jobs.remove(channel);
            activeKey.remove(channel);
            nextRefresh.remove(channel);
        }
    }

    private ScanManager() {
    }

    // ---- public API ------------------------------------------------------------------------------

    /** Called when the filter is (re)set in the menu: restart the search and announce its result. */
    public static void startItemSearch(ServerPlayer player, ItemStack filter) {
        PlayerState state = state(player);
        state.reset(HighlightChannel.ITEM_SEARCH);
        state.announcedItem = null;
        // The next server tick sees the held lens's new filter and starts the scan.
    }

    /** Called when the filter is cleared in the menu. */
    public static void clearItemSearch(ServerPlayer player) {
        PlayerState state = state(player);
        state.reset(HighlightChannel.ITEM_SEARCH);
        state.sentKey.remove(HighlightChannel.ITEM_SEARCH);
        state.announcedItem = null;
        LensNetwork.sendTo(player, HighlightDrawersPacket.clear(HighlightChannel.ITEM_SEARCH));
    }

    public static String itemKey(Item item) {
        return String.valueOf(ForgeRegistries.ITEMS.getKey(item));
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
                            (drawer, drawerFrequency) -> drawerFrequency.equals(frequency)));

            ItemStack filter = LensData.heldFilter(player);
            String itemKey = filter.isEmpty() ? null : itemKey(filter.getItem());
            keepFresh(player, state, HighlightChannel.ITEM_SEARCH, itemKey, now,
                    () -> itemSearch(player, itemKey, filter.getItem()));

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
            LensNetwork.sendTo(player, HighlightDrawersPacket.searching(channel, heldKey));
        }
    }

    private static ScanJob itemSearch(ServerPlayer player, String key, Item item) {
        Map<String, Boolean> cache = new HashMap<>();
        return new ScanJob(HighlightChannel.ITEM_SEARCH, key, player.level().dimension(),
                player.blockPosition(), chunkRadius(player),
                (drawer, frequency) -> cache.computeIfAbsent(frequency, f -> contains(drawer, item)));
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
            LensNetwork.sendTo(player, job.result());
            state.nextRefresh.put(job.channel(), now + LensConfig.REFRESH_TICKS.get());
            if (job.channel() == HighlightChannel.ITEM_SEARCH && !job.key().equals(state.announcedItem)) {
                state.announcedItem = job.key();
                announceItemSearch(player, job);
            }
        }
    }

    private static void announceItemSearch(ServerPlayer player, ScanJob job) {
        ResourceLocation id = ResourceLocation.tryParse(job.key());
        Item item = id == null ? null : ForgeRegistries.ITEMS.getValue(id);
        Component name = item == null ? Component.literal(job.key()) : new ItemStack(item).getHoverName();
        Component message = job.foundCount() == 0
                ? Component.translatable("message.frequencylens.search_none", name).withStyle(ChatFormatting.GRAY)
                : Component.translatable("message.frequencylens.search_found", name,
                        LensData.count("ender_drawers", job.foundCount()).withStyle(ChatFormatting.GOLD),
                        LensData.count("frequencies", job.frequencyCount()).withStyle(ChatFormatting.GOLD))
                        .withStyle(ChatFormatting.YELLOW);
        player.displayClientMessage(message, true);
    }

    private static boolean contains(EnderDrawerTile drawer, Item item) {
        IItemHandler storage = drawer.getStorage();
        if (storage == null) {
            return false;
        }
        for (int slot = 0; slot < storage.getSlots(); slot++) {
            ItemStack stack = storage.getStackInSlot(slot);
            if (!stack.isEmpty() && stack.is(item)) {
                return true;
            }
        }
        return false;
    }

    private static int chunkRadius(ServerPlayer player) {
        return player.server.getPlayerList().getViewDistance();
    }

    private static PlayerState state(ServerPlayer player) {
        return STATES.computeIfAbsent(player.getUUID(), id -> new PlayerState());
    }
}
