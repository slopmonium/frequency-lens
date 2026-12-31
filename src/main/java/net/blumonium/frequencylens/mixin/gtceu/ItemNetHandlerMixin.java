package net.blumonium.frequencylens.mixin.gtceu;

import com.gregtechceu.gtceu.common.blockentity.ItemPipeBlockEntity;
import com.gregtechceu.gtceu.common.pipelike.item.ItemNetHandler;
import com.gregtechceu.gtceu.common.pipelike.item.ItemRoutePath;
import net.blumonium.frequencylens.line.LineFlows;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Items don't stay in GregTech's item pipes: what goes in on one side leaves at the other end at once. */
@Mixin(value = ItemNetHandler.class, remap = false)
public abstract class ItemNetHandlerMixin {
    @Shadow
    private ItemPipeBlockEntity pipe;
    @Shadow
    @Final
    private Direction facing;

    @Shadow
    private ItemStack insertIntoTarget(ItemRoutePath path, ItemStack stack, boolean simulate, boolean ignoreLimit) {
        throw new AssertionError();
    }

    @Redirect(method = {"distributeHighestPriority", "distributeEqually"}, at = @At(value = "INVOKE", target =
            "Lcom/gregtechceu/gtceu/common/pipelike/item/ItemNetHandler;insertIntoTarget(Lcom/gregtechceu/gtceu/common/pipelike/item/ItemRoutePath;Lnet/minecraft/world/item/ItemStack;ZZ)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack frequencylens$insert(ItemNetHandler self, ItemRoutePath path, ItemStack stack, boolean simulate,
                                           boolean ignoreLimit) {
        if (simulate || !LineFlows.active()) {
            return insertIntoTarget(path, stack, simulate, ignoreLimit);
        }
        ItemStack given = stack.copy();
        ItemStack left = insertIntoTarget(path, stack, false, ignoreLimit);
        int moved = given.getCount() - left.getCount();
        LineFlows.moved(pipe.getLevel(), pipe.getPipePos(), facing, false, given, moved);
        LineFlows.moved(pipe.getLevel(), path.getTargetPipePos(), path.getTargetFacing(), true, given, moved);
        return left;
    }
}
