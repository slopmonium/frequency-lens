package net.blumonium.frequencylens.activity;

import com.buuz135.functionalstorage.block.tile.CompactingDrawerTile;
import com.buuz135.functionalstorage.block.tile.DrawerTile;
import com.buuz135.functionalstorage.block.tile.EnderDrawerTile;
import com.buuz135.functionalstorage.block.tile.SimpleCompactingDrawerTile;
import com.buuz135.functionalstorage.inventory.EnderInventoryHandler;
import net.blumonium.frequencylens.FrequencyLens;
import net.blumonium.frequencylens.network.ActivityPacket;
import net.blumonium.frequencylens.network.HighlightTarget;
import net.blumonium.frequencylens.network.LensNetwork;
import net.blumonium.frequencylens.scan.ScanManager;
import net.blumonium.frequencylens.settings.LensSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Activity arrows: which highlighted storages items or fluids are moving into or out of, per block.
 *
 * <p>Only the storages a player's lens is highlighting (with the setting on) are watched. The hooks in
 * {@code net.blumonium.frequencylens.mixin} report each real (not simulated) move:
 * <ul>
 *     <li>A normal drawer has its own inventory, so a move in it belongs to that drawer, however it got there
 *     (pipe, hopper, controller, player, upgrade).</li>
 *     <li>Ender Drawers on one frequency share one inventory, so a move in it is pinned to the drawer it went
 *     through: the block whose capability a pipe used, the drawer a storage controller picked from its linked
 *     drawers, the drawer a player clicked, or the drawer whose upgrade ran. That drawer is the "context",
 *     set around those calls.</li>
 *     <li>A GregTech Ender Link cover reports what its own transfer moved into or out of its channel.</li>
 * </ul>
 * Everything here runs on the server thread; hooks on any other thread (the client's copies of the same
 * classes) are ignored.
 */
