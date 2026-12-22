package net.blumonium.frequencylens.mixin.gtceu;

import com.gregtechceu.gtceu.api.cover.CoverBehavior;
import com.gregtechceu.gtceu.api.misc.virtualregistry.entries.VirtualTank;
import com.gregtechceu.gtceu.common.cover.ender.EnderFluidLinkCover;
import net.blumonium.frequencylens.activity.ActivityTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * An Ender Fluid Link cover moves fluid between its machine and its channel. When the lens watches the cover,
 * the channel's amount before and after each transfer says which way this cover moved it.
 */
@Mixin(value = EnderFluidLinkCover.class, remap = false)
public abstract class EnderFluidLinkCoverMixin {
    @Shadow
    protected abstract VirtualTank getEntry();

    /** Fluid in the channel before this transfer (mB), or -1 when the cover isn't watched. */
    @Unique
    private long frequencylens$before = -1;

    @Inject(method = "transfer", at = @At("HEAD"))
    private void frequencylens$beforeTransfer(CallbackInfo ci) {
        CoverBehavior cover = (CoverBehavior) (Object) this;
        frequencylens$before = ActivityTracker.isWatched(cover.coverHolder.getLevel(), cover.coverHolder.getPos(),
                cover.attachedSide) ? frequencylens$amount() : -1;
    }

    @Inject(method = "transfer", at = @At("RETURN"))
    private void frequencylens$afterTransfer(CallbackInfo ci) {
        if (frequencylens$before < 0) {
            return;
        }
        long after = frequencylens$amount();
        if (after != frequencylens$before) {
            CoverBehavior cover = (CoverBehavior) (Object) this;
            ActivityTracker.coverMoved(cover.coverHolder.getLevel(), cover.coverHolder.getPos(), cover.attachedSide,
                    after > frequencylens$before);
        }
        frequencylens$before = -1;
    }

    @Unique
    private long frequencylens$amount() {
        VirtualTank tank = getEntry();
        return tank == null ? 0 : tank.getFluidTank().getFluidAmount();
    }
}
