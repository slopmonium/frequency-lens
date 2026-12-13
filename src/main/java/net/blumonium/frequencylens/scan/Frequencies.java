package net.blumonium.frequencylens.scan;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Lens frequency keys. A key names one shared channel of one storage kind:
 * <ul>
 *     <li>{@code fs:<uuid>}: a Functional Storage Ender Drawer frequency</li>
 *     <li>{@code gt_item:<owner>:<color>} / {@code gt_fluid:<owner>:<color>}: a GregTech Ender Item /
 *     Fluid Link channel, where owner is {@code public} or the owning player's UUID</li>
 *     <li>{@code ae2_p2p:<hex>}: an Applied Energistics 2 P2P tunnel frequency, written as AE2 shows it
 *     (four hex digits). AE2 frequencies belong to one ME network, so two separate networks that happen
 *     to share a frequency are highlighted together.</li>
 * </ul>
 * Search results are grouped by these keys. Normal drawers, which have no frequency, are all grouped under
 * {@link #DRAWERS_GROUP}, which is never a lens frequency.
 *
 * <p>Lenses linked before keys had a prefix stored the bare drawer frequency; {@link #normalize} upgrades it.
 */
public final class Frequencies {
    public static final String DRAWER = "fs";
    public static final String GT_ITEM = "gt_item";
    public static final String GT_FLUID = "gt_fluid";
    public static final String AE2_P2P = "ae2_p2p";
    public static final String PUBLIC = "public";
    /** The search-result group of every normal (non-ender) drawer. Not a frequency. */
    public static final String DRAWERS_GROUP = "fs_drawers";

    private Frequencies() {
    }

    public static String drawer(String frequency) {
        return DRAWER + ":" + frequency;
    }

    public static String gtLink(boolean fluid, @Nullable UUID owner, String color) {
        return (fluid ? GT_FLUID : GT_ITEM) + ":" + (owner == null ? PUBLIC : owner.toString()) + ":" + color;
    }

    public static String p2p(short frequency) {
        return AE2_P2P + ":" + String.format("%04X", frequency);
    }

    /** How many of these result-group keys are real frequencies (all but {@link #DRAWERS_GROUP}). */
    public static int countFrequencies(java.util.Collection<String> keys) {
        return keys.size() - (keys.contains(DRAWERS_GROUP) ? 1 : 0);
    }

    @Nullable
    public static String normalize(@Nullable String key) {
        if (key == null || key.isEmpty()) {
            return null;
        }
        return key.indexOf(':') < 0 ? drawer(key) : key;
    }

    /**
     * A short, readable name for a key: "b65718c7" for a drawer, "Item Link FF0000FF" for a GT link,
     * "P2P 1A2B" for an AE2 P2P tunnel.
     */
    public static MutableComponent describe(String key) {
        if (key.equals(DRAWERS_GROUP)) {
            return Component.translatable("frequencylens.frequency." + DRAWERS_GROUP);
        }
        String[] parts = key.split(":", 3);
        if (parts.length == 2 && parts[0].equals(AE2_P2P)) {
            return Component.translatable("frequencylens.frequency." + AE2_P2P, parts[1]);
        }
        if (parts.length == 3 && (parts[0].equals(GT_ITEM) || parts[0].equals(GT_FLUID))) {
            MutableComponent name = Component.translatable("frequencylens.frequency." + parts[0], parts[2]);
            return parts[1].equals(PUBLIC) ? name : Component.translatable("frequencylens.frequency.private", name);
        }
        String raw = parts.length >= 2 && parts[0].equals(DRAWER) ? key.substring(DRAWER.length() + 1) : key;
        return Component.literal(raw.length() <= 8 ? raw : raw.substring(0, 8));
    }
}
