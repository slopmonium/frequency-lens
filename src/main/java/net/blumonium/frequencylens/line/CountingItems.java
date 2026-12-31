package net.blumonium.frequencylens.line;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;

/**
 * A neighbour's inventory, for a block that is about to move things to or from it: reports what is really moved.
 *
 * @param side the side of the block doing the moving that the inventory is on
 */
public record CountingItems(IItemHandler items, Level level, BlockPos pos, Direction side) implements IItemHandler {
    public static LazyOptional<IItemHandler> wrap(LazyOptional<IItemHandler> items, Level level, BlockPos pos, Direction side) {
        return items.lazyMap(found -> new CountingItems(found, level, pos, side));
    }

    @Override
    public int getSlots() {
        return items.getSlots();
    }

    @Override
    public ItemStack getStackInSlot(int slot) {
        return items.getStackInSlot(slot);
    }

    @Override
    public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        if (simulate) {
            return items.insertItem(slot, stack, true);
        }
        ItemStack given = stack.copy();
        ItemStack left = items.insertItem(slot, stack, false);
        LineFlows.moved(level, pos, side, true, given, given.getCount() - left.getCount());
        return left;
    }

    @Override
    public ItemStack extractItem(int slot, int amount, boolean simulate) {
        ItemStack taken = items.extractItem(slot, amount, simulate);
        if (!simulate) {
            LineFlows.moved(level, pos, side, false, taken, taken.getCount());
        }
        return taken;
    }

    @Override
    public int getSlotLimit(int slot) {
        return items.getSlotLimit(slot);
    }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
        return items.isItemValid(slot, stack);
    }
}
