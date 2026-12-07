package net.blumonium.frequencylens.scan;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/** Finds the frequency-linked storages of one mod in block entities. Server thread only. */
public interface SourceProvider {

    /** Reports every frequency-linked storage in or on {@code blockEntity}. */
    void collect(BlockEntity blockEntity, Consumer<Candidate> out);

    /**
     * Whether right-clicking {@code face} of this block entity with the lens should link to it.
     * Called on both sides, so it must only rely on client-synced state.
     */
    boolean isLinkable(BlockEntity blockEntity, Direction face);

    /** The frequency key to link to when {@code face} is clicked, or null if it has none yet. Server only. */
    @Nullable
    String frequencyAt(BlockEntity blockEntity, Direction face);
}
