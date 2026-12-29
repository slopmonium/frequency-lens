package net.blumonium.frequencylens.compat.gtceu.multiblock;

import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.MultiblockState;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.CleanroomMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;

/**
 * The size a cleanroom is being built to. GregTech measures along one line each way from the controller, and
 * when a block on such a line is missing it falls back to some other size, for which nearly every block of the
 * room is wrong. This picks the size that fits the most of what is built instead.
 *
 * <p>Distances are counted from the controller, in the middle of the ceiling, to the walls and the floor.
 */
final class CleanroomPlan implements SizePlan {
    // GregTech's limits; its constants for them don't cover the largest size.
    private static final int MIN_DISTANCE = CleanroomMachine.MIN_RADIUS;
    private static final int MAX_DISTANCE = 7;
    private static final int MIN_DEPTH = CleanroomMachine.MIN_DEPTH;
    private static final int MAX_DEPTH = 14;

    /** How far to look, to recognise a room that is too large. */
    private static final int REACH = 16;
    private static final int REACH_DOWN = 24;
    private static final int SIZE = 2 * REACH + 1;
    /** How far from the controller's own rows to look for walls and floor. */
    private static final int SPREAD = 2;
    private static final int CANDIDATES = 2;
    /** A size GregTech doesn't allow has to fit clearly better than one it does. */
    private static final double NOT_ALLOWED = 0.85;

    private static final Direction[] SIDES = {Direction.WEST, Direction.EAST, Direction.NORTH, Direction.SOUTH};

    // What can go where; the first six are GregTech's own rules for those places.
    private static final int FLOOR_EDGE = 0;
    private static final int FLOOR = 1;
    private static final int FLOOR_CENTRE = 2;
    private static final int WALL = 3;
    private static final int CEILING_EDGE = 4;
    private static final int CEILING = 5;
    /** What GregTech measures the width by. */
    private static final int MEASURED_WALL = 6;
    /** What GregTech measures the height by. */
    private static final int MEASURED_FLOOR = 7;

    private final CleanroomMachine room;
    private final ServerLevel level;
    private final BlockPos center;
    private final TraceabilityPredicate[] rules;
    private final TraceabilityPredicate inside;
    private final TraceabilityPredicate controller;
    private final int gregTechDepth;
    private final MultiblockState probe;
    /** Per place and block: 0 not looked at yet, 1 fits, 2 doesn't. */
    private final byte[][] known = new byte[8][SIZE * SIZE * (REACH_DOWN + 1)];

    private int west;
    private int east;
    private int north;
    private int south;
    private int depth;

    private CleanroomPlan(CleanroomMachine room, ServerLevel level, TraceabilityPredicate[][][] cells, int[] offset,
                          int[][] repeats) {
        this.room = room;
        this.level = level;
        this.center = room.getPos();
        this.rules = new TraceabilityPredicate[] {cells[0][0][0], cells[0][1][1], cells[0][offset[1]][offset[0]],
                cells[1][0][0], cells[2][0][0], cells[2][1][1]};
        this.inside = cells[1][1][1];
        this.controller = cells[2][offset[1]][offset[0]];
        this.gregTechDepth = repeats[1][0] + 1;
        this.probe = new MultiblockState(level, center);
        this.probe.clean();
        measure();
        // The one rule that depends on the size: pass-through hatches may take up a quarter of the floor area.
        for (SimplePredicate rule : rules[WALL].limited) {
            List<net.minecraft.world.level.block.Block> blocks = PartNames.candidates(rule);
            if (!blocks.isEmpty() && PartAbility.PASSTHROUGH_HATCH.isApplicable(blocks.get(0))) {
                rule.maxCount = width() * length() / 4;
            }
        }
    }

    /** Null when the pattern isn't laid out like GregTech's cleanroom, as an add-on's might not be. */
    @Nullable
    static CleanroomPlan of(CleanroomMachine room, ServerLevel level, TraceabilityPredicate[][][] cells, int[] offset,
                            int[][] repeats) {
        boolean asExpected = cells.length == 3 && offset[2] == 2 && repeats[1][0] == repeats[1][1]
                && cells[0].length >= 5 && cells[0][0].length >= 5 && offset[0] >= 2 && offset[1] >= 2
                && cells[1][1][1].isAny() && !cells[1][0][0].isAny();
        return asExpected ? new CleanroomPlan(room, level, cells, offset, repeats) : null;
    }

    // ---- finding the size --------------------------------------------------------------------------

