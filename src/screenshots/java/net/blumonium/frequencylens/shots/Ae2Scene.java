package net.blumonium.frequencylens.shots;

import appeng.api.parts.PartHelper;
import appeng.core.definitions.AEParts;
import appeng.parts.p2p.P2PTunnelPart;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.slf4j.Logger;

/**
 * Harness helper for Applied Energistics 2: places ME P2P tunnels on the faces of cable buses and sets
 * their frequency (as a Memory Card would). Server thread only.
 */
final class Ae2Scene {
    private static final Logger LOG = LogUtils.getLogger();

    private Ae2Scene() {
    }

    /** An ME P2P tunnel on {@code side} of the cable bus at {@code pos}, on {@code frequency} (0 = none). */
    static void tunnel(ServerLevel level, ServerPlayer player, BlockPos pos, Direction side, int frequency) {
        if (!level.getBlockState(pos).isAir() && PartHelper.getPartHost(level, pos) == null) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        P2PTunnelPart<?> tunnel = PartHelper.setPart(level, pos, side, player, AEParts.ME_P2P_TUNNEL.asItem());
        if (tunnel == null) {
            LOG.error("[shots] could not place a P2P tunnel at {} {}", pos, side);
            return;
        }
        tunnel.setFrequency((short) frequency);
        LOG.info("[shots] P2P tunnel at {} {} frequency {}", pos, side, String.format("%04X", tunnel.getFrequency()));
    }
}
