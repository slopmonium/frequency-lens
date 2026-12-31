package net.blumonium.frequencylens.shots;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;

import java.util.ArrayList;
import java.util.List;

/** A multiblock of a line, and where its hatches are. */
final class LineMultiblock {
    private final ServerLevel level;
    final BlockPos controller;

    LineMultiblock(ServerLevel level, BlockPos controller) {
        this.level = level;
        this.controller = controller;
    }

    boolean isFormed() {
        return MetaMachine.getMachine(level, controller) instanceof IMultiController machine && machine.isFormed();
    }

    private <T extends MetaMachine> List<T> parts(Class<T> type) {
        List<T> parts = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(controller.offset(-6, -6, -6), controller.offset(6, 16, 6))) {
            MetaMachine machine = MetaMachine.getMachine(level, pos);
            if (type.isInstance(machine)) {
                parts.add(type.cast(machine));
            }
        }
        return parts;
    }

    /** The fronts of its buses, before it has formed as well. */
    List<LineRig.Face> items(IO io) {
        return parts(ItemBusPartMachine.class).stream().filter(bus -> bus.getInventory().getHandlerIO() == io)
                .map(LineMultiblock::face).toList();
    }

    List<LineRig.Face> fluids(IO io) {
        return parts(FluidHatchPartMachine.class).stream().filter(hatch -> hatch.tank.getHandlerIO() == io)
                .map(LineMultiblock::face).toList();
    }

    /** Fills the output hatches that hold a fluid, as if it had been without a way out for long. */
    int fillOutputs(Fluid fluid) {
        int filled = 0;
        for (FluidHatchPartMachine hatch : parts(FluidHatchPartMachine.class)) {
            for (int tank = 0; hatch.tank.getHandlerIO() == IO.OUT && tank < hatch.tank.getTanks(); tank++) {
                if (hatch.tank.getFluidInTank(tank).getFluid() == fluid) {
                    hatch.tank.fillInternal(new FluidStack(fluid, hatch.tank.getTankCapacity(tank)), IFluidHandler.FluidAction.EXECUTE);
                    filled++;
                }
            }
        }
        return filled;
    }

    /** Fills its output hatches with a fluid, whatever they hold otherwise. */
    void blockOutputs(Fluid fluid) {
        parts(FluidHatchPartMachine.class).stream().filter(hatch -> hatch.tank.getHandlerIO() == IO.OUT).forEach(hatch ->
                hatch.tank.fillInternal(new FluidStack(fluid, hatch.tank.getTankCapacity(0)), IFluidHandler.FluidAction.EXECUTE));
    }

    void setRunning(boolean running) {
        ((IRecipeLogicMachine) MetaMachine.getMachine(level, controller)).setWorkingEnabled(running);
    }

    private static LineRig.Face face(MetaMachine part) {
        return new LineRig.Face(part.getPos().immutable(), part.getFrontFacing());
    }
}
