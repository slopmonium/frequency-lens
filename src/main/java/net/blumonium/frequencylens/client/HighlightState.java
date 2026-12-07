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

    public record Entry(Status status, String key, @Nullable ResourceKey<Level> dimension, int groups,
                        List<HighlightTarget> targets) {
        static final Entry EMPTY = new Entry(Status.NONE, "", null, 0, List.of());
    }

    private static final EnumMap<HighlightChannel, Entry> ENTRIES = new EnumMap<>(HighlightChannel.class);

    private HighlightState() {
    }

    public static void apply(ResourceKey<Level> dimension, HighlightPacket packet) {
        Entry entry = switch (packet.status()) {
            case CLEAR -> Entry.EMPTY;
            case SEARCHING -> new Entry(Status.SEARCHING, packet.key(), dimension, 0, List.of());
            case RESULT -> new Entry(Status.RESULT, packet.key(), dimension, packet.groups(),
                    List.copyOf(packet.targets()));
        };
        ENTRIES.put(packet.channel(), entry);
    }

    public static Entry get(HighlightChannel channel) {
        return ENTRIES.getOrDefault(channel, Entry.EMPTY);
    }

    public static void clearAll() {
        ENTRIES.clear();
    }
}
