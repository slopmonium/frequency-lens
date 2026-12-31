package net.blumonium.frequencylens.compat.pipez;

import de.maxhenkel.pipez.blocks.tileentity.PipeLogicTileEntity;
import de.maxhenkel.pipez.blocks.tileentity.PipeTileEntity;
import net.blumonium.frequencylens.line.LineFlows;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.IItemHandler;

import java.util.List;

/** Tells {@link LineFlows} where a move through Pipez pipes began and ended. */
public final class PipezFlows {
    private PipezFlows() {
    }

    /** @param side the side of the extracting pipe that the source is on */
    public static void moved(PipeLogicTileEntity pipe, Direction side, List<PipeTileEntity.Connection> connections,
                             IItemHandler target, ItemStack stack, int amount) {
        LineFlows.moved(pipe.getLevel(), pipe.getBlockPos(), side, false, stack, amount);
        PipeTileEntity.Connection end = find(pipe.getLevel(), connections, target, PipeTileEntity.Connection::getItemHandler);
        if (end != null) {
            LineFlows.moved(pipe.getLevel(), end.getPos().relative(end.getDirection()), end.getDirection().getOpposite(), true,
                    stack, amount);
        }
    }

    public static void moved(PipeLogicTileEntity pipe, Direction side, List<PipeTileEntity.Connection> connections,
                             IFluidHandler target, FluidStack stack) {
        LineFlows.moved(pipe.getLevel(), pipe.getBlockPos(), side, false, stack, stack.getAmount());
        PipeTileEntity.Connection end = find(pipe.getLevel(), connections, target, PipeTileEntity.Connection::getFluidHandler);
        if (end != null) {
            LineFlows.moved(pipe.getLevel(), end.getPos().relative(end.getDirection()), end.getDirection().getOpposite(), true,
                    stack, stack.getAmount());
        }
    }

    private interface Handler<T> {
        LazyOptional<T> get(PipeTileEntity.Connection connection, Level level);
    }

    /** Pipez only passes on the inventory it chose. Each connection keeps its own, so that says which it was. */
    private static <T> PipeTileEntity.Connection find(Level level, List<PipeTileEntity.Connection> connections, T target,
                                                      Handler<T> handler) {
        for (PipeTileEntity.Connection connection : connections) {
            if (handler.get(connection, level).orElse(null) == target) {
                return connection;
            }
        }
        return null;
    }
}
