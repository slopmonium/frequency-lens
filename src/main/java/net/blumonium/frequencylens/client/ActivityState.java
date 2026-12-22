package net.blumonium.frequencylens.client;

import net.blumonium.frequencylens.network.ActivityPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/** Client-side copy of which highlighted storages have recent activity (see the activity arrows). Render thread only. */
public final class ActivityState {
    private record Key(BlockPos pos, @Nullable Direction face) {
    }

    private static Map<Key, Integer> flags = Map.of();

    private ActivityState() {
    }

    static void apply(ActivityPacket packet) {
        Map<Key, Integer> next = new HashMap<>();
        for (ActivityPacket.Entry entry : packet.entries()) {
            next.put(new Key(entry.pos(), entry.face()), entry.flags());
        }
        flags = next;
    }

    /** {@code ActivityTracker.IN} and/or {@code OUT} for this storage, or 0. */
    public static int flags(BlockPos pos, @Nullable Direction face) {
        return flags.getOrDefault(new Key(pos, face), 0);
    }

    public static boolean isEmpty() {
        return flags.isEmpty();
    }

    public static void clear() {
        flags = Map.of();
    }
}
