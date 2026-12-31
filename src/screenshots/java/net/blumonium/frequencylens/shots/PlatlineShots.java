package net.blumonium.frequencylens.shots;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.mojang.logging.LogUtils;
import net.blumonium.frequencylens.FrequencyLens;
import net.blumonium.frequencylens.client.multiblock.LineReportScreen;
import net.blumonium.frequencylens.line.LineReport;
import net.blumonium.frequencylens.line.LineWatch;
import net.blumonium.frequencylens.line.LineWatcher;
import net.blumonium.frequencylens.multiblock.MachineReport;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

/**
 * GregTech's whole platinum line, from purified chalcopyrite to the six metals, with its real recipes. What the lens
 * says is compared with what was measured without it, and then its advice is followed to see whether that helps.
 */
final class PlatlineShots {
    private static final Logger LOG = LogUtils.getLogger();
    /** Long enough for the first iridium to come out. */
    private static final int WARM_UP = 12000;
    private static final int WATCH_TICKS = 6000;
    /** Ticks run in one go, so the game still draws in between. */
    private static final int AT_ONCE = 200;
    /** The locked up branches share one cause; the platinum with its chlorine has another. */
    private static final int MOST_CAUSES = 3;

    private final ShotDirector director;
    private Platline line;
    private boolean ticking;
    private LineWatch watch;
    private long spent;
    private LineReport report;
    private final Map<BlockPos, Integer> worked = new HashMap<>();
    private Map<String, Long> made = Map.of();
    private Map<String, Double> before = Map.of();
    private Map<String, Double> rates = Map.of();

