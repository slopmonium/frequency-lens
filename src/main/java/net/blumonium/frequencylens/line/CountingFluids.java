package net.blumonium.frequencylens.line;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.fluids.capability.IFluidHandler;

/** As {@link CountingItems}, for fluids. */
public record CountingFluids(IFluidHandler fluids, Level level, BlockPos pos, Direction side) implements IFluidHandler {
    public static LazyOptional<IFluidHandler> wrap(LazyOptional<IFluidHandler> fluids, Level level, BlockPos pos, Direction side) {
        return fluids.lazyMap(found -> new CountingFluids(found, level, pos, side));
    }

    @Override
    public int getTanks() {
        return fluids.getTanks();
    }

    @Override
    public FluidStack getFluidInTank(int tank) {
        return fluids.getFluidInTank(tank);
    }

    @Override
    public int getTankCapacity(int tank) {
        return fluids.getTankCapacity(tank);
    }

    @Override
    public boolean isFluidValid(int tank, FluidStack stack) {
        return fluids.isFluidValid(tank, stack);
    }

    @Override
    public int fill(FluidStack resource, FluidAction action) {
        if (action.simulate()) {
            return fluids.fill(resource, action);
        }
        FluidStack given = resource.copy();
        int filled = fluids.fill(resource, action);
        LineFlows.moved(level, pos, side, true, given, filled);
        return filled;
    }

    @Override
    public FluidStack drain(FluidStack resource, FluidAction action) {
        return drained(fluids.drain(resource, action), action);
    }

    @Override
    public FluidStack drain(int maxDrain, FluidAction action) {
        return drained(fluids.drain(maxDrain, action), action);
    }

    private FluidStack drained(FluidStack taken, FluidAction action) {
        if (action.execute()) {
            LineFlows.moved(level, pos, side, false, taken, taken.getAmount());
        }
        return taken;
    }
}
