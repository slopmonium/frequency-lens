package net.blumonium.frequencylens.compat.gtceu.multiblock;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.MultiblockState;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.error.PatternError;
import com.gregtechceu.gtceu.api.pattern.error.PatternStringError;
import com.gregtechceu.gtceu.api.pattern.error.SinglePredicateError;
import com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.CleanroomMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.primitive.CharcoalPileIgniterMachine;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.blumonium.frequencylens.multiblock.StructureReport;
import net.blumonium.frequencylens.multiblock.StructureReport.Expected;
import net.blumonium.frequencylens.multiblock.StructureReport.Fix;
import net.blumonium.frequencylens.multiblock.StructureReport.Kind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Finds every block that keeps a multiblock from forming.
 *
 * <p>GregTech's own check stops at the first mismatch, and a pattern leaves some things open: repeatable
 * layers, mirroring, and (for a few machines) the facing. So this first lines the pattern up with the world
 * in the way that fits best, then goes over it once more with GregTech's own predicates,
 * which also apply the rules across blocks, such as matching coils and hatch limits. It works on match states
 * of its own, so the machine's state is never touched.
 */
final class StructureCheck {
    private static final Direction[] HORIZONTAL = {Direction.SOUTH, Direction.NORTH, Direction.EAST, Direction.WEST};
    /** Suggest turning the controller only when that beats the way it faces now by a wide margin. */
    private static final int MIN_WRONG_TO_SUGGEST_TURN = 4;

    // GregTech keeps the pattern itself protected.
    private final Field blockMatches;
    private final Field centerOffset;
    private final Method relativeOffset;

    StructureCheck() throws ReflectiveOperationException {
        blockMatches = BlockPattern.class.getDeclaredField("blockMatches");
        blockMatches.setAccessible(true);
        centerOffset = BlockPattern.class.getDeclaredField("centerOffset");
        centerOffset.setAccessible(true);
        relativeOffset = BlockPattern.class.getDeclaredMethod("setActualRelativeOffset", int.class, int.class,
                int.class, Direction.class, Direction.class, boolean.class);
        relativeOffset.setAccessible(true);
    }

    @Nullable
    StructureReport check(IMultiController controller, ServerLevel level, Component name, BlockPos viewer) {
        BlockPos center = controller.self().getPos();
        BlockPattern pattern;
        // Some machines (cleanrooms) measure the world to build their pattern; GregTech does so under this lock.
        controller.getPatternLock().lock();
        try {
            pattern = controller.getPattern();
        } finally {
            controller.getPatternLock().unlock();
        }
        if (pattern == null) {
            return new StructureReport(center, name, 0, List.of(), List.of(), List.of(), List.of(), null,
                    List.of(Component.translatable("frequencylens.multiblock.note.no_pattern")));
        }

        SizePlan plan = plan(controller, level, pattern);
        if (plan != null) {
            Fit measured = new Fit(plan.layout(), level, center, controller.self().getFrontFacing());
            return new Walk(controller, pattern, level, name, center, measured, plan).report(viewer, null);
        }

        Direction front = controller.self().getFrontFacing();
        Direction up = controller.self().getUpwardsFacing();
        boolean flip = controller.self().allowFlip();
        Fit fit = null;
        Component turn = null;
        for (Direction facing : controller.hasFrontFacing() ? new Direction[] {front} : HORIZONTAL) {
            fit = better(fit, fit(pattern, level, center, facing, up, flip));
        }
        if (controller.hasFrontFacing() && front.getAxis().isHorizontal()
                && fit.wrong >= MIN_WRONG_TO_SUGGEST_TURN) {
            Fit turned = null;
            for (Direction facing : HORIZONTAL) {
                if (facing != front && controller.self().isFacingValid(facing)) {
                    turned = better(turned, fit(pattern, level, center, facing, up, flip));
                }
            }
            if (turned != null && turned.wrong * 4 <= fit.wrong) {
                fit = turned;
                turn = Component.translatable("frequencylens.multiblock.reason.turn",
                        Component.translatable("frequencylens.side." + turned.facing.getName()));
            }
        }
        if (turn == null && controller.self().allowExtendedFacing() && fit.wrong >= MIN_WRONG_TO_SUGGEST_TURN) {
            Fit rotated = null;
            for (Direction other : HORIZONTAL) {
                if (other != up) {
                    rotated = better(rotated, fit(pattern, level, center, front, other, flip));
                }
            }
            if (rotated.wrong * 4 <= fit.wrong) {
                fit = rotated;
                turn = Component.translatable("frequencylens.multiblock.reason.rotate");
            }
        }
        return new Walk(controller, pattern, level, name, center, fit, null).report(viewer, turn);
    }

