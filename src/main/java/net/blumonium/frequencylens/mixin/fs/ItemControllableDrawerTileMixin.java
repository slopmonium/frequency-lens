package net.blumonium.frequencylens.mixin.fs;

import com.buuz135.functionalstorage.block.tile.ItemControllableDrawerTile;
import net.blumonium.frequencylens.activity.ActivityTracker;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * While a drawer handles a player's click or runs its own tick (where its upgrades push and pull items), moves
 * in its inventory belong to it. This matters for Ender Drawers, whose inventory is shared by a frequency.
 */
@Mixin(value = ItemControllableDrawerTile.class, remap = false)
public abstract class ItemControllableDrawerTileMixin {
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
    @Inject(method = "serverTick(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lcom/buuz135/functionalstorage/block/tile/ItemControllableDrawerTile;)V",
            at = @At("HEAD"))
    private void frequencylens$tickStart(Level level, BlockPos pos, BlockState state, ItemControllableDrawerTile<?> self,
                                         CallbackInfo ci) {
        ActivityTracker.enter((BlockEntity) (Object) this);
    }

    @Inject(method = "serverTick(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lcom/buuz135/functionalstorage/block/tile/ItemControllableDrawerTile;)V",
            at = @At("RETURN"))
    private void frequencylens$tickEnd(Level level, BlockPos pos, BlockState state, ItemControllableDrawerTile<?> self,
                                       CallbackInfo ci) {
        ActivityTracker.exit();
    }
}
