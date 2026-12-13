package net.blumonium.frequencylens.scan;

import com.buuz135.functionalstorage.block.tile.EnderDrawerTile;
import com.buuz135.functionalstorage.inventory.BigInventoryHandler;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.items.IItemHandler;

import java.util.function.Consumer;

/** Functional Storage Ender Drawers. */
final class FunctionalStorageSource implements SourceProvider {

    @Override
    public void collect(BlockEntity blockEntity, Consumer<Candidate> out) {
        if (!(blockEntity instanceof EnderDrawerTile drawer)) {
            return;
        }
        String frequency = drawer.getFrequency();
        if (frequency == null || frequency.isEmpty()) {
            return;
        }
        out.accept(new Candidate(SourceType.ENDER_DRAWER, Frequencies.drawer(frequency),
                blockEntity.getBlockPos().immutable(), null, filter -> contains(drawer, filter)));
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

    private static boolean contains(EnderDrawerTile drawer, LensFilter filter) {
        if (filter.kind() != LensFilter.Kind.ITEM) {
            return false;
        }
        IItemHandler storage = drawer.getStorage();
        if (storage == null) {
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
     * as an empty stack. Such a drawer still counts as a place for the item, so check the stored types.
     */
    private static boolean isLockedTo(IItemHandler storage, LensFilter filter) {
        if (!(storage instanceof BigInventoryHandler handler) || !handler.isLocked()) {
            return false;
        }
        for (BigInventoryHandler.BigStack stored : handler.getStoredStacks()) {
            if (filter.matchesType(stored.getStack())) {
                return true;
            }
        }
        return false;
    }
}