    /** Null when the pattern itself says what size to build. */
    @Nullable
    private SizePlan plan(IMultiController controller, ServerLevel level, BlockPattern pattern) {
        try {
            TraceabilityPredicate[][][] cells = (TraceabilityPredicate[][][]) blockMatches.get(pattern);
            int[] offset = (int[]) centerOffset.get(pattern);
            return controller instanceof CleanroomMachine room
                    ? CleanroomPlan.of(room, level, cells, offset, pattern.aisleRepetitions)
                    : controller instanceof CharcoalPileIgniterMachine pile ? CharcoalPlan.of(pile, level, cells, offset) : null;
        } catch (ReflectiveOperationException e) {
            throw unreadable(e);
        }
    }

    private static Fit better(@Nullable Fit a, Fit b) {
        return a == null || b.cost < a.cost ? b : a;
    }

    private Fit fit(BlockPattern pattern, ServerLevel level, BlockPos center, Direction facing, Direction up,
                    boolean allowFlip) {
        Fit fit = new Fit(layout(pattern, facing, up, false), level, center, facing);
        return allowFlip && fit.wrong > 0 ? better(fit, new Fit(layout(pattern, facing, up, true), level, center, facing)) : fit;
    }

    /**
     * A pattern and which way round it goes.
     *
     * @param cells   by layer, row and column
     * @param repeats the least and most times each layer repeats
     * @param offset  the controller's column, row and layer
     * @param stepX   the way columns run in the world; likewise rows ({@code stepY}) and layers ({@code stepZ})
     */
    record Layout(TraceabilityPredicate[][][] cells, int[][] repeats, int[] offset, BlockPos stepX, BlockPos stepY,
                  BlockPos stepZ) {
    }

    private Layout layout(BlockPattern pattern, Direction facing, Direction up, boolean flipped) {
        try {
            // The offset only swaps and negates axes, so three unit steps describe all of it.
            return new Layout((TraceabilityPredicate[][][]) blockMatches.get(pattern), pattern.aisleRepetitions,
                    (int[]) centerOffset.get(pattern),
                    (BlockPos) relativeOffset.invoke(pattern, 1, 0, 0, facing, up, flipped),
                    (BlockPos) relativeOffset.invoke(pattern, 0, 1, 0, facing, up, flipped),
                    (BlockPos) relativeOffset.invoke(pattern, 0, 0, 1, facing, up, flipped));
        } catch (ReflectiveOperationException e) {
            throw unreadable(e);
        }
    }

    private static IllegalStateException unreadable(ReflectiveOperationException e) {
        return new IllegalStateException("Could not read a GregTech multiblock pattern", e);
    }

    /** Whether a place takes anything at all. {@code isAny()} is also true where only some machines are banned. */
    private static boolean takesAnything(TraceabilityPredicate cell) {
        return cell.isAny() && cell.common.size() == 1 && cell.common.get(0) == SimplePredicate.ANY;
    }

    /** Whether the block could go here, leaving aside limits and rules that depend on other blocks. */
    static boolean fits(MultiblockState probe, TraceabilityPredicate cell, BlockPos pos) {
        if (!probe.update(pos, cell)) {
            return true; // unloaded: unknown, reported separately
        }
        for (SimplePredicate predicate : cell.common) {
            probe.getMatchContext().reset();
            if (predicate.test(probe)) {
                return true;
            }
        }
        for (SimplePredicate predicate : cell.limited) {
            probe.getMatchContext().reset();
            if (predicate.predicate.test(probe)) {
                return true;
            }
        }
        return false;
    }

