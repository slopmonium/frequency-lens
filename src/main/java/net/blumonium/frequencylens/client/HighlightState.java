package net.blumonium.frequencylens.client;

import net.blumonium.frequencylens.network.HighlightChannel;
import net.blumonium.frequencylens.network.HighlightPacket;
import net.blumonium.frequencylens.network.HighlightTarget;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.List;

/** Client-side copy of the latest results for each highlight channel. Render thread only. */
public final class HighlightState {
    public enum Status {
        NONE,
        SEARCHING,
        RESULT
    }

    /**
     * @param frequencies the distinct frequencies in {@code targets}; a target's group indexes this
     * @param colors      outline colour (0xRRGGBB) for each frequency, all different
     * @param counts      number of targets on each frequency
     */
    public record Entry(Status status, String key, @Nullable ResourceKey<Level> dimension, List<String> frequencies,
                        int[] colors, int[] counts, List<HighlightTarget> targets) {
        static final Entry EMPTY = new Entry(Status.NONE, "", null, List.of(), new int[0], new int[0], List.of());

        public int groups() {
            return frequencies.size();
        }

        /** The outline colour for a target's group, or {@code fallback} if the group is unknown. */
        public int color(int group, int fallback) {
            return group >= 0 && group < colors.length ? colors[group] : fallback;
        }
    }

    private static final EnumMap<HighlightChannel, Entry> ENTRIES = new EnumMap<>(HighlightChannel.class);

    private HighlightState() {
    }

    public static void apply(ResourceKey<Level> dimension, HighlightPacket packet) {
        Entry entry = switch (packet.status()) {
            case CLEAR -> Entry.EMPTY;
            case SEARCHING -> new Entry(Status.SEARCHING, packet.key(), dimension, List.of(), new int[0], new int[0],
                    List.of());
            case RESULT -> result(dimension, packet);
        };
        ENTRIES.put(packet.channel(), entry);
    }

    private static Entry result(ResourceKey<Level> dimension, HighlightPacket packet) {
        List<String> frequencies = List.copyOf(packet.frequencies());
        int[] counts = new int[frequencies.size()];
        for (HighlightTarget target : packet.targets()) {
            if (target.group() >= 0 && target.group() < counts.length) {
                counts[target.group()]++;
            }
        }
        return new Entry(Status.RESULT, packet.key(), dimension, frequencies, FrequencyColors.assign(frequencies),
                counts, List.copyOf(packet.targets()));
    }

    public static Entry get(HighlightChannel channel) {
        return ENTRIES.getOrDefault(channel, Entry.EMPTY);
    }

    public static void clearAll() {
        ENTRIES.clear();
    }
}
