package net.blumonium.frequencylens.scan;

import com.buuz135.functionalstorage.block.tile.CompactingDrawerTile;
import com.buuz135.functionalstorage.block.tile.DrawerTile;
import com.buuz135.functionalstorage.block.tile.EnderDrawerTile;
import com.buuz135.functionalstorage.block.tile.ItemControllableDrawerTile;
import com.buuz135.functionalstorage.block.tile.SimpleCompactingDrawerTile;
import com.buuz135.functionalstorage.inventory.BigInventoryHandler;
import com.buuz135.functionalstorage.inventory.CompactingInventoryHandler;
import com.buuz135.functionalstorage.inventory.ILockable;
import com.buuz135.functionalstorage.util.CompactingUtil;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.items.IItemHandler;

import java.util.function.Consumer;

/**
 * Functional Storage drawers: Ender Drawers (shared by frequency, can be linked) and normal drawers
 * (standard, compacting and simple compacting, framed or not: each its own storage, searched only).
 * Storage controllers and their extensions are left out: they expose every connected drawer, which is
 * already found on its own.
 */
final class FunctionalStorageSource implements SourceProvider {

    @Override
    public void collect(BlockEntity blockEntity, Consumer<Candidate> out) {
        if (isNormalDrawer(blockEntity)) {
            ItemControllableDrawerTile<?> drawer = (ItemControllableDrawerTile<?>) blockEntity;
            out.accept(new Candidate(SourceType.DRAWER, Frequencies.DRAWERS_GROUP,
                    blockEntity.getBlockPos().immutable(), null, filter -> contains(drawer.getStorage(), filter),
                    false));
            return;
        }
        if (!(blockEntity instanceof EnderDrawerTile drawer)) {
            return;
        }
        String frequency = drawer.getFrequency();
        if (frequency == null || frequency.isEmpty()) {
            return;
        }
        out.accept(new Candidate(SourceType.ENDER_DRAWER, Frequencies.drawer(frequency),
                blockEntity.getBlockPos().immutable(), null, filter -> contains(drawer.getStorage(), filter)));
    }

    @Override
    public boolean isLinkable(BlockEntity blockEntity, BlockHitResult hit) {
        return blockEntity instanceof EnderDrawerTile;
    }

    /** A drawer has one frequency, so any face links to it. */
    @Override
    public LinkAttempt link(BlockEntity blockEntity, BlockHitResult hit) {
        String frequency = blockEntity instanceof EnderDrawerTile drawer ? drawer.getFrequency() : null;
        return frequency == null || frequency.isEmpty()
                ? LinkAttempt.failed("message.frequencylens.no_frequency")
                : LinkAttempt.linked(Frequencies.drawer(frequency));
    }

    private static boolean isNormalDrawer(BlockEntity blockEntity) {
        return blockEntity instanceof DrawerTile || blockEntity instanceof CompactingDrawerTile
                || blockEntity instanceof SimpleCompactingDrawerTile;
    }

    private static boolean contains(IItemHandler storage, LensFilter filter) {
        if (filter.kind() != LensFilter.Kind.ITEM || storage == null) {
            return false;
        }
        for (int slot = 0; slot < storage.getSlots(); slot++) {
            if (filter.matches(storage.getStackInSlot(slot))) {
                return true;
            }
        }
        return isLockedTo(storage, filter);
    }

    /**
     * A locked drawer keeps the item it is locked to even when it holds none of it, and reports that slot
     * as an empty stack. Such a drawer still counts as a place for the item, so check the stored types:
     * a standard (or Ender) drawer's stored stacks, or a compacting drawer's compression results.
     */
    private static boolean isLockedTo(IItemHandler storage, LensFilter filter) {
        if (!(storage instanceof ILockable lockable) || !lockable.isLocked()) {
            return false;
        }
        if (storage instanceof BigInventoryHandler handler) {
            for (BigInventoryHandler.BigStack stored : handler.getStoredStacks()) {
                if (filter.matchesType(stored.getStack())) {
                    return true;
                }
            }
        } else if (storage instanceof CompactingInventoryHandler compacting && compacting.isSetup()) {
            for (CompactingUtil.Result result : compacting.getResultList()) {
                if (filter.matchesType(result.getResult())) {
                    return true;
                }
            }
        }
        return false;
    }
}
