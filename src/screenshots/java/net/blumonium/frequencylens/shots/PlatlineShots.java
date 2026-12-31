package net.blumonium.frequencylens.shots;

import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.mojang.logging.LogUtils;
import net.blumonium.frequencylens.FrequencyLens;
import net.blumonium.frequencylens.client.multiblock.LineReportScreen;
import net.blumonium.frequencylens.line.LineWatcher;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Supplier;

/**
 * GregTech's whole platinum line, from purified chalcopyrite to the six metals, with its real recipes. What the lens
 * says is compared with what was measured without it, and then its advice is followed to see whether that helps.
 */
final class PlatlineShots {
    private static final Logger LOG = LogUtils.getLogger();
    /** Long enough for the first iridium to come out. */
    private static final int WARM_UP = 12000;
    private static final int WATCH_TICKS = 6000;
    /** The locked up branches share one cause; the platinum with its chlorine has another. */
    private static final int MOST_CAUSES = 3;

    private final ShotDirector director;
    private Platline line;
    private final LineTrial trial;
    private Map<String, Long> made = Map.of();
    private Map<String, Double> before = Map.of();
    private Map<String, Double> rates = Map.of();

    PlatlineShots(ShotDirector director) {
        this.director = director;
        this.trial = new LineTrial(director, "the platinum line");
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
            trial.start(line.rig, line.machines.values());
        }));
        director.check("the multiblocks of the platinum line are formed", 10000, this::isFormed);
        trial.warp("warm up", WARM_UP);

        measure("as it was built");
        trial.verify("the lens says that the reactor for the inert mixture holds back ruthenium", () -> trial.says("waits for Rhodium Sulfate",
                "Large Chemical Reactor [LCR] (Ruthenium Tetroxide Dust) makes it and is always running", "next overclock needs 8,192 EU/t"));
        trial.verify("the lens says that the centrifuge holds back the others", () -> trial.says("Large Centrifugal Unit [LCU] makes it and is always running"));
        look(mc);

        director.step("platline: follow the advice", 200, () -> MultiblockShots.server(level -> {
            before = rates;
            line.upgradeInertReactor();
        }));
        director.check("the better reactor is formed", 10000, this::isFormed);
        trial.warp("settle", 3000);
        measure("with a better reactor");
        trial.verify("following its advice makes more ruthenium", () -> rates.get("Ruthenium") > before.get("Ruthenium") * 1.5);

        director.step("platline: the chlorine isn't used any more", 200, () -> MultiblockShots.server(level -> line.stopUsingChlorine()));
        trial.warp("fill up", 3000);
        measure("with too much chlorine");
        trial.verify("the lens says that the chlorine has nowhere to go", () -> trial.says("Electrolyzer II has no room for its Chlorine", "is full", "Nothing takes it from there"));
        director.step("platline: far too much hydrogen", 200, () -> MultiblockShots.server(level -> {
            line.useChlorineAgain();
            line.fillHydrogen();
        }));
        trial.warp("run dry", 6000);
        director.step("platline: go on", 100, () -> MultiblockShots.server(level -> line.blockHydrogenMakers()));
        trial.warp("lock up", 3000);
        measure("with a full hydrogen tank");
        trial.verify("the lens says that the hydrogen has nowhere to go", () -> trial.report().findings().size() <= MOST_CAUSES
                && trial.says("has no room for its Hydrogen", "Make room in the Super Tank") && trial.marked(line.places.get("hydrogen")));

        director.step("platline: close a side", 200, () -> MultiblockShots.server(level -> {
            line.relieveHydrogen();
            line.takeOnOutputSide(false);
        }));
        fillOutputs(() -> GTMaterials.HydrochloricAcid);
        // Until what is left in the drawers is used up as well.
        trial.warp("fill the hatch", 3000);
        measure("with a tank that takes nothing on that side");
        trial.verify("the lens says that a pipe brings nothing", () -> trial.says("Distillation Tower [DT] makes it, but has no room for its Hydrochloric Acid",
                "Fluid Pipe brings nothing", "whether the Super Tank III takes it on that side"));
        director.step("platline: remove", 200, () -> MultiblockShots.server(level -> {
            trial.remove();
        }));
    }

    /** Fills the hatches that can't get rid of a fluid, once some of it is in them. */
    private void fillOutputs(Supplier<Material> fluid) {
        trial.warp("back up", 3000);
        director.step("platline: fill the hatches", 0, () -> MultiblockShots.server(level ->
                director.verify("hatches with " + fluid.get().getName() + " are backed up", line.fillOutputs(fluid.get()) > 0)));
    }

    private boolean isFormed() {
        boolean[] formed = {false};
        MultiblockShots.server(level -> formed[0] = line.multiblocks.stream().allMatch(LineMultiblock::isFormed));
        return formed[0];
    }

    private void measure(String how) {
        director.step("platline: weigh", 100, () -> MultiblockShots.server(level -> made = line.made()));
        trial.watch(how, () -> line.places.get("inert reactor"), WATCH_TICKS);
        director.step("platline: compare " + how, 0, () -> MultiblockShots.server(level -> {
            Map<String, Long> now = line.made();
            rates = new TreeMap<>();
            now.forEach((metal, amount) -> rates.put(metal, (amount - made.get(metal)) * 1200.0 / trial.ticks()));
            LOG.info("[shots] line: made a minute: {}", rates);
            List<String> wrong = new ArrayList<>();
            line.machines.forEach((machine, pos) -> {
                double really = trial.worked(pos);
                String shown = trial.rows().filter(row -> row.pos().equals(pos)).findFirst().map(row -> row.value().getString()).orElse("missing");
                LOG.info("[shots]   {} runs {}%, the lens says {}", machine, Math.round(really), shown);
                if (shown.equals("missing") || Math.abs(Double.parseDouble(shown.replaceAll("[^0-9]", "")) - really) > 2) {
                    wrong.add(machine);
                }
            });
            director.verify("platline " + how + ": every machine runs as much as the lens says " + wrong, wrong.isEmpty());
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
