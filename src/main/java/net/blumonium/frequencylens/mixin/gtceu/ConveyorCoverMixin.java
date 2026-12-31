package net.blumonium.frequencylens.mixin.gtceu;

import com.gregtechceu.gtceu.api.cover.CoverBehavior;
import com.gregtechceu.gtceu.api.pipenet.PipeCoverContainer;
import com.gregtechceu.gtceu.common.cover.ConveyorCover;
import com.gregtechceu.gtceu.utils.GTTransferUtils;
import net.blumonium.frequencylens.line.CountingItems;
import net.blumonium.frequencylens.line.LineFlows;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** What a cover moves between two blocks. One on a pipe is left out: the pipe itself counts that. */
@Mixin(value = ConveyorCover.class, remap = false)
public abstract class ConveyorCoverMixin {
    @Redirect(method = "getAdjacentItemHandler", at = @At(value = "INVOKE", target =
            "Lcom/gregtechceu/gtceu/utils/GTTransferUtils;getAdjacentItemHandler(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Lnet/minecraftforge/common/util/LazyOptional;"))
    private LazyOptional<IItemHandler> frequencylens$neighbour(Level level, BlockPos pos, Direction side) {
        LazyOptional<IItemHandler> found = GTTransferUtils.getAdjacentItemHandler(level, pos, side);
        return LineFlows.isWatched(level, pos, side)
                && !(((CoverBehavior) (Object) this).coverHolder instanceof PipeCoverContainer)
                ? CountingItems.wrap(found, level, pos, side) : found;
    }
}
