package net.blumonium.frequencylens.multiblock;

import net.blumonium.frequencylens.FrequencyLens;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

/** The installed {@link MultiblockInspector}. GregTech's is only class-loaded when GregTech is present. */
public final class Multiblocks {
    @Nullable
    private static MultiblockInspector inspector;
    private static boolean initialised;

    private Multiblocks() {
    }

    /** Null when GregTech isn't installed, or its version has a different API. */
    @Nullable
    public static synchronized MultiblockInspector inspector() {
        if (!initialised) {
            initialised = true;
            if (isAvailable()) {
                try {
                    inspector = net.blumonium.frequencylens.compat.gtceu.multiblock.GtceuMultiblockInspector.create();
                } catch (Throwable t) {
                    FrequencyLens.LOGGER.error("Could not enable GregTech multiblock support", t);
                }
            }
        }
        return inspector;
    }

    public static boolean isAvailable() {
        return ModList.get().isLoaded("gtceu");
    }
}
