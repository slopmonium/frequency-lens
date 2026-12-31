package net.blumonium.frequencylens.compat.pipez;

import de.maxhenkel.pipez.blocks.FluidPipeBlock;
import de.maxhenkel.pipez.blocks.ItemPipeBlock;
import de.maxhenkel.pipez.blocks.PipeBlock;
import de.maxhenkel.pipez.blocks.UniversalPipeBlock;
import de.maxhenkel.pipez.blocks.tileentity.PipeLogicTileEntity;
import de.maxhenkel.pipez.blocks.tileentity.types.FluidPipeType;
import de.maxhenkel.pipez.blocks.tileentity.types.ItemPipeType;
import net.blumonium.frequencylens.line.LineProvider.PipeEnd;
import net.blumonium.frequencylens.line.LineProvider.Pipes;
import net.blumonium.frequencylens.line.LineProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Pipez' item, fluid and universal pipes. */
public final class PipezLines implements LineProvider {
    /** So a mistake in a huge network can't hold up the server. */
    private static final int MAX_PIPES = 8192;

    private PipezLines() {
    }

    public static LineProvider create() {
        // Touch the classes now, so a Pipez version with a different API fails here and not later.
        UniversalPipeBlock.class.getName();
        PipeLogicTileEntity.class.getName();
        ItemPipeType.INSTANCE.getClass();
        FluidPipeType.INSTANCE.getClass();
        return new PipezLines();
    }

    /** Whether the block is a kind of pipe that this follows. */
    private static boolean isPipe(BlockState state) {
        return carries(state, false) || carries(state, true);
    }

    private static boolean carries(BlockState state, boolean fluid) {
        return state.getBlock() instanceof UniversalPipeBlock
                || (fluid ? state.getBlock() instanceof FluidPipeBlock : state.getBlock() instanceof ItemPipeBlock);
    }

    @Override
    public boolean isStart(BlockState state, @Nullable BlockEntity block) {
        return isPipe(state);
    }

    @Override
    @Nullable
    public Pipes pipes(ServerLevel level, BlockPos pos, BlockState state, @Nullable BlockEntity block) {
        if (!isPipe(state)) {
            return null;
        }
        Set<BlockPos> found = new LinkedHashSet<>();
        List<PipeEnd> ends = new ArrayList<>();
        List<BlockPos> open = new ArrayList<>();
        List<BlockPos> gaps = new ArrayList<>();
        Deque<BlockPos> toVisit = new ArrayDeque<>();
        found.add(pos);
        toVisit.add(pos);
        while (!toVisit.isEmpty()) {
            BlockPos at = toVisit.poll();
            BlockState here = level.getBlockState(at);
            PipeBlock pipe = (PipeBlock) here.getBlock();
            // Only a pipe that has something to remember, such as a side it extracts from, has one of these.
            PipeLogicTileEntity settings = level.getBlockEntity(at) instanceof PipeLogicTileEntity its ? its : null;
            for (Direction side : Direction.values()) {
                BlockPos next = at.relative(side);
                if (!level.isLoaded(next)) {
                    // What is there can't be seen without loading it, but the pipe shows whether it is connected.
                    if (here.getValue(pipe.getProperty(side))) {
                        gaps.add(next);
                    }
                    continue;
                }
                boolean source = settings != null && settings.isExtracting(side);
                if (!source && !pipe.isConnected(level, at, side)) {
                    continue;
                }
                if (pipe.isPipe(level, at, side)) {
                    if (found.size() < MAX_PIPES && found.add(next)) {
                        toVisit.add(next);
                    }
                    continue;
                }
                open.add(next);
                BlockEntity neighbour = level.getBlockEntity(next);
                for (boolean fluid : new boolean[] {false, true}) {
                    if (neighbour != null && carries(here, fluid)
                            && LineProvider.connects(neighbour, side.getOpposite(), fluid)) {
                        ends.add(new PipeEnd(at, side, source, fluid, source ? limit(settings, side, fluid) : 0));
                    }
                }
            }
        }
        ItemStack icon = new ItemStack(state.getBlock());
        return new Pipes(icon, icon.getHoverName(), found, ends, open, List.of(), gaps);
    }

    /** Fluids move every tick, and items every so many. */
    private static double limit(PipeLogicTileEntity pipe, Direction side, boolean fluid) {
        return fluid ? 20.0 * FluidPipeType.INSTANCE.getRate(pipe, side)
                : 20.0 * ItemPipeType.INSTANCE.getRate(pipe, side) / Math.max(1, ItemPipeType.INSTANCE.getSpeed(pipe, side));
    }
}
