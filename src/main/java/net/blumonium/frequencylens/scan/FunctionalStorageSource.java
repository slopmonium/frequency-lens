package net.blumonium.frequencylens.scan;

import com.buuz135.functionalstorage.block.tile.EnderDrawerTile;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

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
    public boolean isLinkable(BlockEntity blockEntity, Direction face) {
        return blockEntity instanceof EnderDrawerTile;
    }

    @Override
    @Nullable
    public String frequencyAt(BlockEntity blockEntity, Direction face) {
        if (!(blockEntity instanceof EnderDrawerTile drawer)) {
            return null;
        }
        String frequency = drawer.getFrequency();
        return frequency == null || frequency.isEmpty() ? null : Frequencies.drawer(frequency);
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
