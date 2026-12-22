package net.blumonium.frequencylens.mixin.fs;

import com.buuz135.functionalstorage.block.tile.EnderDrawerTile;
import com.buuz135.functionalstorage.block.tile.ItemControllableDrawerTile;
import com.buuz135.functionalstorage.util.ConnectedDrawers;
import net.blumonium.frequencylens.activity.EnderDrawerActivityHandler;
import net.minecraftforge.items.IItemHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * A storage controller keeps one inventory per linked drawer and moves items through the one it picks. For an
 * Ender Drawer, that is the drawer's own view of the shared inventory, so the controller's moves are pinned
 * to the exact drawer it used, even when two linked drawers share a frequency.
 */
@Mixin(value = ConnectedDrawers.class, remap = false)
public abstract class ConnectedDrawersMixin {
    @Redirect(method = "rebuild", at = @At(value = "INVOKE",
            target = "Lcom/buuz135/functionalstorage/block/tile/ItemControllableDrawerTile;getStorage()Lnet/minecraftforge/items/IItemHandler;"))
    private IItemHandler frequencylens$drawerView(ItemControllableDrawerTile<?> drawer) {
        IItemHandler storage = drawer.getStorage();
        if (drawer instanceof EnderDrawerTile ender && ender.getLevel() != null && !ender.getLevel().isClientSide
                && storage != null) {
            return new EnderDrawerActivityHandler(ender, storage);
        }
        return storage;
    }
}
