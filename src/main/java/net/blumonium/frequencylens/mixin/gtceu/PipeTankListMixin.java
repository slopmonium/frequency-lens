package net.blumonium.frequencylens.mixin.gtceu;

import com.gregtechceu.gtceu.api.transfer.fluid.CustomFluidTank;
import com.gregtechceu.gtceu.common.blockentity.FluidPipeBlockEntity;
import com.gregtechceu.gtceu.common.pipelike.fluidpipe.PipeTankList;
import net.blumonium.frequencylens.line.LineFlows;
import net.minecraft.core.Direction;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** What a neighbour puts into one of GregTech's fluid pipes, or takes out. */
@Mixin(value = PipeTankList.class, remap = false)
public abstract class PipeTankListMixin {
    @Shadow
    @Final
    private FluidPipeBlockEntity pipe;
    @Shadow
    @Final
    private Direction facing;

    @Shadow
    private int fill(FluidStack resource, FluidAction action, int channel) {
        throw new AssertionError();
    }

    @Redirect(method = "fill(Lnet/minecraftforge/fluids/FluidStack;Lnet/minecraftforge/fluids/capability/IFluidHandler$FluidAction;)I",
            at = @At(value = "INVOKE", target =
                    "Lcom/gregtechceu/gtceu/common/pipelike/fluidpipe/PipeTankList;fill(Lnet/minecraftforge/fluids/FluidStack;Lnet/minecraftforge/fluids/capability/IFluidHandler$FluidAction;I)I"))
    private int frequencylens$fill(PipeTankList self, FluidStack resource, FluidAction action, int channel) {
        int filled = fill(resource, action, channel);
        if (action.execute() && LineFlows.active()) {
            LineFlows.moved(pipe.getLevel(), pipe.getPipePos(), facing, false, resource, filled);
        }
        return filled;
    }

    @Redirect(method = "drain(ILnet/minecraftforge/fluids/capability/IFluidHandler$FluidAction;)Lnet/minecraftforge/fluids/FluidStack;",
            at = @At(value = "INVOKE", target =
                    "Lcom/gregtechceu/gtceu/api/transfer/fluid/CustomFluidTank;drain(ILnet/minecraftforge/fluids/capability/IFluidHandler$FluidAction;)Lnet/minecraftforge/fluids/FluidStack;"))
    private FluidStack frequencylens$drain(CustomFluidTank tank, int most, FluidAction action) {
        return frequencylens$drained(tank.drain(most, action), action);
    }

    @Redirect(method = "drain(Lnet/minecraftforge/fluids/FluidStack;Lnet/minecraftforge/fluids/capability/IFluidHandler$FluidAction;)Lnet/minecraftforge/fluids/FluidStack;",
            at = @At(value = "INVOKE", target =
                    "Lcom/gregtechceu/gtceu/api/transfer/fluid/CustomFluidTank;drain(Lnet/minecraftforge/fluids/FluidStack;Lnet/minecraftforge/fluids/capability/IFluidHandler$FluidAction;)Lnet/minecraftforge/fluids/FluidStack;"))
    private FluidStack frequencylens$drain(CustomFluidTank tank, FluidStack resource, FluidAction action) {
        return frequencylens$drained(tank.drain(resource, action), action);
    }

    @Unique
    private FluidStack frequencylens$drained(FluidStack taken, FluidAction action) {
        if (action.execute() && LineFlows.active()) {
            LineFlows.moved(pipe.getLevel(), pipe.getPipePos(), facing, true, taken, taken.getAmount());
        }
        return taken;
    }
}
