package net.blumonium.frequencylens.mixin.fs;

import com.buuz135.functionalstorage.inventory.CompactingInventoryHandler;
import net.blumonium.frequencylens.activity.ActivityTracker;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Reports real (not simulated) moves into and out of a drawer's inventory: see {@link ActivityTracker}. */
@Mixin(value = CompactingInventoryHandler.class, remap = false)
public abstract class CompactingInventoryHandlerMixin {
    @Inject(method = "insertItem", at = @At("RETURN"))
    private void frequencylens$inserted(int slot, ItemStack stack, boolean simulate,
                                        CallbackInfoReturnable<ItemStack> cir) {
        if (!simulate && cir.getReturnValue().getCount() < stack.getCount()) {
            ActivityTracker.itemsMoved(this, true);
        }
    }

    @Inject(method = "extractItem", at = @At("RETURN"))
    private void frequencylens$extracted(int slot, int amount, boolean simulate,
                                         CallbackInfoReturnable<ItemStack> cir) {
        if (!simulate && !cir.getReturnValue().isEmpty()) {
            ActivityTracker.itemsMoved(this, false);
        }
    }
}
