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
import com.lowdragmc.lowdraglib2.utils.data.BlockInfo;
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

        Direction front = controller.self().getFrontFacing();
        Direction up = controller.self().getUpwardsFacing();
        boolean flip = controller.self().allowFlip();
        Fit fit = null;
        Direction turnTo = null;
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
                turnTo = turned.facing;
            }
        }
        return new Walk(controller, level, name, center, fit).report(viewer, turnTo);
    }

    private static Fit better(@Nullable Fit a, Fit b) {
        return a == null || b.cost < a.cost ? b : a;
    }

    private Fit fit(BlockPattern pattern, ServerLevel level, BlockPos center, Direction facing, Direction up,
                    boolean allowFlip) {
        Fit fit = new Fit(pattern, level, center, facing, up, false);
        return allowFlip && fit.wrong > 0 ? better(fit, new Fit(pattern, level, center, facing, up, true)) : fit;
    }

    /** One layer of the pattern, placed {@code z} blocks behind (or in front of) the controller's layer. */
    private record Layer(int aisle, int z) {
    }

    /** The pattern lined up with the world one way round, with the layer repeats that fit best. */
    private final class Fit {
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

        Fit(BlockPattern pattern, ServerLevel level, BlockPos center, Direction facing, Direction up, boolean flipped) {
            this.facing = facing;
            this.center = center;
            this.repeats = pattern.aisleRepetitions;
            this.probe = new MultiblockState(level, center);
            this.probe.clean();
            try {
                this.cells = (TraceabilityPredicate[][][]) blockMatches.get(pattern);
                this.offset = (int[]) centerOffset.get(pattern);
                // The offset only swaps and negates axes, so three unit steps describe all of it.
                this.stepX = (BlockPos) relativeOffset.invoke(pattern, 1, 0, 0, facing, up, flipped);
                this.stepY = (BlockPos) relativeOffset.invoke(pattern, 0, 1, 0, facing, up, flipped);
                this.stepZ = (BlockPos) relativeOffset.invoke(pattern, 0, 0, 1, facing, up, flipped);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Could not read a GregTech multiblock pattern", e);
            }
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
                        if (!cell.isAny() && !fits(cell, pos(x, y, z))) {
                            cost++;
                        }
                    }
                }
                return cost;
            });
        }

        /** Whether the block could go here, leaving aside limits and rules that depend on other blocks. */
        boolean fits(TraceabilityPredicate cell, BlockPos pos) {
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
    }

    /** A block found to be wrong in one pass. */
    private record Mismatch(BlockPos pos, TraceabilityPredicate cell, Kind kind, @Nullable Component reason,
                            @Nullable BlockState clash) {
    }

    /** Goes over a lined-up pattern with GregTech's own predicates, in GregTech's order. */
    private static final class Walk {
        private final IMultiController controller;
        private final ServerLevel level;
        private final Component name;
        private final BlockPos center;
        private final Fit fit;

        private List<Mismatch> mismatches = new ArrayList<>();
        private Object2IntOpenHashMap<SimplePredicate> counts = new Object2IntOpenHashMap<>();
        private Object2IntOpenHashMap<SimplePredicate> shortLayers = new Object2IntOpenHashMap<>();
        private int unloaded;

        private final Map<SimplePredicate, BlockInfo[]> candidates = new IdentityHashMap<>();
        /** What already fills each kind of cell, to suggest the coil or glass the player is using. */
        private final Map<TraceabilityPredicate, Object2IntOpenHashMap<Block>> used = new IdentityHashMap<>();

        Walk(IMultiController controller, ServerLevel level, Component name, BlockPos center, Fit fit) {
            this.controller = controller;
            this.level = level;
            this.name = name;
            this.center = center;
            this.fit = fit;
        }

        StructureReport report(BlockPos viewer, @Nullable Direction turnTo) {
            pass(null, null);
            settleClashes();

            List<Expected> expected = new ArrayList<>();
            Map<TraceabilityPredicate, Integer> expectedIndex = new IdentityHashMap<>();
            List<Component> reasons = new ArrayList<>();
            List<Fix> fixes = new ArrayList<>();
            mismatches.sort(Comparator.comparingDouble(m -> m.pos.distSqr(viewer)));
            int total = mismatches.size();
            if (turnTo != null) {
                total++;
                reasons.add(Component.translatable("frequencylens.multiblock.reason.turn",
                        Component.translatable("frequencylens.side." + turnTo.getName())));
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

            List<Component> notes = new ArrayList<>();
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
                notes.add(unexplained());
            }
            return new StructureReport(center, name, total, expected, reasons, fixes, options, optionLabel, notes);
        }

        /** Every block fits, yet GregTech hasn't formed it: it is about to, or a rule of its own says no. */
        private Component unexplained() {
            PatternError error = controller.getMultiblockState().error;
            if (error instanceof PatternStringError && error != MultiblockState.UNINIT_ERROR) {
                return Component.translatable("frequencylens.multiblock.note.gregtech", error.getErrorInfo());
            }
            return Component.translatable("frequencylens.multiblock.note.looks_complete");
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
                        if (!rows[y][x].isAny()) {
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
                if (!isTakenPart(state)) {
                    used.computeIfAbsent(cell, c -> new Object2IntOpenHashMap<>())
                            .addTo(state.getBlockState().getBlock(), 1);
                    return;
                }
                mismatches.add(new Mismatch(pos, cell, Kind.RULE,
                        Component.translatable("frequencylens.multiblock.reason.shared"), null));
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
                return Component.translatable(layer ? "frequencylens.multiblock.reason.too_many_layer"
                                : "frequencylens.multiblock.reason.too_many",
                        layer ? single.predicate.maxLayerCount : single.predicate.maxCount, label(single.predicate, infos(single.predicate)));
            }
            if (error instanceof PatternStringError) {
                return error.getErrorInfo();
            }
            return Component.translatable("frequencylens.multiblock.reason.other");
        }

        // ---- naming what belongs somewhere -------------------------------------------------------

        private BlockInfo[] candidates(SimplePredicate predicate) {
            return candidates.computeIfAbsent(predicate, Walk::infos);
        }

        private static BlockInfo[] infos(SimplePredicate predicate) {
            BlockInfo[] infos = predicate.candidates == null ? null : predicate.candidates.get();
            if (infos == null) {
                return new BlockInfo[0];
            }
            List<BlockInfo> solid = new ArrayList<>();
            for (BlockInfo info : infos) {
                if (info != null && info.getBlockState() != null && !info.getBlockState().isAir()) {
                    solid.add(info);
                }
            }
            return solid.toArray(new BlockInfo[0]);
        }

        /** Whether a predicate is for a hatch, bus or other multiblock part rather than a building block. */
        private boolean isPart(SimplePredicate predicate) {
            BlockInfo[] infos = candidates(predicate);
            return infos.length > 0 && infos[0].getBlockState().getBlock()
                    instanceof com.gregtechceu.gtceu.api.block.IMachineBlock;
        }

        private Component label(SimplePredicate predicate) {
            return label(predicate, candidates(predicate));
        }

        /** Hatches come in a tier each, so they go by their kind; anything else by its first candidate. */
        private static Component label(SimplePredicate predicate, BlockInfo[] infos) {
            Component first = infos.length == 0 ? Component.translatable("frequencylens.multiblock.something")
                    : infos[0].getBlockState().getBlock().getName();
            return predicate.partAbility == null ? first
                    : Component.translatableWithFallback("frequencylens.part." + predicate.partAbility.getName(),
                    first.getString());
        }

        private Expected expected(TraceabilityPredicate cell) {
            SimplePredicate block = null;
            SimplePredicate part = null;
            for (List<SimplePredicate> list : List.of(cell.common, cell.limited)) {
                for (SimplePredicate predicate : list) {
                    if (candidates(predicate).length == 0) {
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
            BlockInfo[] infos = candidates(shown);
            if (block == null) {
                return new Expected(new ItemStack(infos[0].getBlockState().getBlock()), label(shown), false);
            }
            Block preferred = null;
            Object2IntOpenHashMap<Block> inUse = used.get(cell);
            for (BlockInfo info : infos) {
                Block candidate = info.getBlockState().getBlock();
                if (inUse != null && inUse.getInt(candidate) > (preferred == null ? 0 : inUse.getInt(preferred))) {
                    preferred = candidate;
                }
            }
            Block shownBlock = preferred != null ? preferred : infos[0].getBlockState().getBlock();
            Component label = preferred != null || infos.length == 1 ? shownBlock.getName()
                    : Component.translatable("frequencylens.multiblock.or_similar", shownBlock.getName());
            return new Expected(new ItemStack(shownBlock), label, part != null);
        }
    }
}
