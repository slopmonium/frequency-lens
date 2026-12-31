package net.blumonium.frequencylens.mixin.pipez;

import de.maxhenkel.pipez.blocks.tileentity.PipeLogicTileEntity;
import de.maxhenkel.pipez.blocks.tileentity.PipeTileEntity;
import de.maxhenkel.pipez.blocks.tileentity.types.FluidPipeType;
import net.blumonium.frequencylens.compat.pipez.PipezFlows;
import net.blumonium.frequencylens.line.LineFlows;
import net.minecraft.core.Direction;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidUtil;
import net.minecraftforge.fluids.capability.IFluidHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.List;

/** Reports what fluid pipes move, while a Line Lens watches. */
@Mixin(value = FluidPipeType.class, remap = false)
public abstract class FluidPipeTypeMixin {
    @Redirect(method = {"insertEqually", "insertOrdered"}, at = @At(value = "INVOKE", target =
            "Lnet/minecraftforge/fluids/FluidUtil;tryFluidTransfer(Lnet/minecraftforge/fluids/capability/IFluidHandler;Lnet/minecraftforge/fluids/capability/IFluidHandler;Lnet/minecraftforge/fluids/FluidStack;Z)Lnet/minecraftforge/fluids/FluidStack;"))
    private FluidStack frequencylens$transfer(IFluidHandler target, IFluidHandler from, FluidStack fluid, boolean really,
                                              PipeLogicTileEntity pipe, Direction side,
                                              List<PipeTileEntity.Connection> connections, IFluidHandler source) {
        FluidStack moved = FluidUtil.tryFluidTransfer(target, from, fluid, really);
        if (really && LineFlows.active() && !moved.isEmpty()) {
            PipezFlows.moved(pipe, side, connections, target, moved);
        }
        return moved;
    }
}
