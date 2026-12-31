package net.blumonium.frequencylens.line;

import net.blumonium.frequencylens.FrequencyLens;
import net.blumonium.frequencylens.network.LensNetwork;
import net.blumonium.frequencylens.network.LineReportPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Runs the Line Lens' watches, one a player: sends what is known every second until the player closes the window.
 */
@Mod.EventBusSubscriber(modid = FrequencyLens.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class LineWatcher {
    /** Storages in between hide a shortage for a while, so a line takes longer than a single machine. */
    public static final int SETTLED_SECONDS = 30;

    private static final Map<UUID, Watch> WATCHES = new HashMap<>();
    /** Below zero, so they are never the same as those of the machine watches. */
    private static int lastId;

    private static final class Watch {
        final int id = --lastId;
        final LineWatch line;
        /** What the player sees; it stays when the watch ends. */
        LineReport last;

        Watch(LineWatch line) {
            this.line = line;
        }
    }

    private LineWatcher() {
    }

    /** False when nothing there is connected to anything. */
    public static boolean start(ServerPlayer player, BlockPos start) {
        stop(player);
        LineWatch line = LineWatch.start(player, start);
        if (line == null) {
            return false;
        }
        Watch watch = new Watch(line);
        WATCHES.put(player.getUUID(), watch);
        player.level().playSound(null, start, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 1.0F);
        send(player, watch, false);
        return true;
    }

    public static void stop(ServerPlayer player) {
        remove(player.getUUID());
    }

    private static void remove(UUID player) {
        Watch watch = WATCHES.remove(player);
        if (watch != null) {
            watch.line.stop();
        }
    }

    /** The player closed the screen of this watch; by now they may have started another. */
    public static void stop(ServerPlayer player, int id) {
        Watch watch = WATCHES.get(player.getUUID());
        if (watch != null && watch.id == id) {
            stop(player);
        }
    }

    public static boolean isActive() {
        return !WATCHES.isEmpty();
    }

    private static void send(ServerPlayer player, Watch watch, boolean over) {
        if (!over) {
            watch.last = watch.line.report();
        }
        LensNetwork.sendTo(player, new LineReportPacket(watch.last, watch.id, watch.line.ticks() / LineWatch.UPDATE_TICKS, over));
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
                remove(id);
                continue;
            }
            try {
                if (!watch.line.tick(player)) {
                    stop(player);
                    send(player, watch, true);
                    tell(player, "message.frequencylens.line.watch_stopped", ChatFormatting.GRAY);
                } else if (watch.line.ticks() % LineWatch.UPDATE_TICKS == 0) {
                    send(player, watch, false);
                }
            } catch (RuntimeException | LinkageError e) {
                FrequencyLens.LOGGER.error("Could not watch a line", e);
                stop(player);
                if (watch.last != null) {
                    send(player, watch, true);
                }
                tell(player, "message.frequencylens.line.failed", ChatFormatting.RED);
            }
        }
    }

    private static void tell(ServerPlayer player, String message, ChatFormatting colour) {
        player.displayClientMessage(Component.translatable(message).withStyle(colour), true);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        WATCHES.clear();
        LineFlows.clear();
    }
}