    /** One layer of the pattern, placed {@code z} blocks behind (or in front of) the controller's layer. */
    private record Layer(int aisle, int z) {
    }

    /** The pattern lined up with the world one way round, with the layer repeats that fit best. */
    private static final class Fit {
        final TraceabilityPredicate[][][] cells;
        final Direction facing;
        final List<Layer> layers = new ArrayList<>();
        /** How many blocks are wrong. */
        final int wrong;
        /** What the layer repeats were chosen by: wrong blocks, plus finished layers the pattern stops short of. */
        final int cost;
        private final int[][] repeats;
        private final int[] offset;
        private final BlockPos center;
        private final BlockPos stepX;
        private final BlockPos stepY;
        private final BlockPos stepZ;
        private final MultiblockState probe;
        private final Map<Long, Integer> layerCosts = new HashMap<>();
        /** Per side and position: {lowest cost from here on, repeats of this aisle that give it}. */
        private final Map<Long, int[]> best = new HashMap<>();
        private boolean countLeftovers;

        Fit(Layout layout, ServerLevel level, BlockPos center, Direction facing) {
            this.facing = facing;
            this.center = center;
            this.cells = layout.cells;
            this.repeats = layout.repeats;
            this.offset = layout.offset;
            this.stepX = layout.stepX;
            this.stepY = layout.stepY;
            this.stepZ = layout.stepZ;
            this.probe = new MultiblockState(level, center);
            this.probe.clean();
            // A finished structure needs no guessing, whatever stands next to it.
            int total = solveAll();
            if (total > 0) {
                countLeftovers = true;
                best.clear();
                total = solveAll();
            }
            this.cost = total;
            place(offset[2], 0, 1);
            place(offset[2] - 1, -1, -1);
            this.wrong = layers.stream().mapToInt(layer -> layerCost(layer.aisle, layer.z)).sum();
            layers.sort(Comparator.comparingInt(Layer::z));
        }

        BlockPos pos(int x, int y, int z) {
            int dx = x - offset[0];
            int dy = y - offset[1];
            return center.offset(stepX.getX() * dx + stepY.getX() * dy + stepZ.getX() * z,
                    stepX.getY() * dx + stepY.getY() * dy + stepZ.getY() * z,
                    stepX.getZ() * dx + stepY.getZ() * dy + stepZ.getZ() * z);
        }

        private long key(int aisle, int z, int direction) {
            return ((long) aisle << 33) | ((long) (z + (1 << 30)) << 1) | (direction > 0 ? 1 : 0);
        }

        /** The controller's aisle sits at z = 0; the ones before it count down from there, the rest up. */
        private int solveAll() {
            return solve(offset[2], 0, 1) + solve(offset[2] - 1, -1, -1);
        }

        /** Lowest cost when aisle {@code aisle} starts at {@code z} and the rest follow in {@code direction}. */
        private int solve(int aisle, int z, int direction) {
            if (aisle < 0 || aisle >= cells.length) {
                return countLeftovers ? leftover(z, direction) : 0;
            }
            int[] known = best.get(key(aisle, z, direction));
            if (known != null) {
                return known[0];
            }
            int min = Math.max(0, repeats[aisle][0]);
            int max = Math.max(min, repeats[aisle][1]);
            int bestCost = Integer.MAX_VALUE;
            int bestCount = min;
            int cost = 0;
            for (int count = 0; count <= max; count++) {
                if (count > 0) {
                    int layer = layerCost(aisle, z + direction * (count - 1));
                    cost += layer;
                    // An extra layer of which nothing is built isn't there: longer runs can only be worse.
                    if (count > min && (cost > bestCost || layer >= solidCells(aisle))) {
                        break;
                    }
                }
                if (count >= min) {
                    int total = cost + solve(aisle + direction, z + direction * count, direction);
                    if (total <= bestCost) { // on a tie, the longer run, as GregTech picks
                        bestCost = total;
                        bestCount = count;
                    }
                }
            }
            best.put(key(aisle, z, direction), new int[] {bestCost, bestCount});
            return bestCost;
        }

