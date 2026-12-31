package net.blumonium.frequencylens.shots;

import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.mojang.logging.LogUtils;
import net.blumonium.frequencylens.client.multiblock.LineReportScreen;
import net.blumonium.frequencylens.line.LineWatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import org.slf4j.Logger;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/** Scans a line of void miners of the Star Technology modpack, up to the dusts of every ore they bring up. */
final class VoidLineShots {
    private static final Logger LOG = LogUtils.getLogger();
    private static final int WARM_UP = 12000;
    private static final int SETTLE = 6000;
    private static final int WATCH_TICKS = 6000;

    private final ShotDirector director;
    private final LineTrial trial;
    private VoidLine line;
    private long dusts;
    private double perMinute;
    private double before;

    VoidLineShots(ShotDirector director) {
        this.director = director;
        this.trial = new LineTrial(director, "the void line");
    }

    void plan(MultiblockShots shots) {
        for (String type : List.of("void_excavation", "aqueous_void_excavation", "plant_ore_processing")) {
            director.check("the pack's recipes for " + type + " are there", 0, () -> hasRecipes(type));
        }
        director.step("void: go there", 500, () -> director.teleport(shots.base().offset(0, 52, 50), 0, 25));
        director.waitForWorld();
        director.step("void: build", 500, () -> MultiblockShots.server(level -> {
            line = new VoidLine(new LineRig(level, shots.base().offset(-35, 40, 55)));
            line.build();
        }));
        director.step("void: start", 2000, () -> MultiblockShots.server(level -> trial.start(line.rig, line.machines.values())));
        director.check("the multiblocks of the void line are formed", 10000, this::isFormed);
        trial.warp("warm up", WARM_UP);
        measure("as it was built");
        trial.verify("the lens says that the pipe for the drilling fluid is too slow", () -> trial.says("waits for Drilling Fluid",
                "There is enough in the Super Tank III", "It moves the most it can (1,000 mB/s)"));
        look();

        director.step("void: faster drilling fluid", 200, () -> MultiblockShots.server(level -> {
            before = perMinute;
            line.upgradeDrillingPipe();
        }));
        trial.warp("settle", SETTLE);
        measure("with a faster pipe");
        trial.verify("following its advice keeps the extractors running", () -> IntStream.rangeClosed(1, VoidLine.EXTRACTORS)
                .allMatch(i -> trial.worked(line.places.get("extractor " + i)) > 98));
        trial.verify("the lens says that the slurry centrifuge is next", () -> trial.says("Advanced Centrifuge II makes it and is always running")
                && trial.marked(line.places.get("slurry centrifuge")));
        trial.verify("the lens says that an ore plant can't keep up", () -> trial.says("Ore Processing Plant [OPP]", "is always running, and Crushed",
                "next overclock needs 32,768 EU/t"));

        director.step("void: switch the excavator on", 200, () -> MultiblockShots.server(level -> line.excavator.setRunning(true)));
        trial.warp("settle", SETTLE);
        measure("with the excavator");
        trial.verify("the lens says that the raw ores of the excavator have nowhere to go", () -> trial.shows(line.places.get("excavator"),
                "No room for Raw"));

        director.step("void: follow the rest of the advice", 200, () -> MultiblockShots.server(level -> line.upgradeBusyMachines()));
        director.check("the better ore plants are formed", 10000, this::isFormed);
        trial.warp("settle", SETTLE);
        measure("with better machines");
        trial.verify("following its advice makes a lot more dust", () -> perMinute > before * 1.5);
        trial.verify("the lens says that the by-product of the better macerator has nowhere to go", () -> trial.says(
                "Elite Macerator", "has no room for its Stone Dust", "No storage it leads to takes it"));

        director.step("void: no more drilling fluid", 200, () -> MultiblockShots.server(level -> line.runOutOfDrillingFluid()));
        trial.warp("run dry", SETTLE);
        measure("without drilling fluid");
        trial.verify("the lens says that the drilling fluid ran out", () -> trial.says("waits for Drilling Fluid 100% of the time",
                "The Super Tank III before it has none", "Nothing in this line fills that up again"));
        director.step("void: remove", 200, () -> MultiblockShots.server(level -> trial.remove()));
    }

    /** As a player would. */
    private void look() {
        Minecraft mc = Minecraft.getInstance();
        BlockPos[] clicked = {null};
        director.step("void: hold the lens", 300, () -> {
            clicked[0] = line.places.get("extractor 2");
            MultiblockShots.holdLineLens();
            mc.player.getAbilities().flying = true;
            director.teleport(clicked[0].offset(0, 0, -4), 0.0F, 10.0F);
        });
        director.waitForWorld();
        director.step("void: click", 500, () -> MultiblockShots.click(clicked[0]));
        director.step("void: mouse away", 0, () -> director.hover(new int[] {0, 0}));
        director.check("the void line is understood after half a minute", 40000, () -> mc.screen instanceof LineReportScreen screen
                && screen.seconds() >= LineWatcher.SETTLED_SECONDS && LineRig.text(screen.report()).contains("Drilling Fluid"));
        for (int page = 0; page < 5; page++) {
            int number = page;
            director.step("shot: void line", 300, () -> director.shot("54_void_" + number + ".png"));
            director.step("void: scroll", 100, () -> mc.screen.mouseScrolled(mc.screen.width / 2.0, mc.screen.height / 2.0, -8));
        }
        director.step("void: close", 200, () -> mc.setScreen(null));
        director.step("void: stand back", 200, () -> director.teleport(line.rig.at(34, 30, -22), 0.0F, 38.0F));
        director.waitForWorld();
        director.step("shot: void line marked", 1500, () -> director.shot("55_void_marked.png"));
        director.step("void: beside the miners", 200, () -> director.teleport(line.rig.at(-8, 14, -8), -45.0F, 28.0F));
        director.waitForWorld();
        director.step("shot: void miners", 1500, () -> director.shot("56_void_miners.png"));
    }

    private static boolean hasRecipes(String type) {
        return Minecraft.getInstance().level.getRecipeManager().getAllRecipesFor(GTRegistries.RECIPE_TYPES.get(new ResourceLocation("gtceu", type))).size() > 0;
    }

    private boolean isFormed() {
        boolean[] formed = {false};
        MultiblockShots.server(level -> {
            formed[0] = line.multiblocks.stream().allMatch(LineMultiblock::isFormed);
            if (!formed[0]) {
                LOG.info("[shots] not formed: {}", line.machines.entrySet().stream().filter(entry -> line.multiblocks.stream()
                        .anyMatch(multiblock -> multiblock.controller.equals(entry.getValue()) && !multiblock.isFormed())).map(Map.Entry::getKey).toList());
            }
        });
        return formed[0];
    }

    private void measure(String how) {
        director.step("void: weigh", 100, () -> MultiblockShots.server(level -> dusts = total(line.dusts)));
        trial.watch(how, () -> line.places.get("extractor 1"), WATCH_TICKS);
        director.step("void: compare " + how, 0, () -> MultiblockShots.server(level -> {
            perMinute = (total(line.dusts) - dusts) * 1200.0 / trial.ticks();
            LOG.info("[shots] line: {} dusts a minute, {} kinds, on the side {}", Math.round(perMinute), line.dusts.size(), line.sideline);
            trial.verifyRuns("void line " + how, line.machines);
        }));
    }

    private static long total(Map<Item, Long> amounts) {
        return amounts.values().stream().mapToLong(Long::longValue).sum();
    }
}
