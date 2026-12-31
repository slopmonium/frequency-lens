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
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/** Runs a line with time going faster, watches it, and measures what the watching costs. */
final class LineTrial {
    private static final Logger LOG = LogUtils.getLogger();
    /** Ticks run in one go, so the game still draws in between. */
    private static final int AT_ONCE = 200;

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

    /** All in one of the findings. */
    boolean says(String... parts) {
        return report.findings().stream().map(finding -> String.join("\n", finding.steps().stream().map(step -> step.text().getString()).toList()))
                .anyMatch(finding -> Stream.of(parts).allMatch(finding::contains));
    }

    /** Whether it is one of the rows that stand out as the cause. */
    boolean marked(BlockPos pos) {
        return rows().anyMatch(row -> row.pos().equals(pos) && row.state() == MachineReport.SlotState.MISSING);
    }

    Stream<LineReport.Row> rows() {
        return report.sections().stream().flatMap(section -> section.rows().stream());
    }
}
