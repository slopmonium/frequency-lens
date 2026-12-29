package net.blumonium.frequencylens.compat.gtceu.multiblock;

import com.gregtechceu.gtceu.api.pattern.MultiblockState;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.common.machine.multiblock.primitive.CharcoalPileIgniterMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The size a charcoal pile is being built to. GregTech measures from the igniter to the walls and the brick
 * floor and gives up, falling back to an earlier or the smallest size, when it finds no wall on some side.
 * This picks the size that fits the most of what is there. Its edges and corners can be anything.
 */
final class CharcoalPlan implements SizePlan {
    // GregTech's limits, which it keeps private.
    private static final int MAX_DISTANCE = 5;
    private static final int MIN_DEPTH = 2;
    private static final int MAX_DEPTH = 5;
    private static final int SIZE = 2 * MAX_DISTANCE + 1;

    private static final int FLOOR = 0;
    private static final int WALL = 1;
    private static final int LOG = 2;

    private final ServerLevel level;
    private final BlockPos center;
    private final Direction front;
    private final TraceabilityPredicate[] rules;
    private final TraceabilityPredicate edge;
    private final TraceabilityPredicate controller;
    private final MultiblockState probe;
    /** Per place and block: 0 not looked at yet, 1 fits, 2 doesn't. */
    private final byte[][] known = new byte[3][SIZE * SIZE * (MAX_DEPTH + 1)];

    private int west;
    private int east;
    private int north;
    private int south;
    private int depth;

    private CharcoalPlan(CharcoalPileIgniterMachine pile, ServerLevel level, TraceabilityPredicate[][][] cells, int[] offset) {
        this.level = level;
        this.center = pile.getPos();
        this.front = pile.getFrontFacing();
        this.rules = new TraceabilityPredicate[] {cells[0][1][1], cells[1][0][1], cells[1][1][1]};
        this.edge = cells[0][0][0];
        this.controller = cells[2][offset[1]][offset[0]];
        this.probe = new MultiblockState(level, center);
        this.probe.clean();
        measure();
    }

    /** Null when the pattern isn't laid out like GregTech's charcoal pile. */
    @Nullable
    static CharcoalPlan of(CharcoalPileIgniterMachine pile, ServerLevel level, TraceabilityPredicate[][][] cells, int[] offset) {
        boolean asExpected = cells.length == 3 && offset[2] == 2 && cells[0].length >= 3 && cells[0][0].length >= 3
                && offset[0] >= 1 && offset[1] >= 1 && cells[0][0][0].isAny() && !cells[1][0][1].isAny();
        return asExpected ? new CharcoalPlan(pile, level, cells, offset) : null;
    }

    private void measure() {
        double best = -1;
        for (int d = MIN_DEPTH; d <= MAX_DEPTH; d++) {
            for (int w = 1; w <= MAX_DISTANCE; w++) {
                for (int e = Math.max(1, w - 1); e <= Math.min(MAX_DISTANCE, w + 1); e++) {
                    for (int n = 1; n <= MAX_DISTANCE; n++) {
                        for (int s = Math.max(1, n - 1); s <= Math.min(MAX_DISTANCE, n + 1); s++) {
                            double score = score(w, e, n, s, d);
                            if (score > best + 1.0e-9) { // on a tie, the smaller pile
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

    /** The share of the pile's blocks that are in place. */
    private double score(int w, int e, int n, int s, int d) {
        int right = 0;
        int total = 0;
        for (int x = -w; x <= e; x++) {
            for (int z = -n; z <= s; z++) {
                boolean side = x == -w || x == e;
                boolean end = z == -n || z == s;
                if (side && end) {
                    continue;
                }
                boolean inside = !side && !end;
                if (inside) {
                    right += fits(FLOOR, x, d, z) ? 1 : 0;
                    total++;
                    if (x != 0 || z != 0) {
                        right += fits(WALL, x, 0, z) ? 1 : 0;
                        total++;
                    }
                }
                for (int y = 1; y < d; y++) {
                    boolean fits = fits(inside ? LOG : WALL, x, y, z);
                    // Air may take the place of a log, but says nothing about the size.
                    if (!inside || !fits || !level.isEmptyBlock(center.offset(x, -y, z))) {
                        right += fits ? 1 : 0;
                        total++;
                    }
                }
            }
        }
        return (double) right / total;
    }

    /** @param y counted down from the igniter */
    private boolean fits(int place, int x, int y, int z) {
        int index = ((x + MAX_DISTANCE) * SIZE + z + MAX_DISTANCE) * (MAX_DEPTH + 1) + y;
        byte answer = known[place][index];
        if (answer == 0) {
            BlockPos pos = center.offset(x, -y, z);
            answer = known[place][index] = (byte) (level.isLoaded(pos) && StructureCheck.fits(probe, rules[place], pos) ? 1 : 2);
        }
        return answer == 1;
    }

    /** Rows run west to east, then north to south, then up. */
    @Override
    public StructureCheck.Layout layout() {
        int width = west + east + 1;
        int length = north + south + 1;
        TraceabilityPredicate[][][] cells = new TraceabilityPredicate[3][length][width];
        for (int z = 0; z < length; z++) {
            for (int x = 0; x < width; x++) {
                boolean side = x == 0 || x == width - 1;
                boolean end = z == 0 || z == length - 1;
                cells[0][z][x] = side || end ? edge : rules[FLOOR];
                cells[1][z][x] = side && end ? edge : rules[side || end ? WALL : LOG];
                cells[2][z][x] = side || end ? edge : x == west && z == north ? controller : rules[WALL];
            }
        }
        int[][] repeats = {{1, 1}, {depth - 1, depth - 1}, {1, 1}};
        return new StructureCheck.Layout(cells, repeats, new int[] {west, north, 2}, new BlockPos(1, 0, 0),
                new BlockPos(0, 0, 1), new BlockPos(0, 1, 0));
    }

    /**
     * GregTech stops measuring once it has found both sides and the floor, so it misses a wall in front or at
     * the back that is further away than those.
     */
    @Override
    public List<Component> notes() {
        boolean alongX = front.getAxis() == Direction.Axis.X;
        int sides = alongX ? Math.max(north, south) : Math.max(west, east);
        int ends = alongX ? Math.max(west, east) : Math.max(north, south);
        return ends <= Math.max(sides, depth) ? List.of()
                : List.of(Component.translatable("frequencylens.multiblock.charcoal.too_long"));
    }

    @Override
    @Nullable
    public BlockPos falseFloor() {
        return null;
    }
}
