package net.blumonium.frequencylens.mixin.gtceu;

import com.gregtechceu.gtceu.common.blockentity.FluidPipeBlockEntity;
import net.blumonium.frequencylens.line.CountingFluids;
import net.blumonium.frequencylens.line.LineFlows;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** What GregTech's fluid pipes push into their neighbours. */
@Mixin(value = FluidPipeBlockEntity.class, remap = false)
public abstract class FluidPipeBlockEntityMixin {
    @Redirect(method = "distributeFluid", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/block/entity/BlockEntity;getCapability(Lnet/minecraftforge/common/capabilities/Capability;Lnet/minecraft/core/Direction;)Lnet/minecraftforge/common/util/LazyOptional;"))
    private <T> LazyOptional<T> frequencylens$capability(BlockEntity neighbour, Capability<T> kind, Direction side) {
        LazyOptional<T> found = neighbour.getCapability(kind, side);
        if (kind != ForgeCapabilities.FLUID_HANDLER || !LineFlows.active()) {
            return found;
        }
        FluidPipeBlockEntity pipe = (FluidPipeBlockEntity) (Object) this;
        return LineFlows.isWatched(pipe.getLevel(), pipe.getPipePos(), side.getOpposite())
                ? CountingFluids.wrap(found.cast(), pipe.getLevel(), pipe.getPipePos(), side.getOpposite()).cast() : found;
    }
}
