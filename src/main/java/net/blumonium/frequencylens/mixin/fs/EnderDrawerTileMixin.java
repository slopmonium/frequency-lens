package net.blumonium.frequencylens.mixin.fs;

import com.buuz135.functionalstorage.block.tile.EnderDrawerTile;
import net.blumonium.frequencylens.activity.EnderDrawerActivityHandler;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Pipes and hoppers that use an Ender Drawer's item capability get that drawer's own view of the shared
 * inventory ({@link EnderDrawerActivityHandler}), so their moves are pinned to the drawer they went through.
 * The drawer's own code ({@code getStorage()}) still sees the shared inventory itself.
 */
@Mixin(value = EnderDrawerTile.class, remap = false)
public abstract class EnderDrawerTileMixin {
    /** The drawer's capability the wrapper below was made from. */
    @Unique
    private LazyOptional<?> frequencylens$source;
    @Unique
    private LazyOptional<IItemHandler> frequencylens$wrapped;

    @Inject(method = "getCapability", at = @At("RETURN"), cancellable = true)
    @SuppressWarnings({"unchecked", "rawtypes"})
    private void frequencylens$wrapStorage(Capability<?> capability, Direction side,
                                           CallbackInfoReturnable<LazyOptional> cir) {
        if (capability != ForgeCapabilities.ITEM_HANDLER) {
            return;
        }
        Level level = ((BlockEntity) (Object) this).getLevel();
        LazyOptional<?> original = cir.getReturnValue();
        if (level == null || level.isClientSide || original == null || !original.isPresent()) {
            return;
        }
        if (frequencylens$source != original || frequencylens$wrapped == null) {
            Object shared = original.resolve().orElse(null);
            if (!(shared instanceof IItemHandler inventory)) {
                return;
            }
            EnderDrawerTile drawer = (EnderDrawerTile) (Object) this;
            LazyOptional<IItemHandler> wrapped = LazyOptional.of(() -> new EnderDrawerActivityHandler(drawer, inventory));
            // When the drawer drops its capability (frequency change, removal), so do the pipes holding this one.
            original.addListener(gone -> wrapped.invalidate());
            frequencylens$source = original;
            frequencylens$wrapped = wrapped;
        }
        cir.setReturnValue(frequencylens$wrapped);
    }
}
