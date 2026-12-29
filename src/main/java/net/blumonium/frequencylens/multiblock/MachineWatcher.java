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
 * Watches the running machine each player last clicked for ten seconds, then shows them what holds it back.
 * It reads a few numbers a tick and does the working out once, at the end.
 */
@Mod.EventBusSubscriber(modid = FrequencyLens.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MachineWatcher {
    private static final int WATCH_TICKS = 200;
    private static final int MAX_DISTANCE = 64;

    private static final Map<UUID, Watch> WATCHES = new HashMap<>();

    private static final class Watch {
        final ResourceKey<Level> dimension;
        final BlockPos controller;
        final Component name;
        final Observation observation;
        int ticks;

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
        countdown(player, watch);
    }

    public static boolean isWatching(ServerPlayer player, BlockPos controller) {
        Watch watch = WATCHES.get(player.getUUID());
        return watch != null && watch.controller.equals(controller) && watch.dimension.equals(player.level().dimension());
    }

    /** Forgets what the player was watching; false when that was nothing. */
    public static boolean stop(ServerPlayer player) {
        return WATCHES.remove(player.getUUID()) != null;
    }

    private static void countdown(ServerPlayer player, Watch watch) {
        player.displayClientMessage(Component.translatable("message.frequencylens.multiblock.watching", watch.name,
                (WATCH_TICKS - watch.ticks) / 20).withStyle(ChatFormatting.AQUA), true);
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
            player.displayClientMessage(Component.translatable("message.frequencylens.multiblock.watch_stopped", watch.name)
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (++watch.ticks < WATCH_TICKS) {
            if (watch.ticks % 20 == 0) {
                countdown(player, watch);
            }
            return;
        }
        stop(player);
        LensNetwork.sendTo(player, new MachineReportPacket(watch.observation.report()));
        player.displayClientMessage(Component.empty(), true);
        player.level().playSound(null, watch.controller, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 1.4F);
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