@Mod.EventBusSubscriber(modid = FrequencyLens.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ActivityTracker {
    /** Something moved into the storage. */
    public static final int IN = 1;
    /** Something moved out of the storage. */
    public static final int OUT = 2;
    /** How long an arrow stays after the last move it saw, in ticks. */
    static final int SHOW_TICKS = 60;
    /** How often watch lists are refreshed and arrows sent, in ticks. */
    private static final int UPDATE_TICKS = 10;
    /** How often the drawer-inventory lookup is rebuilt even if nothing changed (drawers get replaced). */
    private static final int REBUILD_TICKS = 100;

    /** A watched storage: a whole block, or the cover on one face of it. */
    record Key(ResourceKey<Level> dimension, BlockPos pos, @Nullable Direction face) {
    }

    /** When something last moved in and out, in server ticks. */
    private static final class Activity {
        long lastIn = Long.MIN_VALUE / 2;
        long lastOut = Long.MIN_VALUE / 2;

        int flags(long now) {
            return (now - lastIn <= SHOW_TICKS ? IN : 0) | (now - lastOut <= SHOW_TICKS ? OUT : 0);
        }
    }

    private static boolean enabled;
    @Nullable
    private static Thread serverThread;
    private static long tick;
    private static Map<Key, Activity> watched = new HashMap<>();
    /** A watched normal drawer's own inventory, to the drawer. */
    private static final Map<Object, Key> drawerInventories = new IdentityHashMap<>();
    /** Drawers whose code is running right now (innermost first): see the class comment. */
    private static final ArrayDeque<BlockEntity> context = new ArrayDeque<>();
    /** What each player was last sent, so unchanged arrows aren't sent again. */
    private static final Map<UUID, List<ActivityPacket.Entry>> sent = new HashMap<>();

    private ActivityTracker() {
    }

    // ---- hooks -----------------------------------------------------------------------------------

    /** Whether moves should be recorded right now: on the server thread, while some lens is watching. */
    public static boolean active() {
        return enabled && Thread.currentThread() == serverThread;
    }

    /**
     * An Ender Drawer's code starts running: moves in its shared inventory belong to it until {@link #exit}.
     * Does nothing while no lens is watching. That can only change at the end of a server tick, when no
     * drawer is running, so every enter that was recorded is matched by its exit.
     */
    public static void enter(BlockEntity drawer) {
        if (active()) {
            context.push(drawer);
        }
    }

    public static void exit() {
        if (active() && !context.isEmpty()) {
            context.pop();
        }
    }

    /** A Functional Storage inventory really moved items in or out. */
    public static void itemsMoved(Object inventory, boolean in) {
        if (!active()) {
            return;
        }
        Key key = drawerInventories.get(inventory);
        if (key == null) {
            key = enderDrawerInContext(inventory);
        }
        if (key != null) {
            mark(key, in);
        }
    }

    /** Whether the cover on {@code face} of {@code pos} is watched (so it is worth measuring a transfer). */
    public static boolean isWatched(@Nullable Level level, BlockPos pos, Direction face) {
        return level != null && active() && watched.containsKey(new Key(level.dimension(), pos, face));
    }

    /** A cover's transfer moved something into ({@code in}) or out of its channel. */
    public static void coverMoved(Level level, BlockPos pos, Direction face, boolean in) {
        if (active()) {
            mark(new Key(level.dimension(), pos, face), in);
        }
    }

    /**
     * For a move in an Ender Drawer's shared inventory: the drawer it went through, if one on that frequency
     * is running.
     */
    @Nullable
    private static Key enderDrawerInContext(Object inventory) {
        if (!(inventory instanceof EnderInventoryHandler shared)) {
            return null;
        }
        BlockEntity current = context.peek();
        if (current instanceof EnderDrawerTile drawer && drawer.getLevel() != null
                && Objects.equals(drawer.getFrequency(), shared.getFrequency())) {
            return new Key(drawer.getLevel().dimension(), drawer.getBlockPos(), null);
        }
        return null;
    }

    private static void mark(Key key, boolean in) {
        Activity activity = watched.get(key);
        if (activity != null) {
            if (in) {
                activity.lastIn = tick;
            } else {
                activity.lastOut = tick;
            }
        }
    }

    // ---- bookkeeping -----------------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            serverThread = Thread.currentThread();
            tick = event.getServer().getTickCount();
            // A hook that threw leaves its drawer behind; nothing is running between ticks.
            context.clear();
            return;
        }
        if (tick % UPDATE_TICKS == 0) {
            update(event.getServer());
        }
    }

    /** Refreshes what is watched (what each player's lens highlights) and sends each player its arrows. */
    private static void update(MinecraftServer server) {
        Map<Key, Activity> next = new HashMap<>();
        Map<ServerPlayer, List<Key>> watching = new LinkedHashMap<>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!LensSettings.ACTIVITY.isOnForHeldLens(player)) {
                send(player, List.of());
                continue;
            }
            ResourceKey<Level> dimension = player.level().dimension();
            List<Key> keys = new ArrayList<>();
            for (HighlightTarget target : ScanManager.highlighted(player)) {
                Key key = new Key(dimension, target.pos(), target.face());
                keys.add(key);
                next.computeIfAbsent(key, k -> watched.getOrDefault(k, new Activity()));
            }
            watching.put(player, keys);
        }
        boolean changed = !next.keySet().equals(watched.keySet());
        watched = next;
        enabled = !watched.isEmpty();
        if (changed || tick % REBUILD_TICKS == 0) {
            findDrawerInventories(server);
        }
        watching.forEach((player, keys) -> {
            Map<Key, ActivityPacket.Entry> entries = new LinkedHashMap<>();
            for (Key key : keys) {
                int flags = watched.get(key).flags(tick);
                if (flags != 0) {
                    entries.putIfAbsent(key, new ActivityPacket.Entry(key.pos(), key.face(), flags));
                }
            }
            send(player, List.copyOf(entries.values()));
        });
    }

    private static void findDrawerInventories(MinecraftServer server) {
        drawerInventories.clear();
        for (Key key : watched.keySet()) {
            if (key.face() != null) {
                continue;
            }
            ServerLevel level = server.getLevel(key.dimension());
            if (level == null || !level.isLoaded(key.pos())) {
                continue;
            }
            BlockEntity blockEntity = level.getBlockEntity(key.pos());
            if (blockEntity instanceof DrawerTile drawer) {
                drawerInventories.put(drawer.getStorage(), key);
            } else if (blockEntity instanceof CompactingDrawerTile drawer) {
                drawerInventories.put(drawer.getStorage(), key);
            } else if (blockEntity instanceof SimpleCompactingDrawerTile drawer) {
                drawerInventories.put(drawer.getStorage(), key);
            }
        }
    }

    private static void send(ServerPlayer player, List<ActivityPacket.Entry> entries) {
        List<ActivityPacket.Entry> last = sent.getOrDefault(player.getUUID(), List.of());
        if (!last.equals(entries)) {
            sent.put(player.getUUID(), entries);
            LensNetwork.sendTo(player, new ActivityPacket(entries));
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        sent.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        enabled = false;
        serverThread = null;
        watched = new HashMap<>();
        drawerInventories.clear();
        context.clear();
        sent.clear();
    }
}
