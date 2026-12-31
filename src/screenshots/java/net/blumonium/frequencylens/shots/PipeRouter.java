package net.blumonium.frequencylens.shots;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.Predicate;

/** Finds a short way for a pipe through the empty blocks of a scene. */
final class PipeRouter {
    private static final int MOST = 400_000;

    private static final double EAGER = 1.01;

    private record Stop(BlockPos pos, double estimate) {
    }

    private PipeRouter() {
    }

    /** From any of {@code from} to {@code to}, both included. */
    static List<BlockPos> path(Set<BlockPos> from, BlockPos to, Predicate<BlockPos> free) {
        Map<BlockPos, BlockPos> before = new HashMap<>();
        Map<BlockPos, Integer> steps = new HashMap<>();
        // A little more than the distance, so it goes straight for the target instead of trying every way as short.
        PriorityQueue<Stop> toVisit = new PriorityQueue<>(Comparator.comparingDouble(Stop::estimate));
        from.forEach(pos -> {
            before.put(pos, pos);
            steps.put(pos, 0);
            toVisit.add(new Stop(pos, to.distManhattan(pos) * EAGER));
        });
        while (!toVisit.isEmpty() && before.size() < MOST) {
            BlockPos at = toVisit.poll().pos;
            if (at.equals(to)) {
                List<BlockPos> path = new ArrayList<>(List.of(at));
                while (!before.get(at).equals(at)) {
                    at = before.get(at);
                    path.add(0, at);
                }
                return path;
            }
            for (Direction side : Direction.values()) {
                BlockPos next = at.relative(side);
                if (!before.containsKey(next) && (next.equals(to) || free.test(next))) {
                    int step = steps.get(at) + 1;
                    before.put(next, at);
                    steps.put(next, step);
                    toVisit.add(new Stop(next, step + to.distManhattan(next) * EAGER));
                }
            }
        }
        throw new IllegalStateException("No way for a pipe to " + to + " from " + from.iterator().next() + " in " + before.size() + " places");
    }

    static Direction direction(BlockPos from, BlockPos to) {
        return Direction.getNearest(to.getX() - from.getX(), to.getY() - from.getY(), to.getZ() - from.getZ());
    }
}
