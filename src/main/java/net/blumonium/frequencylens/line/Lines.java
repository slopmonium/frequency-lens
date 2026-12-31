package net.blumonium.frequencylens.line;

import net.blumonium.frequencylens.FrequencyLens;
import net.blumonium.frequencylens.multiblock.Multiblocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fml.ModList;

import java.util.ArrayList;
import java.util.List;

/** The {@link LineProvider}s of the installed mods. Each is only class-loaded when its mod is present. */
public final class Lines {
    private static List<LineProvider> providers;

    private interface Factory {
        LineProvider create() throws ReflectiveOperationException;
    }

    private Lines() {
    }

    static synchronized List<LineProvider> providers() {
        if (providers == null) {
            List<LineProvider> found = new ArrayList<>();
            if (Multiblocks.inspector() != null) {
                add(found, "gtceu", () -> net.blumonium.frequencylens.compat.gtceu.multiblock.GregTechLines.create());
            }
            // Without machines there is nothing to say about a line.
            if (!found.isEmpty()) {
                add(found, "pipez", () -> net.blumonium.frequencylens.compat.pipez.PipezLines.create());
                add(found, "ae2", () -> net.blumonium.frequencylens.compat.ae2.Ae2Lines.create());
                found.add(new StorageLines());
            }
            providers = List.copyOf(found);
        }
        return providers;
    }

    private static void add(List<LineProvider> providers, String mod, Factory factory) {
        if (ModList.get().isLoaded(mod)) {
            try {
                providers.add(factory.create());
            } catch (ReflectiveOperationException | LinkageError e) {
                FrequencyLens.LOGGER.error("The Line Lens can't follow {}", mod, e);
            }
        }
    }

    /** Whether there are machines to watch: that takes a supported GregTech. */
    public static boolean isAvailable() {
        return !providers().isEmpty();
    }

    /** Whether a line can be watched from here. Also works on the client. */
    public static boolean isStart(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        BlockEntity block = level.getBlockEntity(pos);
        return providers().stream().anyMatch(provider -> provider.isStart(state, block));
    }
}