    private void measure() {
        List<List<Integer>> sides = new ArrayList<>();
        for (Direction side : SIDES) {
            sides.add(wallDistances(side));
        }
        // The controller belongs in the middle, so where one wall is, the opposite one should be too.
        List<Integer> wests = candidates(sides.get(0), sides.get(1), MIN_DISTANCE);
        List<Integer> easts = candidates(sides.get(1), sides.get(0), MIN_DISTANCE);
        List<Integer> norths = candidates(sides.get(2), sides.get(3), MIN_DISTANCE);
        List<Integer> souths = candidates(sides.get(3), sides.get(2), MIN_DISTANCE);
        List<Integer> depths = candidates(floorDepths(), wallEnds(sides), MIN_DEPTH);
        double best = -1;
        for (int w : wests) {
            for (int e : easts) {
                for (int n : norths) {
                    for (int s : souths) {
                        int lowest = firstFloor(w, e, n, s);
                        for (int d : depths) {
                            if (d > lowest) {
                                break;
                            }
                            double score = score(w, e, n, s, d);
                            if (score > best + 1.0e-9) { // on a tie, the smaller room
                                best = score;
                                west = w;
                                east = e;
                                north = n;
                                south = s;
                                depth = d;
                            }
                        }
                    }
                }
            }
        }
    }

    /** The likeliest distances of a wall: GregTech's own measurement, then where most rows first meet one. */
    private List<Integer> wallDistances(Direction side) {
        int[] votes = new int[REACH + 1];
        Direction along = side.getClockWise();
        for (int y = 0; y <= REACH_DOWN; y++) {
            for (int a = -SPREAD; a <= SPREAD; a++) {
                for (int d = 1; d <= REACH; d++) {
                    if (fits(MEASURED_WALL, side.getStepX() * d + along.getStepX() * a, y,
                            side.getStepZ() * d + along.getStepZ() * a)) {
                        votes[d] += y == 0 && a == 0 ? 1000 : 1;
                        break;
                    }
                }
            }
        }
        return mostVotes(votes);
    }

    private List<Integer> floorDepths() {
        int[] votes = new int[REACH_DOWN + 1];
        for (int x = -SPREAD; x <= SPREAD; x++) {
            for (int z = -SPREAD; z <= SPREAD; z++) {
                for (int y = 1; y <= REACH_DOWN; y++) {
                    if (fits(MEASURED_FLOOR, x, y, z)) {
                        votes[y] += x == 0 && z == 0 ? 1000 : 1;
                        break;
                    }
                }
            }
        }
        return mostVotes(votes);
    }

    /** Where the walls stop, for a room without a floor. */
    private List<Integer> wallEnds(List<List<Integer>> sides) {
        int[] votes = new int[REACH_DOWN + 1];
        for (int i = 0; i < SIDES.length; i++) {
            Direction along = SIDES[i].getClockWise();
            for (int d : sides.get(i)) {
                for (int a = -SPREAD; a <= SPREAD; a++) {
                    int y = 0;
                    while (y < REACH_DOWN && fits(WALL, SIDES[i].getStepX() * d + along.getStepX() * a, y + 1,
                            SIDES[i].getStepZ() * d + along.getStepZ() * a)) {
                        y++;
                    }
                    votes[y]++;
                }
            }
        }
        votes[0] = 0;
        return mostVotes(votes);
    }

    private static List<Integer> mostVotes(int[] votes) {
        List<Integer> found = new ArrayList<>();
        for (int i = 1; i < votes.length; i++) {
            if (votes[i] > 0) {
                found.add(i);
            }
        }
        found.sort((a, b) -> votes[b] - votes[a]);
        return found.size() > CANDIDATES ? found.subList(0, CANDIDATES) : found;
    }

    private static List<Integer> candidates(List<Integer> own, List<Integer> other, int fallback) {
        TreeSet<Integer> all = new TreeSet<>(own);
        all.addAll(other);
        if (all.isEmpty()) {
            all.add(fallback);
        }
        return List.copyOf(all);
    }

    /** The highest level that is mostly floor or wall blocks; whatever is below it belongs to another room. */
    private int firstFloor(int w, int e, int n, int s) {
        int cells = (w + e - 1) * (n + s - 1);
        for (int y = 1; y < REACH_DOWN; y++) {
            int solid = 0;
            for (int x = 1 - w; x < e; x++) {
                for (int z = 1 - n; z < s; z++) {
                    if (fits(MEASURED_FLOOR, x, y, z)) {
                        solid++;
                    }
                }
            }
            if (solid * 2 > cells) {
                return y;
            }
        }
        return REACH_DOWN;
    }

