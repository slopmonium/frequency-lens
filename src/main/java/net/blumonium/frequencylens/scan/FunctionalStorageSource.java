package net.blumonium.frequencylens.scan;

import com.buuz135.functionalstorage.block.tile.EnderDrawerTile;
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
        return false;
    }
}
