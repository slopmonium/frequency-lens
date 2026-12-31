package net.blumonium.frequencylens.mixin.gtceu;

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

/** What machines, hatches and storages push into the next block by themselves, or pull out of it. */
@Mixin(targets = {
        "com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler",
        "com.gregtechceu.gtceu.api.machine.trait.ItemHandlerProxyTrait",
        "com.gregtechceu.gtceu.common.machine.storage.QuantumChestMachine$ItemCache"
}, remap = false)
public abstract class ItemPushMixin {
    @Redirect(method = {"exportToNearby", "importFromNearby"}, at = @At(value = "INVOKE", target =
            "Lcom/gregtechceu/gtceu/utils/GTTransferUtils;getAdjacentItemHandler(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Lnet/minecraftforge/common/util/LazyOptional;"))
    private LazyOptional<IItemHandler> frequencylens$neighbour(Level level, BlockPos pos, Direction side) {
        LazyOptional<IItemHandler> found = GTTransferUtils.getAdjacentItemHandler(level, pos, side);
        return LineFlows.isWatched(level, pos, side) ? CountingItems.wrap(found, level, pos, side) : found;
    }
}
