package net.blumonium.frequencylens.mixin.gtceu;

import com.gregtechceu.gtceu.api.cover.CoverBehavior;
import com.gregtechceu.gtceu.api.misc.virtualregistry.entries.VirtualItemStorage;
import com.gregtechceu.gtceu.common.cover.ender.EnderItemLinkCover;
import net.blumonium.frequencylens.activity.ActivityTracker;
import net.minecraftforge.items.IItemHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * An Ender Item Link cover moves items between its machine and its channel. When the lens watches the cover,
 * the channel's item count before and after each transfer says which way this cover moved them.
 */
@Mixin(value = EnderItemLinkCover.class, remap = false)
public abstract class EnderItemLinkCoverMixin {
    @Shadow
    protected VirtualItemStorage storage;

    /** Items in the channel before this transfer, or -1 when the cover isn't watched. */
    @Unique
    private long frequencylens$before = -1;

    @Inject(method = "transfer", at = @At("HEAD"))
    private void frequencylens$beforeTransfer(CallbackInfo ci) {
        CoverBehavior cover = (CoverBehavior) (Object) this;
        frequencylens$before = ActivityTracker.isWatched(cover.coverHolder.getLevel(), cover.coverHolder.getPos(),
                cover.attachedSide) ? frequencylens$count() : -1;
    }

    @Inject(method = "transfer", at = @At("RETURN"))
    private void frequencylens$afterTransfer(CallbackInfo ci) {
        if (frequencylens$before < 0) {
            return;
        }
        long after = frequencylens$count();
        if (after != frequencylens$before) {
            CoverBehavior cover = (CoverBehavior) (Object) this;
            ActivityTracker.coverMoved(cover.coverHolder.getLevel(), cover.coverHolder.getPos(), cover.attachedSide,
                    after > frequencylens$before);
        }
        frequencylens$before = -1;
    }

    @Unique
    private long frequencylens$count() {
        if (storage == null) {
            return 0;
        }
        IItemHandler items = storage.getHandler();
        long count = 0;
        for (int slot = 0; slot < items.getSlots(); slot++) {
            count += items.getStackInSlot(slot).getCount();
        }
        return count;
    }
}
