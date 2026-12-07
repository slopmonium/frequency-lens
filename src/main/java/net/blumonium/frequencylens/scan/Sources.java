package net.blumonium.frequencylens.scan;

import net.blumonium.frequencylens.FrequencyLens;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * The installed {@link SourceProvider}s. Providers for optional mods are created through a holder class
 * that is only loaded when that mod is present, so the mod's classes are never touched otherwise.
 */
public final class Sources {
    private static final List<SourceProvider> PROVIDERS = new ArrayList<>();
    private static boolean initialised;

    private Sources() {
    }

    public static synchronized void init() {
        if (initialised) {
            return;
        }
        initialised = true;
        PROVIDERS.add(new FunctionalStorageSource());
        if (ModList.get().isLoaded("gtceu")) {
            try {
                PROVIDERS.add(net.blumonium.frequencylens.compat.gtceu.GtceuEnderLinks.create());
            } catch (Throwable t) {
                // A GregTech version with a different API: carry on without its links rather than crash.
                FrequencyLens.LOGGER.error("Could not enable GregTech Ender Link support", t);
            }
        }
    }

    private static List<SourceProvider> providers() {
        if (!initialised) {
            init();
        }
        return PROVIDERS;
    }

    public static void collect(BlockEntity blockEntity, Consumer<Candidate> out) {
        for (SourceProvider provider : providers()) {
            provider.collect(blockEntity, out);
        }
    }

    @Nullable
    public static SourceProvider linkable(BlockEntity blockEntity, Direction face) {
        for (SourceProvider provider : providers()) {
            if (provider.isLinkable(blockEntity, face)) {
                return provider;
            }
        }
        return null;
    }
}
