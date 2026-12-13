package net.blumonium.frequencylens.scan;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

/**
 * One frequency-linked storage found in the world.
 *
 * @param type      what kind of storage it is
 * @param frequency the shared channel it belongs to, as a lens frequency key (see {@link Frequencies})
 * @param pos       the block it is in or on
 * @param face      for a cover, the block face it sits on; null for a whole block
 * @param contents  tests whether the storage holds something matching a filter
 * @param shared    whether {@code frequency} is a real shared channel. Storages on one shared frequency
 *                  share contents, so callers may cache the answer per frequency; they can be linked to
 *                  and highlighted as a frequency. A normal drawer has no frequency: it is reported under
 *                  {@link Frequencies#DRAWERS_GROUP} with {@code shared} false, and checked on its own.
 */
public record Candidate(SourceType type, String frequency, BlockPos pos, @Nullable Direction face,
                        Predicate<LensFilter> contents, boolean shared) {

    /** A storage on a shared frequency. */
    public Candidate(SourceType type, String frequency, BlockPos pos, @Nullable Direction face,
                     Predicate<LensFilter> contents) {
        this(type, frequency, pos, face, contents, true);
    }
}
