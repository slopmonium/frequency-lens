package net.blumonium.frequencylens.mixin.fs;

import com.buuz135.functionalstorage.block.tile.EnderDrawerTile;
import net.blumonium.frequencylens.activity.ActivityTracker;
import net.blumonium.frequencylens.activity.EnderDrawerActivityHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Pins moves in an Ender Drawer's inventory, which its whole frequency shares, to the drawer they went through.
 * <ul>
 *     <li>Pipes and hoppers that use the drawer's item capability get that drawer's own view of the shared
 *     inventory ({@link EnderDrawerActivityHandler}). The drawer's own code ({@code getStorage()}) still sees
 *     the shared inventory itself.</li>
 *     <li>While the drawer handles a player's click or runs its own tick (where its upgrades push and pull
 *     items), moves belong to it.</li>
 * </ul>
 * Only Ender Drawers are hooked: the class overrides all of these methods, so normal drawers, which own their
 * inventory and don't need this, tick without any extra work.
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

    @Inject(method = "onSlotActivated", at = @At("HEAD"))
    private void frequencylens$useStart(Player player, InteractionHand hand, Direction face, double hitX, double hitY,
                                        double hitZ, int slot, CallbackInfoReturnable<InteractionResult> cir) {
        ActivityTracker.enter((BlockEntity) (Object) this);
    }

    @Inject(method = "onSlotActivated", at = @At("RETURN"))
    private void frequencylens$useEnd(Player player, InteractionHand hand, Direction face, double hitX, double hitY,
                                      double hitZ, int slot, CallbackInfoReturnable<InteractionResult> cir) {
        ActivityTracker.exit();
    }

    @Inject(method = "onClicked", at = @At("HEAD"))
    private void frequencylens$clickStart(Player player, int slot, CallbackInfo ci) {
        ActivityTracker.enter((BlockEntity) (Object) this);
    }

    @Inject(method = "onClicked", at = @At("RETURN"))
    private void frequencylens$clickEnd(Player player, int slot, CallbackInfo ci) {
        ActivityTracker.exit();
    }

    // The real tick; the other serverTick methods are compiler bridges that call it.
    @Inject(method = "serverTick(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lcom/buuz135/functionalstorage/block/tile/EnderDrawerTile;)V",
            at = @At("HEAD"))
    private void frequencylens$tickStart(Level level, BlockPos pos, BlockState state, EnderDrawerTile self,
                                         CallbackInfo ci) {
        ActivityTracker.enter((BlockEntity) (Object) this);
    }

    @Inject(method = "serverTick(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lcom/buuz135/functionalstorage/block/tile/EnderDrawerTile;)V",
            at = @At("RETURN"))
    private void frequencylens$tickEnd(Level level, BlockPos pos, BlockState state, EnderDrawerTile self,
                                       CallbackInfo ci) {
        ActivityTracker.exit();
    }
}