        /**
         * Stopping a tower at its first gap leaves few wrong blocks but ignores the layers above it, so a layer
         * just past the end that is mostly built counts against ending there.
         */
        private int leftover(int z, int direction) {
            int most = 0;
            for (int aisle = 0; aisle < cells.length; aisle++) {
                boolean onThisSide = direction > 0 ? aisle >= offset[2] : aisle < offset[2];
                if (onThisSide && repeats[aisle][1] > Math.max(1, repeats[aisle][0])) {
                    int solid = solidCells(aisle);
                    int built = solid - layerCost(aisle, z);
                    most = Math.max(most, built * 2 > solid ? built : 0);
                }
            }
            return most;
        }

        private void place(int aisle, int z, int direction) {
            while (aisle >= 0 && aisle < cells.length) {
                int count = best.get(key(aisle, z, direction))[1];
                for (int i = 0; i < count; i++) {
                    layers.add(new Layer(aisle, z));
                    z += direction;
                }
                aisle += direction;
            }
        }

        /** Cells of a layer that need a block. */
        private int solidCells(int aisle) {
            int count = 0;
            for (TraceabilityPredicate[] row : cells[aisle]) {
                for (TraceabilityPredicate cell : row) {
                    if (!cell.isAny() && !cell.isAir() && !cell.hasAir()) {
                        count++;
                    }
                }
            }
            return Math.max(1, count);
        }

        private int layerCost(int aisle, int z) {
            return layerCosts.computeIfAbsent(key(aisle, z, 1), k -> {
                int cost = 0;
                for (int y = 0; y < cells[aisle].length; y++) {
                    for (int x = 0; x < cells[aisle][y].length; x++) {
                        TraceabilityPredicate cell = cells[aisle][y][x];
                        if (!takesAnything(cell) && !fits(cell, pos(x, y, z))) {
                            cost++;
                        }
                    }
                }
                return cost;
            });
        }

        boolean fits(TraceabilityPredicate cell, BlockPos pos) {
            return StructureCheck.fits(probe, cell, pos);
        }
    }

    /** A block found to be wrong in one pass. */
    private record Mismatch(BlockPos pos, @Nullable TraceabilityPredicate cell, Kind kind, @Nullable Component reason,
                            @Nullable BlockState clash) {
    }

    /** Goes over a lined-up pattern with GregTech's own predicates, in GregTech's order. */
    private static final class Walk {
        private final IMultiController controller;
        private final BlockPattern pattern;
        @Nullable
        private final SizePlan plan;
        private final ServerLevel level;
        private final Component name;
        private final BlockPos center;
        private final Fit fit;

        private List<Mismatch> mismatches = new ArrayList<>();
        private Object2IntOpenHashMap<SimplePredicate> counts = new Object2IntOpenHashMap<>();
        private Object2IntOpenHashMap<SimplePredicate> shortLayers = new Object2IntOpenHashMap<>();
        private int unloaded;

        private final Map<SimplePredicate, List<Block>> candidates = new IdentityHashMap<>();
        /** What already fills each kind of cell, to suggest the coil or glass the player is using. */
        private final Map<TraceabilityPredicate, Object2IntOpenHashMap<Block>> used = new IdentityHashMap<>();

        Walk(IMultiController controller, BlockPattern pattern, ServerLevel level, Component name, BlockPos center,
             Fit fit, @Nullable SizePlan plan) {
            this.controller = controller;
            this.pattern = pattern;
            this.plan = plan;
            this.level = level;
            this.name = name;
            this.center = center;
            this.fit = fit;
        }

