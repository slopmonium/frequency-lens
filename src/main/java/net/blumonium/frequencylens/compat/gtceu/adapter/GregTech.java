package net.blumonium.frequencylens.compat.gtceu.adapter;

import net.blumonium.frequencylens.FrequencyLens;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Supplier;

/**
 * Picks the {@link GregTechAdapter} for the installed GregTech, by the classes it has: the variants share a mod id,
 * and their version numbers say nothing about each other. To support another variant, implement the interface and
 * add it to {@link #VARIANTS}.
 *
 * <p>Only loaded when GregTech is installed.
 */
public final class GregTech {
    /** @param classes all of these must exist; the adapter isn't touched before that is known */
    private record Variant(String name, List<String> classes, Supplier<GregTechAdapter> adapter) {
    }

    private static final List<Variant> VARIANTS = List.of(new Variant("StarT fork", StarTAdapter.CLASSES, StarTAdapter::new));

    @Nullable
    private static final GregTechAdapter ADAPTER = find();

    private GregTech() {
    }

    public static boolean isSupported() {
        return ADAPTER != null;
    }

    public static GregTechAdapter adapter() {
        if (ADAPTER == null) {
            throw new IllegalStateException("This GregTech isn't supported");
        }
        return ADAPTER;
    }

    @Nullable
    private static GregTechAdapter find() {
        String version = ModList.get().getModContainerById("gtceu")
                .map(mod -> mod.getModInfo().getVersion().toString()).orElse("?");
        for (Variant variant : VARIANTS) {
            if (variant.classes.stream().allMatch(GregTech::exists)) {
                FrequencyLens.LOGGER.info("Multiblock Lens: using GregTech {} ({})", version, variant.name);
                return variant.adapter.get();
            }
        }
        FrequencyLens.LOGGER.warn("Multiblock Lens: GregTech {} isn't supported, so the lens is off. It needs one of: {}",
                version, String.join(", ", VARIANTS.stream().map(Variant::name).toList()));
        return null;
    }

    private static boolean exists(String name) {
        try {
            Class.forName(name, false, GregTech.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }
}
