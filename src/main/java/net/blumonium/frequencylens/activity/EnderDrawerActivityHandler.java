package net.blumonium.frequencylens.activity;

import com.buuz135.functionalstorage.block.tile.EnderDrawerTile;
import com.buuz135.functionalstorage.inventory.ILockable;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.NotNull;

/**
 * One Ender Drawer's view of its frequency's shared inventory. It behaves exactly like the shared inventory,
 * but moves made through it are pinned to its drawer (see {@link ActivityTracker}). Pipes and hoppers get one
 * from the drawer's capability, and a storage controller holds one per linked Ender Drawer.
 */
public final class EnderDrawerActivityHandler implements IItemHandler, ILockable {
    private final EnderDrawerTile drawer;
    private final IItemHandler shared;

    public EnderDrawerActivityHandler(EnderDrawerTile drawer, IItemHandler shared) {
        this.drawer = drawer;
        this.shared = shared;
    }

    @Override
    public int getSlots() {
        return shared.getSlots();
    }

    @Override
    public @NotNull ItemStack getStackInSlot(int slot) {
        return shared.getStackInSlot(slot);
    }

    @Override
    public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
        ActivityTracker.enter(drawer);
        try {
            return shared.insertItem(slot, stack, simulate);
        } finally {
            ActivityTracker.exit();
        }
    }

    @Override
    public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
        ActivityTracker.enter(drawer);
        try {
            return shared.extractItem(slot, amount, simulate);
        } finally {
            ActivityTracker.exit();
        }
    }

    @Override
    public int getSlotLimit(int slot) {
        return shared.getSlotLimit(slot);
    }

    @Override
    public boolean isItemValid(int slot, @NotNull ItemStack stack) {
        return shared.isItemValid(slot, stack);
    }

    /** A storage controller asks its drawers whether they are locked. */
    @Override
    public boolean isLocked() {
        return shared instanceof ILockable lockable && lockable.isLocked();
    }
}