        StructureReport report(BlockPos viewer, @Nullable Component turn) {
            pass(null, null);
            settleClashes();
            BlockPos falseFloor = plan == null ? null : plan.falseFloor();
            if (falseFloor != null && mismatches.stream().noneMatch(m -> m.pos.equals(falseFloor))) {
                mismatches.add(new Mismatch(falseFloor, null, Kind.RULE,
                        Component.translatable("frequencylens.multiblock.cleanroom.false_floor"), null));
            }

            List<Expected> expected = new ArrayList<>();
            Map<TraceabilityPredicate, Integer> expectedIndex = new IdentityHashMap<>();
            List<Component> reasons = new ArrayList<>();
            List<Fix> fixes = new ArrayList<>();
            mismatches.sort(Comparator.comparingDouble(m -> m.pos.distSqr(viewer)));
            int total = mismatches.size();
            if (turn != null) {
                total++;
                reasons.add(turn);
                fixes.add(new Fix(center, Kind.RULE, -1, 0));
            }
            for (Mismatch mismatch : mismatches) {
                if (fixes.size() >= StructureReport.MAX_FIXES) {
                    break;
                }
                int expect = -1;
                if (mismatch.kind != Kind.NOT_EMPTY && mismatch.reason == null) {
                    expect = expectedIndex.computeIfAbsent(mismatch.cell, cell -> {
                        expected.add(expected(cell));
                        return expected.size() - 1;
                    });
                }
                int reason = -1;
                if (mismatch.reason != null) {
                    reason = reasons.indexOf(mismatch.reason);
                    if (reason < 0) {
                        reason = reasons.size();
                        reasons.add(mismatch.reason);
                    }
                }
                fixes.add(new Fix(mismatch.pos, mismatch.kind, expect, reason));
            }

            List<Component> notes = plan == null ? new ArrayList<>() : new ArrayList<>(plan.notes());
            List<SimplePredicate> lacking = new ArrayList<>();
            for (Object2IntMap.Entry<SimplePredicate> entry : counts.object2IntEntrySet()) {
                SimplePredicate predicate = entry.getKey();
                if (entry.getIntValue() < predicate.minCount) {
                    lacking.add(predicate);
                }
            }
            lacking.sort(Comparator.comparing((SimplePredicate p) -> !isPart(p)).thenComparing(p -> label(p).getString()));
            for (SimplePredicate predicate : lacking) {
                notes.add(Component.translatable("frequencylens.multiblock.note.too_few", predicate.minCount,
                        label(predicate), counts.getInt(predicate)));
            }
            for (SimplePredicate predicate : shortLayers.keySet()) {
                notes.add(Component.translatable("frequencylens.multiblock.note.too_few_layer",
                        predicate.minLayerCount, label(predicate)));
            }
            if (unloaded > 0) {
                notes.add(Component.translatable("frequencylens.multiblock.note.unloaded", unloaded));
            }

            List<BlockPos> options = new ArrayList<>();
            Component optionLabel = null;
            if (total == 0 && !lacking.isEmpty()) {
                SimplePredicate first = lacking.get(0);
                options = optionsFor(first, lacking, viewer);
                optionLabel = options.isEmpty() ? null : label(first);
            }
            if (total == 0 && notes.isEmpty()) {
                BlockPos rejected = unexplained(notes);
                if (rejected != null) {
                    total++;
                    reasons.add(Component.translatable("frequencylens.multiblock.reason.rejected"));
                    fixes.add(new Fix(rejected, Kind.RULE, -1, reasons.size() - 1));
                }
            }
            return new StructureReport(center, name, total, expected, reasons, fixes, options, optionLabel, notes);
        }

        /**
         * Every block fits, yet GregTech hasn't formed it: it is about to, or a rule of its own says no. Adds a
         * note, or returns the block that GregTech stops at.
         */
        @Nullable
        private BlockPos unexplained(List<Component> notes) {
            MultiblockState state = new MultiblockState(level, center);
            if (pattern.checkPatternAt(state, false)) {
                List<Component> broken = FormingRules.broken(controller, state);
                notes.addAll(broken.isEmpty()
                        ? List.of(Component.translatable("frequencylens.multiblock.note.looks_complete")) : broken);
                return null;
            }
            if (state.error instanceof PatternStringError error) {
                notes.add(Component.translatable("frequencylens.multiblock.note.gregtech", error.getErrorInfo()));
                return null;
            }
            return state.getPos();
        }

