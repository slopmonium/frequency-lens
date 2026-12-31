package net.blumonium.frequencylens.line;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;

/** Knows the pipes, machines and storages of one mod. Must only read, and never load a chunk. */
public interface LineProvider {
    /** Whether a click on this block starts a watch. Also asked on the client. */
    default boolean isStart(BlockState state, @Nullable BlockEntity block) {
        return false;
    }

    /** All pipes connected to the one here, or null when this isn't a pipe. Not every pipe has a block entity. */
    @Nullable
    default Pipes pipes(ServerLevel level, BlockPos pos, BlockState state, @Nullable BlockEntity block) {
        return null;
    }

    /** What this block is in a line, or null when this mod doesn't know it. */
    @Nullable
    default LineNode node(ServerLevel level, ServerPlayer player, BlockPos pos, BlockEntity block) {
        return null;
    }

    /** What the block itself moves to or from its neighbour on a side. */
    default List<Mover> movers(ServerLevel level, BlockPos pos, BlockEntity block, Direction side) {
        return List.of();
    }

    /** Ends of the line that are part of this block, such as an ender link on it. */
    default List<Outlet> outlets(ServerLevel level, BlockPos pos, BlockEntity block) {
        return List.of();
    }

    /** Whether a block gives access to its items or fluids from a side. */
    static boolean connects(BlockEntity block, Direction side, boolean fluid) {
        return fluid ? block.getCapability(ForgeCapabilities.FLUID_HANDLER, side).isPresent()
                : block.getCapability(ForgeCapabilities.ITEM_HANDLER, side).isPresent();
    }

    /**
     * A network of pipes.
     *
     * @param ends where the pipes meet other blocks
     * @param open places next to the pipes where another kind of pipe may go on
     * @param gaps connected places in chunks that aren't loaded
     */
    record Pipes(ItemStack icon, Component name, Set<BlockPos> pipes, List<PipeEnd> ends, List<BlockPos> open,
                 List<PipeOutlet> outlets, List<BlockPos> gaps) {
    }

    /**
     * @param side   the side of the pipe that the other block is on
     * @param source whether the pipe gets something from that block, rather than bringing it there
     * @param limit  the most that can be moved there, in items or millibuckets a second; 0 when not known
     */
    record PipeEnd(BlockPos pipe, Direction side, boolean source, boolean fluid, double limit) {
    }

    /** An end of the line that is part of a pipe. */
    record PipeOutlet(BlockPos pipe, Outlet outlet) {
    }

    /**
     * @param out   whether it moves things away from the block, rather than towards it
     * @param limit as for {@link PipeEnd}
     */
    record Mover(boolean out, boolean fluid, double limit) {
    }

    /**
     * @param side the side of the block that things are counted at; null when they can't be
     * @param out  whether things go from the block to the end, rather than the other way
     */
    record Outlet(LineNode end, @Nullable Direction side, boolean out, boolean fluid) {
    }
}
