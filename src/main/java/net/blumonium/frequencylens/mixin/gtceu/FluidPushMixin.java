package net.blumonium.frequencylens.mixin.gtceu;

import com.gregtechceu.gtceu.utils.GTTransferUtils;
import net.blumonium.frequencylens.line.CountingFluids;
import net.blumonium.frequencylens.line.LineFlows;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fluids.capability.IFluidHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** What machines, hatches and storages push into the next block by themselves, or pull out of it. */
@Mixin(targets = {
        "com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank",
        "com.gregtechceu.gtceu.api.machine.trait.FluidTankProxyTrait",
        "com.gregtechceu.gtceu.common.machine.storage.QuantumTankMachine$FluidCache"
}, remap = false)
public abstract class FluidPushMixin {
    @Redirect(method = {"exportToNearby", "importFromNearby"}, at = @At(value = "INVOKE", target =
            "Lcom/gregtechceu/gtceu/utils/GTTransferUtils;getAdjacentFluidHandler(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Lnet/minecraftforge/common/util/LazyOptional;"))
    private LazyOptional<IFluidHandler> frequencylens$neighbour(Level level, BlockPos pos, Direction side) {
        LazyOptional<IFluidHandler> found = GTTransferUtils.getAdjacentFluidHandler(level, pos, side);
        return LineFlows.isWatched(level, pos, side) ? CountingFluids.wrap(found, level, pos, side) : found;
    }
}