        /**
         * One pass over the pattern. {@code seedCell} is tested first, which lets the block at {@code seed}
         * decide what the others have to match (the first coil found sets the coil type).
         */
        private void pass(@Nullable BlockPos seed, @Nullable TraceabilityPredicate seedCell) {
            mismatches = new ArrayList<>();
            shortLayers = new Object2IntOpenHashMap<>();
            used.clear();
            unloaded = 0;
            MultiblockState state = new MultiblockState(level, center);
            state.clean();
            if (seed != null && state.update(seed, seedCell)) {
                seedCell.test(state);
                state.getGlobalCount().clear();
                state.getLayerCount().clear();
            }
            for (Layer layer : fit.layers) {
                state.getLayerCount().clear();
                TraceabilityPredicate[][] rows = fit.cells[layer.aisle];
                for (int y = 0; y < rows.length; y++) {
                    for (int x = 0; x < rows[y].length; x++) {
                        if (!takesAnything(rows[y][x])) {
                            test(state, rows[y][x], fit.pos(x, y, layer.z));
                        }
                    }
                }
                for (Object2IntMap.Entry<SimplePredicate> entry : state.getLayerCount().object2IntEntrySet()) {
                    if (entry.getIntValue() < entry.getKey().minLayerCount) {
                        shortLayers.addTo(entry.getKey(), 1);
                    }
                }
            }
            counts = state.getGlobalCount();
        }

        private void test(MultiblockState state, TraceabilityPredicate cell, BlockPos pos) {
            if (!state.update(pos, cell)) {
                unloaded++;
                return;
            }
            PatternError error = null;
            if (cell.test(state)) {
                if (cell.isAny()) {
                    return;
                }
                if (!isTakenPart(state)) {
                    used.computeIfAbsent(cell, c -> new Object2IntOpenHashMap<>())
                            .addTo(state.getBlockState().getBlock(), 1);
                    return;
                }
                mismatches.add(new Mismatch(pos, cell, Kind.RULE,
                        Component.translatable("frequencylens.multiblock.reason.shared"), null));
                return;
            }
            if (cell.isAny()) {
                mismatches.add(new Mismatch(pos, cell, Kind.RULE,
                        Component.translatable("frequencylens.multiblock.reason.banned"), null));
                return;
            }
            error = state.error;
            BlockState found = state.getBlockState();
            if (fit.fits(cell, pos)) {
                boolean clash = error instanceof PatternStringError;
                mismatches.add(new Mismatch(pos, cell, Kind.RULE, describe(error), clash ? found : null));
            } else if (found.isAir()) {
                mismatches.add(new Mismatch(pos, cell, Kind.MISSING, null, null));
            } else {
                mismatches.add(new Mismatch(pos, cell, cell.isAir() ? Kind.NOT_EMPTY : Kind.WRONG, null, null));
            }
        }

        private boolean isTakenPart(MultiblockState state) {
            return state.getTileEntity() instanceof IMachineBlockEntity blockEntity
                    && blockEntity.getMetaMachine() instanceof IMultiPart part
                    && part.isFormed() && !part.canShared() && !part.hasController(center);
        }

        /**
         * Blocks that have to match (coils) are compared with the first one in the pattern. If that one is the
         * odd one out, every other would be blamed, so let each clashing kind lead once and keep the best.
         */
        private void settleClashes() {
            Set<Block> tried = new HashSet<>();
            Deque<Mismatch> leads = new ArrayDeque<>();
            for (Mismatch mismatch : mismatches) {
                if (mismatch.clash != null && tried.size() < 6 && tried.add(mismatch.clash.getBlock())) {
                    leads.add(mismatch);
                }
            }
            if (leads.isEmpty()) {
                return;
            }
            Mismatch bestLead = null;
            int fewest = mismatches.size();
            for (Mismatch lead : leads) {
                pass(lead.pos, lead.cell);
                if (mismatches.size() < fewest) {
                    fewest = mismatches.size();
                    bestLead = lead;
                }
            }
            pass(bestLead == null ? null : bestLead.pos, bestLead == null ? null : bestLead.cell);
        }

