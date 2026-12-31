package net.blumonium.frequencylens.shots;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Finds a short way for a pipe through the empty blocks of a scene. */
final class PipeRouter {
    private static final int MOST = 400_000;

    private PipeRouter() {
    }

    /** From any of {@code from} to {@code to}, both included. */
    static List<BlockPos> path(ServerLevel level, Set<BlockPos> from, BlockPos to) {
        Map<BlockPos, BlockPos> before = new HashMap<>();
        Deque<BlockPos> toVisit = new ArrayDeque<>();
        from.forEach(pos -> {
            before.put(pos, pos);
            toVisit.add(pos);
        });
        while (!toVisit.isEmpty() && before.size() < MOST) {
            BlockPos at = toVisit.poll();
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
                if (!before.containsKey(next) && level.isEmptyBlock(next)) {
                    before.put(next, at);
                    toVisit.add(next);
                }
            }
        }
        throw new IllegalStateException("No way for a pipe to " + to);
    }

    static Direction direction(BlockPos from, BlockPos to) {
        return Direction.getNearest(to.getX() - from.getX(), to.getY() - from.getY(), to.getZ() - from.getZ());
    }
}
