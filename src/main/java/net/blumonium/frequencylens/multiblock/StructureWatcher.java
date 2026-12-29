package net.blumonium.frequencylens.multiblock;

import io.netty.buffer.Unpooled;
import net.blumonium.frequencylens.FrequencyLens;
import net.blumonium.frequencylens.item.MultiblockLensItem;
import net.blumonium.frequencylens.network.LensNetwork;
import net.blumonium.frequencylens.network.StructurePacket;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Keeps the highlights of the multiblock each player last checked up to date while they hold the lens, so
 * blocks drop off the list as they are fixed. Stops when it forms, is removed, or is left behind.
 */
@Mod.EventBusSubscriber(modid = FrequencyLens.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class StructureWatcher {
    private static final int REFRESH_TICKS = 20;
    /** A check may use about 1% of the server's time: after one taking n ms, wait at least 2n ticks (100n ms). */
    private static final int TICKS_PER_MS = 2;
    private static final int MAX_DISTANCE = 160;

    private static final Map<UUID, Watch> WATCHES = new HashMap<>();

    private static final class Watch {
        final ResourceKey<Level> dimension;
        final BlockPos controller;
        long nextTick;
        byte[] sent = new byte[0];

        Watch(ResourceKey<Level> dimension, BlockPos controller) {
            this.dimension = dimension;
            this.controller = controller;
        }
    }

    private StructureWatcher() {
    }

    /** Checks the structure now, shows the result, and keeps it fresh. False when there is nothing to fix. */
    public static boolean start(ServerPlayer player, MultiblockInspector inspector, BlockPos controller) {
        Watch watch = new Watch(player.level().dimension(), controller.immutable());
        if (!refresh(player, watch, inspector)) {
            stop(player);
            return false;
        }
        WATCHES.put(player.getUUID(), watch);
        return true;
    }

    /** Clears the player's highlights; false when there were none. */
    public static boolean stop(ServerPlayer player) {
        if (WATCHES.remove(player.getUUID()) == null) {
            return false;
        }
        LensNetwork.sendTo(player, StructurePacket.CLEAR);
        return true;
    }

    private static boolean refresh(ServerPlayer player, Watch watch, MultiblockInspector inspector) {
        long start = System.nanoTime();
        StructureReport report = inspector.inspectStructure(player.serverLevel(), watch.controller, player);
        long millis = (System.nanoTime() - start) / 1_000_000L;
        watch.nextTick = player.server.getTickCount() + REFRESH_TICKS + millis * TICKS_PER_MS;
        if (report == null) {
            return false;
        }
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        report.write(buf);
        byte[] bytes = new byte[buf.readableBytes()];
        buf.readBytes(bytes);
        buf.release();
        if (!Arrays.equals(bytes, watch.sent)) {
            watch.sent = bytes;
            LensNetwork.sendTo(player, new StructurePacket(report));
        }
        return true;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || WATCHES.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        MultiblockInspector inspector = Multiblocks.inspector();
        for (UUID id : WATCHES.keySet().toArray(new UUID[0])) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            Watch watch = WATCHES.get(id);
            if (player == null || inspector == null) {
                WATCHES.remove(id);
                continue;
            }
            if (!watch.dimension.equals(player.level().dimension())
                    || watch.controller.distToCenterSqr(player.position()) > (double) MAX_DISTANCE * MAX_DISTANCE) {
                stop(player);
                continue;
            }
            if (server.getTickCount() < watch.nextTick || !MultiblockLensItem.isHeldBy(player)
                    || !player.level().isLoaded(watch.controller)) {
                continue;
            }
            boolean broken;
            try {
                broken = refresh(player, watch, inspector);
            } catch (RuntimeException | LinkageError e) {
                FrequencyLens.LOGGER.error("Could not check the multiblock at {}", watch.controller, e);
                stop(player);
                continue;
            }
            if (!broken) {
                stop(player);
                if (inspector.isFormed(player.level(), watch.controller)) {
                    player.displayClientMessage(Component.translatable("message.frequencylens.multiblock.formed",
                            inspector.name(player.level(), watch.controller)).withStyle(ChatFormatting.GREEN), true);
                    player.level().playSound(null, watch.controller, SoundEvents.AMETHYST_BLOCK_CHIME,
                            SoundSource.PLAYERS, 1.0F, 1.4F);
                }
            }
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