        /** Where a missing part could go: cells that accept it and don't hold a required part already. */
        private List<BlockPos> optionsFor(SimplePredicate wanted, List<SimplePredicate> lacking, BlockPos viewer) {
            List<BlockPos> options = new ArrayList<>();
            MultiblockState state = new MultiblockState(level, center);
            state.clean();
            for (Layer layer : fit.layers) {
                TraceabilityPredicate[][] rows = fit.cells[layer.aisle];
                for (int y = 0; y < rows.length; y++) {
                    for (int x = 0; x < rows[y].length; x++) {
                        TraceabilityPredicate cell = rows[y][x];
                        if (cell.limited.contains(wanted)) {
                            BlockPos pos = fit.pos(x, y, layer.z);
                            if (state.update(pos, cell) && !(state.getTileEntity() instanceof IMachineBlockEntity)) {
                                options.add(pos);
                            }
                        }
                    }
                }
            }
            options.sort(Comparator.comparingDouble(pos -> pos.distSqr(viewer)));
            return options.size() > StructureReport.MAX_FIXES
                    ? new ArrayList<>(options.subList(0, StructureReport.MAX_FIXES)) : options;
        }

        private static Component describe(@Nullable PatternError error) {
            if (error instanceof SinglePredicateError single) {
                boolean layer = single.type >= 2;
                List<Block> blocks = PartNames.candidates(single.predicate);
                int most = layer ? single.predicate.maxLayerCount : single.predicate.maxCount;
                if (!blocks.isEmpty() && blocks.get(0) instanceof DoorBlock) {
                    most /= 2; // GregTech counts the halves
                }
                return Component.translatable(layer ? "frequencylens.multiblock.reason.too_many_layer"
                        : "frequencylens.multiblock.reason.too_many", most, label(blocks));
            }
            if (error instanceof PatternStringError) {
                return error.getErrorInfo();
            }
            return Component.translatable("frequencylens.multiblock.reason.other");
        }

        // ---- naming what belongs somewhere -------------------------------------------------------

        private List<Block> candidates(SimplePredicate predicate) {
            return candidates.computeIfAbsent(predicate, PartNames::candidates);
        }

        /** Whether a predicate is for a hatch, bus or other multiblock part rather than a building block. */
        private boolean isPart(SimplePredicate predicate) {
            return PartNames.isPart(candidates(predicate));
        }

        private Component label(SimplePredicate predicate) {
            return label(candidates(predicate));
        }

        private static Component label(List<Block> candidates) {
            return PartNames.label(candidates);
        }

        private Expected expected(TraceabilityPredicate cell) {
            SimplePredicate block = null;
            SimplePredicate part = null;
            for (List<SimplePredicate> list : List.of(cell.common, cell.limited)) {
                for (SimplePredicate predicate : list) {
                    if (candidates(predicate).isEmpty()) {
                        continue;
                    }
                    if (isPart(predicate)) {
                        part = part == null ? predicate : part;
                    } else {
                        block = block == null ? predicate : block;
                    }
                }
            }
            SimplePredicate shown = block != null ? block : part;
            if (shown == null) {
                return new Expected(ItemStack.EMPTY, Component.translatable("frequencylens.multiblock.something"), false);
            }
            List<Block> blocks = candidates(shown);
            if (block == null) {
                return new Expected(new ItemStack(blocks.get(0)), label(shown), false);
            }
            Block preferred = null;
            Object2IntOpenHashMap<Block> inUse = used.get(cell);
            for (Block candidate : blocks) {
                if (inUse != null && inUse.getInt(candidate) > (preferred == null ? 0 : inUse.getInt(preferred))) {
                    preferred = candidate;
                }
            }
            Block shownBlock = preferred != null ? preferred : blocks.get(0);
            Component label = preferred != null || blocks.size() == 1 ? shownBlock.getName()
                    : Component.translatable("frequencylens.multiblock.or_similar", shownBlock.getName());
            return new Expected(new ItemStack(shownBlock), label, part != null);
        }
    }
}
