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

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Owns every running scan. Runs a slice of each scan per server tick, keeps the linked-frequency
 * highlight fresh while a player holds a linked lens, and sends results to clients.
 */
@Mod.EventBusSubscriber(modid = FrequencyLens.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ScanManager {
    private static final Map<UUID, EnumMap<HighlightChannel, ScanJob>> JOBS = new HashMap<>();
    private static final Map<UUID, String> LAST_FREQUENCY = new HashMap<>();
    private static final Map<UUID, Long> NEXT_FREQUENCY_REFRESH = new HashMap<>();

    private ScanManager() {
    }

    // ---- public API ------------------------------------------------------------------------------

    /** Starts (or restarts) a search for drawers whose frequency contains {@code filter}'s item. */
    public static void startItemSearch(ServerPlayer player, ItemStack filter) {
        Item item = filter.getItem();
        String key = itemKey(item);
        Map<String, Boolean> cache = new HashMap<>();
        ScanJob job = new ScanJob(HighlightChannel.ITEM_SEARCH, key, player.level().dimension(),
                player.blockPosition(), chunkRadius(player),
                (drawer, frequency) -> cache.computeIfAbsent(frequency, f -> contains(drawer, item)));
        jobs(player).put(HighlightChannel.ITEM_SEARCH, job);
        LensNetwork.sendTo(player, HighlightDrawersPacket.searching(HighlightChannel.ITEM_SEARCH, key));
    }

    /** Cancels any item search and tells the client to drop its item-search highlights. */
    public static void clearItemSearch(ServerPlayer player) {
        jobs(player).remove(HighlightChannel.ITEM_SEARCH);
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
            updateFrequencyScan(player, now);
            runJobs(player, now);
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            resumeItemSearch(player);
        }
    }

    @SubscribeEvent
    public static void onChangeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            jobs(player).clear();
            LAST_FREQUENCY.remove(player.getUUID());
            resumeItemSearch(player);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        JOBS.remove(id);
        LAST_FREQUENCY.remove(id);
        NEXT_FREQUENCY_REFRESH.remove(id);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        JOBS.clear();
        LAST_FREQUENCY.clear();
        NEXT_FREQUENCY_REFRESH.clear();
    }

    // ---- internals -------------------------------------------------------------------------------

    private static void updateFrequencyScan(ServerPlayer player, long now) {
        UUID id = player.getUUID();
        String held = LensData.heldFrequency(player);
        EnumMap<HighlightChannel, ScanJob> jobs = jobs(player);
        if (held == null) {
            jobs.remove(HighlightChannel.FREQUENCY);
            LAST_FREQUENCY.remove(id);
            return;
        }
        boolean changed = !held.equals(LAST_FREQUENCY.get(id));
        boolean running = jobs.containsKey(HighlightChannel.FREQUENCY);
        if (changed || (!running && now >= NEXT_FREQUENCY_REFRESH.getOrDefault(id, 0L))) {
            jobs.put(HighlightChannel.FREQUENCY, new ScanJob(HighlightChannel.FREQUENCY, held,
                    player.level().dimension(), player.blockPosition(), chunkRadius(player),
                    (drawer, frequency) -> frequency.equals(held)));
            LAST_FREQUENCY.put(id, held);
        }
    }

    private static void runJobs(ServerPlayer player, long now) {
        EnumMap<HighlightChannel, ScanJob> jobs = JOBS.get(player.getUUID());
        if (jobs == null || jobs.isEmpty()) {
            return;
        }
        ServerLevel level = player.serverLevel();
        int budget = LensConfig.SCAN_CHUNKS_PER_TICK.get();
        Iterator<ScanJob> iterator = jobs.values().iterator();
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
            if (job.channel() == HighlightChannel.FREQUENCY) {
                NEXT_FREQUENCY_REFRESH.put(player.getUUID(), now + LensConfig.FREQUENCY_REFRESH_TICKS.get());
            } else {
                reportItemSearch(player, job);
            }
        }
    }

    private static void reportItemSearch(ServerPlayer player, ScanJob job) {
        Item item = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse(job.key()));
        Component name = item == null ? Component.literal(job.key()) : new ItemStack(item).getHoverName();
        Component message = job.foundCount() == 0
                ? Component.translatable("message.frequencylens.search_none", name).withStyle(ChatFormatting.GRAY)
                : Component.translatable("message.frequencylens.search_found", name,
                        Component.literal(Integer.toString(job.foundCount())).withStyle(ChatFormatting.GOLD),
                        Component.literal(Integer.toString(job.frequencyCount())).withStyle(ChatFormatting.GOLD))
                        .withStyle(ChatFormatting.YELLOW);
        player.displayClientMessage(message, true);
    }

    /** Re-runs the item search for the first lens in the inventory that has a filter set. */
    private static void resumeItemSearch(ServerPlayer player) {
        for (ItemStack stack : player.getInventory().items) {
            if (LensData.isLens(stack)) {
                ItemStack filter = LensData.getFilter(stack);
                if (!filter.isEmpty()) {
                    startItemSearch(player, filter);
                    return;
                }
            }
        }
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

    private static EnumMap<HighlightChannel, ScanJob> jobs(ServerPlayer player) {
        return JOBS.computeIfAbsent(player.getUUID(), id -> new EnumMap<>(HighlightChannel.class));
    }
}
