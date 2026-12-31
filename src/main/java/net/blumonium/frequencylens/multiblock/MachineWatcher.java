package net.blumonium.frequencylens.multiblock;

import net.blumonium.frequencylens.FrequencyLens;
import net.blumonium.frequencylens.multiblock.MultiblockInspector.Observation;
import net.blumonium.frequencylens.network.LensNetwork;
import net.blumonium.frequencylens.network.MachineReportPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Watches the running machine each player has the report of on screen, and updates that every second with what holds
 * the machine back, judged by everything seen since the click. It reads a few numbers a tick and does the working out
 * once a second.
 */
@Mod.EventBusSubscriber(modid = FrequencyLens.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MachineWatcher {
    private static final int UPDATE_TICKS = 20;
    private static final int MAX_DISTANCE = 64;

    private static final Map<UUID, Watch> WATCHES = new HashMap<>();
    private static int lastId;

    private static final class Watch {
        final int id = ++lastId;
        final ResourceKey<Level> dimension;
        final BlockPos controller;
        final Component name;
        final Observation observation;
        int ticks;
        /** What the player sees; it stays when the machine is gone. */
        MachineReport last;

        Watch(ResourceKey<Level> dimension, BlockPos controller, Component name, Observation observation) {
            this.dimension = dimension;
            this.controller = controller;
            this.name = name;
            this.observation = observation;
        }
    }

    private MachineWatcher() {
    }

    public static void start(ServerPlayer player, BlockPos controller, Component name, Observation observation) {
        Watch watch = new Watch(player.level().dimension(), controller.immutable(), name, observation);
        WATCHES.put(player.getUUID(), watch);
        player.level().playSound(null, controller, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 1.0F);
        send(player, watch, false);
    }

    /** Forgets what the player was watching. */
    public static void stop(ServerPlayer player) {
        WATCHES.remove(player.getUUID());
    }

    /** The player closed the screen of this watch; by now they may have started another. */
    public static void stop(ServerPlayer player, int id) {
        WATCHES.computeIfPresent(player.getUUID(), (uuid, watch) -> watch.id == id ? null : watch);
    }

    /** Whether any player is watching a machine. */
    public static boolean isActive() {
        return !WATCHES.isEmpty();
    }

    private static void send(ServerPlayer player, Watch watch, boolean over) {
        watch.last = over ? watch.last : watch.observation.report();
        LensNetwork.sendTo(player, new MachineReportPacket(watch.last, watch.id, watch.ticks / UPDATE_TICKS, over));
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || WATCHES.isEmpty()) {
            return;
        }
        for (UUID id : WATCHES.keySet().toArray(new UUID[0])) {
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(id);
            Watch watch = WATCHES.get(id);
            if (player == null) {
                WATCHES.remove(id);
                continue;
            }
            try {
                tick(player, watch);
            } catch (RuntimeException | LinkageError e) {
                FrequencyLens.LOGGER.error("Could not watch the multiblock at {}", watch.controller, e);
                WATCHES.remove(id);
                if (watch.last != null) {
                    send(player, watch, true);
                }
                player.displayClientMessage(Component.translatable("message.frequencylens.multiblock.failed")
                        .withStyle(ChatFormatting.RED), true);
            }
        }
    }

    private static void tick(ServerPlayer player, Watch watch) {
        boolean near = watch.dimension.equals(player.level().dimension()) && player.level().isLoaded(watch.controller)
                && watch.controller.distToCenterSqr(player.position()) <= (double) MAX_DISTANCE * MAX_DISTANCE;
        if (!near || !watch.observation.sample()) {
            stop(player);
            send(player, watch, true);
            player.displayClientMessage(Component.translatable("message.frequencylens.multiblock.watch_stopped", watch.name)
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (++watch.ticks % UPDATE_TICKS == 0) {
            send(player, watch, false);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        WATCHES.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        WATCHES.clear();
    }
}