    PlatlineShots(ShotDirector director) {
        this.director = director;
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ServerTickEvent event) -> {
            if (!ticking) {
                return;
            }
            if (event.phase == TickEvent.Phase.START) {
                line.rig.tick();
            } else if (watch != null) {
                long start = System.nanoTime();
                watch.tick(line.rig.player());
                spent += System.nanoTime() - start;
                line.machines.forEach((name, pos) -> {
                    if (((IRecipeLogicMachine) MetaMachine.getMachine(line.rig.level, pos)).getRecipeLogic().isWorking()) {
                        worked.merge(pos, 1, Integer::sum);
                    }
                });
            }
        });
    }

    void plan(MultiblockShots shots) {
        Minecraft mc = Minecraft.getInstance();
        director.step("platline: go there", 500, () -> director.teleport(shots.base().offset(-10, 52, 44), 0, 25));
        director.waitForWorld();
        director.step("platline: build", 500, () -> MultiblockShots.server(level -> {
            line = new Platline(new LineRig(level, shots.base().offset(-30, 40, 60)));
            line.build();
        }));
        director.step("platline: start", 2000, () -> MultiblockShots.server(level -> {
            line.rig.finish();
            ticking = true;
        }));
        director.check("the multiblocks of the platinum line are formed", 10000, this::isFormed);
        warp("warm up", WARM_UP);

        measure("as it was built");
        check("the lens says that the reactor for the inert mixture holds back ruthenium", () -> says("Ruthenium Tetroxide",
                "Large Chemical Reactor [LCR] makes it and is always running") && marked("inert reactor"));
        check("the lens says that the centrifuge holds back the others", () -> says("Large Centrifugal Unit [LCU] makes it and is always running"));
        look(mc);

        director.step("platline: follow the advice", 200, () -> MultiblockShots.server(level -> {
            before = rates;
            line.upgradeInertReactor();
        }));
        director.check("the better reactor is formed", 10000, this::isFormed);
        warp("settle", 3000);
        measure("with a better reactor");
        check("following its advice makes more ruthenium", () -> rates.get("Ruthenium") > before.get("Ruthenium") * 1.5);

        director.step("platline: the chlorine isn't used any more", 200, () -> MultiblockShots.server(level -> line.stopUsingChlorine()));
        warp("fill up", 3000);
        measure("with too much chlorine");
        check("the lens says that the chlorine has nowhere to go", () -> says("Electrolyzer has no room for its Chlorine", "is full")
                && marked("chlorine"));
        director.step("platline: close a side", 200, () -> MultiblockShots.server(level -> line.takeOnOutputSide(false)));
        warp("fill the hatch", 6000);
        measure("with a tank that takes nothing on that side");
        check("the lens says that a pipe brings nothing", () -> says("has no room for its Hydrogen", "only brings nothing",
                "whether the Super Tank III takes it on that side"));

        director.step("platline: far too much hydrogen", 200, () -> MultiblockShots.server(level -> {
            line.takeOnOutputSide(true);
            line.fillHydrogen();
        }));
        warp("lock up", 3000);
        measure("with a full hydrogen tank");
        check("the lens says that the hydrogen has nowhere to go", () -> report.findings().size() <= MOST_CAUSES
                && says("has no room for its Hydrogen", "Make room in the Super Tank") && marked("hydrogen"));
        director.step("platline: remove", 200, () -> MultiblockShots.server(level -> {
            ticking = false;
            line.rig.remove();
        }));
    }

    private boolean isFormed() {
        boolean[] formed = {false};
        MultiblockShots.server(level -> formed[0] = line.multiblocks.stream().allMatch(LineMultiblock::isFormed));
        return formed[0];
    }

    private void check(String name, BooleanSupplier holds) {
        director.step("platline: check", 0, () -> director.verify(name, report != null && holds.getAsBoolean()));
    }

    /** All in one of the findings. */
    private boolean says(String... parts) {
        return report.findings().stream().map(finding -> String.join("\n", finding.steps().stream().map(step -> step.text().getString()).toList()))
                .anyMatch(finding -> Stream.of(parts).allMatch(finding::contains));
    }

    private boolean marked(String name) {
        BlockPos pos = line.places.get(name);
        return report.sections().stream().flatMap(section -> section.rows().stream()).anyMatch(row -> row.pos().equals(pos)
                && row.state() == MachineReport.SlotState.MISSING) || report.findings().size() > 1;
    }

    /** Lets time pass faster. */
    private void warp(String name, int ticks) {
        int[] left = {ticks};
        director.waitUntil("platline: " + name, 100, () -> {
            MultiblockShots.server(level -> {
                for (int i = 0; i < AT_ONCE && left[0] > 0; i++, left[0]--) {
                    level.getServer().tickServer(() -> false);
                }
            });
            return left[0] <= 0;
        });
    }

    private void measure(String name) {
        director.step("platline: watch", 100, () -> MultiblockShots.server(level -> {
            worked.clear();
            spent = 0;
            made = line.made();
            watch = LineWatch.start(line.rig.player(), line.places.get("inert reactor"));
        }));
        warp("watch " + name, WATCH_TICKS);
        director.step("platline: report " + name, 100, () -> MultiblockShots.server(level -> {
            int ticks = watch.ticks();
            long start = System.nanoTime();
            report = watch.report().tidy();
            long reporting = System.nanoTime() - start;
            List<String> mismatches = line.rig.mismatches(watch);
            watch.stop();
            watch = null;
            LineRig.log("the platinum line " + name, report);
            LOG.info("[shots] line: the platinum line has {} nodes and {} links; watching costs {} us a tick, a report {} us", report.sections()
                    .stream().mapToInt(section -> section.rows().size()).sum(), line.rig.pipes(), spent / ticks / 1000, reporting / 1000);
            Map<String, Long> now = line.made();
            rates = new TreeMap<>();
            now.forEach((metal, amount) -> rates.put(metal, (amount - made.get(metal)) * 1200.0 / ticks));
            LOG.info("[shots] line: made a minute: {}", rates);
            director.verify("platline " + name + ": the counts add up " + mismatches, mismatches.isEmpty());
            List<String> wrong = new ArrayList<>();
            line.machines.forEach((machine, pos) -> {
                double really = 100.0 * worked.getOrDefault(pos, 0) / ticks;
                String shown = report.sections().get(0).rows().stream().filter(row -> row.pos().equals(pos)).findFirst()
                        .map(row -> row.value().getString()).orElse("missing");
                LOG.info("[shots]   {} runs {}%, the lens says {}", machine, Math.round(really), shown);
                if (shown.equals("missing") || Math.abs(Double.parseDouble(shown.replaceAll("[^0-9]", "")) - really) > 2) {
                    wrong.add(machine);
                }
            });
            director.verify("platline " + name + ": every machine runs as much as the lens says " + wrong, wrong.isEmpty());
        }));
    }

    /** As a player would. */
    private void look(Minecraft mc) {
        director.step("platline: hold the lens", 300, () -> {
            MultiblockShots.server(level -> line.rig.player().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(FrequencyLens.LINE_LENS.get())));
            mc.player.getAbilities().flying = true;
            director.teleport(line.places.get("inert reactor").offset(0, 0, -4), 0.0F, 10.0F);
        });
        director.waitForWorld();
        director.step("platline: click", 500, () -> MultiblockShots.click(line.places.get("inert reactor")));
        director.check("clicking the platinum line opens the screen at once", 1500, () -> mc.screen instanceof LineReportScreen screen
                && screen.isLive() && screen.seconds() == 0);
        director.step("platline: mouse away", 0, () -> director.hover(new int[] {0, 0}));
        director.check("the platinum line is understood after half a minute", 40000, () -> mc.screen instanceof LineReportScreen screen
                && screen.seconds() >= LineWatcher.SETTLED_SECONDS && LineRig.text(screen.report()).contains("always running"));
        for (int page = 0; page < 5; page++) {
            int number = page;
            director.step("shot: platline", 300, () -> director.shot("52_platline_" + number + ".png"));
            director.step("platline: scroll", 100, () -> mc.screen.mouseScrolled(mc.screen.width / 2.0, mc.screen.height / 2.0, -8));
        }
        director.step("platline: close", 200, () -> mc.setScreen(null));
        director.step("platline: stand back", 200, () -> director.teleport(line.rig.at(20, 24, -16), 0.0F, 38.0F));
        director.waitForWorld();
        director.step("shot: platline marked", 1500, () -> director.shot("53_platline_marked.png"));
    }
}
