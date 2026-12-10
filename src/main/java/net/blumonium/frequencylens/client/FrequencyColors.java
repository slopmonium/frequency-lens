package net.blumonium.frequencylens.client;

import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Picks a distinct, readable outline colour for each frequency in a search result.
 *
 * <p>Colours come from a fixed palette of bright, well-separated hues that stay legible against sky,
 * grass, stone and dark caves. Purple is left out: it belongs to the linked-frequency outlines. Each
 * frequency prefers the palette slot its key hashes to, so the same storage network keeps its colour
 * from one search to the next. When two frequencies want the same slot, the next free one is used
 * instead, so colours within one result never repeat while the palette lasts. Results with more
 * frequencies than palette colours get extra hues spread around the colour wheel.
 */
public final class FrequencyColors {
    /** 0xRRGGBB. Order matters only for collisions (the next slot is tried). */
    static final int[] PALETTE = {
            0xFFC72E, // gold
            0x2EE6E6, // cyan
            0xFF4D4D, // red
            0x9BEF2E, // lime
            0x4E8CFF, // blue
            0xFF8C1A, // orange
            0xFF66CC, // pink
            0x5CFFB0, // mint
            0xF2F2F2, // white
    };

    private FrequencyColors() {
    }

    /** One colour (0xRRGGBB) per frequency key, all different. */
    public static int[] assign(List<String> frequencies) {
        int[] colors = new int[frequencies.size()];
        boolean[] taken = new boolean[PALETTE.length];
        // Resolve collisions in key order, so the outcome doesn't depend on which storage was found first.
        Integer[] order = new Integer[frequencies.size()];
        for (int i = 0; i < order.length; i++) {
            order[i] = i;
        }
        Arrays.sort(order, (a, b) -> frequencies.get(a).compareTo(frequencies.get(b)));

        List<Integer> overflow = new ArrayList<>();
        for (int index : order) {
            int preferred = Math.floorMod(frequencies.get(index).hashCode(), PALETTE.length);
            int slot = -1;
            for (int probe = 0; probe < PALETTE.length; probe++) {
                int candidate = (preferred + probe) % PALETTE.length;
                if (!taken[candidate]) {
                    slot = candidate;
                    break;
                }
            }
            if (slot < 0) {
                overflow.add(index);
            } else {
                taken[slot] = true;
                colors[index] = PALETTE[slot];
            }
        }
        for (int i = 0; i < overflow.size(); i++) {
            colors[overflow.get(i)] = extraHue(i);
        }
        return colors;
    }

    /** Extra colours: golden-ratio steps around the hue wheel, skipping the violets near ender purple. */
    static int extraHue(int n) {
        float hue = (0.08F + n * 0.618034F) % 1.0F;
        if (hue > 0.68F && hue < 0.86F) {
            hue = (hue + 0.18F) % 1.0F;
        }
        return Mth.hsvToRgb(hue, 0.65F, 1.0F) & 0xFFFFFF;
    }
}