    /** The share of the room's blocks that are in place. */
    private double score(int w, int e, int n, int s, int d) {
        int right = 0;
        int total = 0;
        for (int x = -w; x <= e; x++) {
            for (int z = -n; z <= s; z++) {
                boolean edge = x == -w || x == e || z == -n || z == s;
                if (x != 0 || z != 0) {
                    right += fits(edge ? CEILING_EDGE : CEILING, x, 0, z) ? 1 : 0;
                    total++;
                }
                right += fits(edge ? FLOOR_EDGE : x == 0 && z == 0 ? FLOOR_CENTRE : FLOOR, x, d, z) ? 1 : 0;
                total++;
                for (int y = 1; edge && y < d; y++) {
                    right += fits(WALL, x, y, z) ? 1 : 0;
                    total++;
                }
            }
        }
        boolean allowed = isAllowed(w) && isAllowed(e) && isAllowed(n) && isAllowed(s) && Math.abs(w - e) <= 1
                && Math.abs(n - s) <= 1 && d >= MIN_DEPTH && d <= MAX_DEPTH;
        return (double) right / total * (allowed ? 1 : NOT_ALLOWED);
    }

    private static boolean isAllowed(int distance) {
        return distance >= MIN_DISTANCE && distance <= MAX_DISTANCE;
    }

    /** @param y counted down from the ceiling */
    private boolean fits(int place, int x, int y, int z) {
        int index = ((x + REACH) * SIZE + z + REACH) * (REACH_DOWN + 1) + y;
        byte answer = known[place][index];
        if (answer == 0) {
            BlockPos pos = center.offset(x, -y, z);
            boolean fits;
            if (!level.isLoaded(pos)) {
                fits = false;
            } else if (place == MEASURED_WALL) {
                fits = room.isBlockEdge(level, pos.above().mutable(), Direction.DOWN);
            } else if (place == MEASURED_FLOOR) {
                fits = room.isBlockFloor(level, pos.above().mutable(), Direction.DOWN);
            } else {
                fits = StructureCheck.fits(probe, rules[place], pos);
            }
            answer = known[place][index] = (byte) (fits ? 1 : 2);
        }
        return answer == 1;
    }

    // ---- the result ----------------------------------------------------------------------------------

    private int width() {
        return west + east + 1;
    }

    private int length() {
        return north + south + 1;
    }

    /** GregTech's pattern for the size found: rows run west to east, then north to south, then up. */
    @Override
    public StructureCheck.Layout layout() {
        TraceabilityPredicate[][][] cells = new TraceabilityPredicate[3][length()][width()];
        for (int z = 0; z < length(); z++) {
            for (int x = 0; x < width(); x++) {
                boolean edge = x == 0 || z == 0 || x == width() - 1 || z == length() - 1;
                boolean middle = x == west && z == north;
                cells[0][z][x] = rules[edge ? FLOOR_EDGE : middle ? FLOOR_CENTRE : FLOOR];
                cells[1][z][x] = edge ? rules[WALL] : inside;
                cells[2][z][x] = edge ? rules[CEILING_EDGE] : middle ? controller : rules[CEILING];
            }
        }
        int[][] repeats = {{1, 1}, {depth - 1, depth - 1}, {1, 1}};
        return new StructureCheck.Layout(cells, repeats, new int[] {west, north, 2}, new BlockPos(1, 0, 0),
                new BlockPos(0, 0, 1), new BlockPos(0, 1, 0));
    }

    @Override
    public List<Component> notes() {
        List<Component> notes = new ArrayList<>();
        size(notes, width(), 2 * MIN_DISTANCE + 1, 2 * MAX_DISTANCE + 1, "width");
        size(notes, length(), 2 * MIN_DISTANCE + 1, 2 * MAX_DISTANCE + 1, "length");
        size(notes, depth + 1, MIN_DEPTH + 1, MAX_DEPTH + 1, "height");
        offCentre(notes, west, Direction.WEST, east, Direction.EAST);
        offCentre(notes, north, Direction.NORTH, south, Direction.SOUTH);
        return notes;
    }

    private static void size(List<Component> notes, int size, int min, int max, String which) {
        if (size < min || size > max) {
            notes.add(Component.translatable("frequencylens.multiblock.cleanroom." + which + (size < min ? ".small" : ".large"),
                    size, size < min ? min : max));
        }
    }

    private static void offCentre(List<Component> notes, int a, Direction sideA, int b, Direction sideB) {
        if (Math.abs(a - b) > 1) {
            notes.add(Component.translatable("frequencylens.multiblock.cleanroom.off_centre",
                    a, Component.translatable("frequencylens.side." + sideA.getName()),
                    b, Component.translatable("frequencylens.side." + sideB.getName())));
        }
    }

    /** A block inside the room, right below the controller, that makes GregTech measure the wrong height. */
    @Override
    @Nullable
    public BlockPos falseFloor() {
        if (gregTechDepth == depth) {
            return null;
        }
        for (int y = 1; y < depth; y++) {
            if (fits(MEASURED_FLOOR, 0, y, 0)) {
                return center.below(y);
            }
        }
        return null;
    }

    @Override
    public String toString() {
        return "cleanroom " + Arrays.asList(west, east, north, south, depth);
    }
}
