package net.blumonium.frequencylens.shots;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.mojang.logging.LogUtils;
import net.blumonium.frequencylens.line.LineReport;
import net.blumonium.frequencylens.line.LineWatch;
import net.blumonium.frequencylens.multiblock.MachineReport;
import net.minecraft.core.BlockPos;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.DoubleStream;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/** Runs a line with time going faster, watches it, and measures what the watching costs. */
final class LineTrial {
    private static final Logger LOG = LogUtils.getLogger();
    /** Ticks run in one go, so the game still draws in between. */
    private static final int AT_ONCE = 200;
    /** In percent. */
    private static final double TOLERANCE = 2;
    private static final Pattern MANY = Pattern.compile("^(\\d+) × ");

    private final ShotDirector director;
    private final String name;
    private LineRig rig;
    private Collection<BlockPos> machines = List.of();
    private boolean running;
    private LineWatch watch;
    private long spent;
    /** How long each tick took, to see whether the long ones are those that look the line over again. */
    private final List<Long> each = new ArrayList<>();
    private int watched;
    /** How many ticks each machine worked, found out without the lens. */
    private final Map<BlockPos, Integer> worked = new HashMap<>();
    private LineReport report;

    LineTrial(ShotDirector director, String name) {
        this.director = director;
        this.name = name;
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ServerTickEvent event) -> {
            if (!running) {
                return;
            }
            if (event.phase == TickEvent.Phase.START) {
                rig.tick();
            } else if (watch != null) {
                watchOnce();
            }
        });
    }

    private void watchOnce() {
        long start = System.nanoTime();
        watch.tick(rig.player());
        long took = System.nanoTime() - start;
        spent += took;
        each.add(took / 1000);
        for (BlockPos pos : machines) {
            if (((IRecipeLogicMachine) MetaMachine.getMachine(rig.level, pos)).getRecipeLogic().isWorking()) {
                worked.merge(pos, 1, Integer::sum);
            }
        }
    }

    /** On the server, once everything is built. */
    void start(LineRig rig, Collection<BlockPos> machines) {
        this.rig = rig;
        this.machines = machines;
        rig.finish();
        running = true;
    }

    /** On the server. */
    void remove() {
        running = false;
        rig.remove();
    }

    /** Lets time pass faster. */
    void warp(String what, int ticks) {
        int[] left = {0};
        director.step(name + ": " + what, 0, () -> left[0] = ticks);
        director.waitUntil(name + ": " + what, 50, () -> {
            MultiblockShots.server(level -> {
                for (int i = 0; i < AT_ONCE && left[0] > 0; i++, left[0]--) {
                    level.getServer().tickServer(() -> false);
                }
            });
            return left[0] <= 0;
        });
    }

    /** Watches from a place for some time. */
    void watch(String how, Supplier<BlockPos> from, int ticks) {
        director.step(name + ": watch", 100, () -> MultiblockShots.server(level -> {
            worked.clear();
            spent = 0;
            each.clear();
            watch = LineWatch.start(rig.player(), from.get());
        }));
        warp("watch " + how, ticks);
        director.step(name + ": report " + how, 100, () -> MultiblockShots.server(level -> {
            watched = watch.ticks();
            long start = System.nanoTime();
            report = watch.report().tidy();
            long reporting = System.nanoTime() - start;
            int nodes = watch.line().nodes.size();
            List<String> mismatches = rig.mismatches(watch);
            watch.stop();
            watch = null;
            LineRig.log(name + " " + how, report);
            LOG.info("[shots] line: {} has {} nodes; watching costs {} us a tick, the longest {}, a report {} us", name, nodes,
                    spent / watched / 1000, longest(), reporting / 1000);
            director.verify(name + " " + how + ": the counts add up " + mismatches, mismatches.isEmpty());
        }));
    }

    private String longest() {
        return IntStream.range(0, each.size()).boxed().sorted(Comparator.comparing(each::get).reversed()).limit(6)
                .map(tick -> each.get(tick) + " us in tick " + (tick + 1)).collect(Collectors.joining(", "));
    }

    void verify(String what, BooleanSupplier holds) {
        director.step(name + ": check", 0, () -> director.verify(what, report != null && holds.getAsBoolean()));
    }

    LineReport report() {
        return report;
    }

    /** How long the last watch was. */
    int ticks() {
        return watched;
    }

    /** The share of that time in which a machine worked, as a percentage. */
    double worked(BlockPos machine) {
        return 100.0 * worked.getOrDefault(machine, 0) / watched;
    }

    /**
     * Whether each machine really ran as much as the report says. Alike machines share a row, which has the average.
     *
     * @param named the machines by their name
     */
    void verifyRuns(String how, Map<String, BlockPos> named) {
        List<String> wrong = new ArrayList<>();
        Map<BlockPos, LineReport.Row> rows = new HashMap<>();
        rows().filter(row -> named.containsValue(row.pos())).forEach(row -> rows.put(row.pos(), row));
        named.forEach((machine, pos) -> {
            LineReport.Row row = rows.get(pos);
            LOG.info("[shots]   {} runs {}%, the lens says {}", machine, Math.round(worked(pos)), row == null ? "it is like another" : row.value().getString());
            if (row == null) {
                return;
            }
            Matcher many = MANY.matcher(row.name().getString());
            int count = many.find() ? Integer.parseInt(many.group(1)) : 1;
            double shown = Double.parseDouble(row.value().getString().replaceAll("[^0-9]", ""));
            // Those that aren't shown on their own are in the row of one of the same kind.
            double[] alike = named.values().stream().filter(other -> other.equals(pos) || count > 1 && !rows.containsKey(other)
                    && rig.level.getBlockState(other).is(rig.level.getBlockState(pos).getBlock())).mapToDouble(this::worked).toArray();
            double average = DoubleStream.of(alike).average().orElseThrow();
            // With more than one such row, there is no telling who is in which.
            boolean certain = alike.length == count;
            if (certain ? Math.abs(shown - average) > TOLERANCE : shown < DoubleStream.of(alike).min().orElseThrow() - TOLERANCE
                    || shown > DoubleStream.of(alike).max().orElseThrow() + TOLERANCE) {
                wrong.add(machine);
            }
        });
        int shown = rows.values().stream().mapToInt(row -> {
            Matcher many = MANY.matcher(row.name().getString());
            return many.find() ? Integer.parseInt(many.group(1)) : 1;
        }).sum();
        director.verify(how + ": all " + named.size() + " machines are shown, not " + shown, shown == named.size());
        director.verify(how + ": every machine runs as much as the lens says " + wrong, wrong.isEmpty());
    }

    /** All in one of the findings. */
    boolean says(String... parts) {
        return report.findings().stream().map(finding -> String.join("\n", finding.steps().stream().map(step -> step.text().getString()).toList()))
                .anyMatch(finding -> Stream.of(parts).allMatch(finding::contains));
    }

    /** Whether it is one of the rows that stand out as the cause. */
    boolean marked(BlockPos pos) {
        return rows().anyMatch(row -> row.pos().equals(pos) && row.state() == MachineReport.SlotState.MISSING);
    }

    /** Whether the row of a machine says something. */
    boolean shows(BlockPos pos, String detail) {
        return rows().anyMatch(row -> row.pos().equals(pos) && row.detail().getString().contains(detail));
    }

    Stream<LineReport.Row> rows() {
        return report.sections().stream().flatMap(section -> section.rows().stream());
    }
}
