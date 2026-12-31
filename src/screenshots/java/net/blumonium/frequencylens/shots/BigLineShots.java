package net.blumonium.frequencylens.shots;

import net.blumonium.frequencylens.FrequencyLens;
import net.blumonium.frequencylens.client.multiblock.LineReportScreen;
import net.blumonium.frequencylens.line.LineReport;
import net.blumonium.frequencylens.line.LineWatcher;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lines with very many machines: whether the lens still tells what matters, and what it costs. */
final class BigLineShots {
    private static final int WARM_UP = 4000;
    private static final int WATCH_TICKS = 2000;
    /** More storages than the lens watches. */
    private static final int TOO_LONG_ROWS = 20;
    private static final int TOO_LONG_PER_ROW = 30;
    /** So many rows can still be read. */
    private static final int MOST_ROWS = 10;

    private final ShotDirector director;
    private final LineTrial trial;
    private final LineTrial tooLong;
    private BigLine line;
    private BlockPos longPipe;

    BigLineShots(ShotDirector director) {
        this.director = director;
        this.trial = new LineTrial(director, "the big line");
        this.tooLong = new LineTrial(director, "a line that is too long");
    }

    void plan(MultiblockShots shots) {
        Minecraft mc = Minecraft.getInstance();
        director.step("big line: go there", 500, () -> director.teleport(shots.base().offset(-20, 84, 40), 0, 40));
        director.waitForWorld();
        director.step("big line: build", 500, () -> MultiblockShots.server(level -> {
            LineShots.addRecipes(level);
            line = new BigLine(new LineRig(level, shots.base().offset(-30, 70, 60)));
            line.build();
        }));
        director.step("big line: start", 2000, () -> MultiblockShots.server(level -> trial.start(line.rig, line.machines())));
        trial.warp("warm up", WARM_UP);
        trial.watch("as it was built", () -> line.macerators.get(0), WATCH_TICKS);
        trial.verify("the lens says that all the macerators together hold the big line back",
                () -> trial.says("One Basic Compressor", line.macerators.size() + " × Basic Macerator make it and are always running"));
        trial.verify("alike machines share a row", () -> trial.rows().count() <= MOST_ROWS);
        trial.verify("every machine of the big line is in a row, and runs as much as it says", this::rowsAreRight);
        look(mc);

        BlockPos[] broken = new BlockPos[1];
        director.step("big line: one loses its power", 200, () -> MultiblockShots.server(level -> {
            broken[0] = line.macerators.get(line.macerators.size() / 2);
            line.cutPower(broken[0]);
        }));
        trial.watch("with one that has no power", () -> line.compressors.get(0), WATCH_TICKS);
        trial.verify("the one macerator without power is found among the others", () -> trial.says("One Basic Macerator lacks power")
                && trial.marked(broken[0]) && trial.report().culprits().equals(List.of(broken[0])));
        director.step("big line: remove", 200, () -> MultiblockShots.server(level -> trial.remove()));
        tooLong(shots);
    }

    /** Each group's share has to be the average of what its machines really did. */
    private boolean rowsAreRight() {
        List<LineReport.Row> rows = trial.report().sections().get(0).rows();
        int all = 0;
        double shown = 0;
        for (LineReport.Row row : rows) {
            Matcher count = Pattern.compile("^(\\d+) × ").matcher(row.name().getString());
            int machines = count.find() ? Integer.parseInt(count.group(1)) : 1;
            all += machines;
            shown += machines * Double.parseDouble(row.value().getString().replaceAll("[^0-9]", ""));
        }
        double really = line.machines().stream().mapToDouble(trial::worked).sum();
        return all == line.machines().size() && Math.abs(shown - really) / all < 1;
    }

    private void tooLong(MultiblockShots shots) {
        director.step("big line: one that is too long", 500, () -> MultiblockShots.server(level -> {
            LineRig rig = new LineRig(level, shots.base().offset(-30, 70, 60));
            longPipe = rig.at(-1, 0, 0);
            for (int z = 0; z < TOO_LONG_ROWS * 2; z++) {
                rig.pipe(rig.at(-1, 0, z), LineRig.ITEMS);
            }
            for (int row = 0; row < TOO_LONG_ROWS; row++) {
                for (int x = 0; x < TOO_LONG_PER_ROW; x++) {
                    rig.pipe(rig.at(x, 0, row * 2), LineRig.ITEMS);
                    rig.chest(rig.at(x, 1, row * 2), new ItemStack(LineShots.C));
                }
            }
            tooLong.start(rig, List.of());
        }));
        tooLong.watch("", () -> longPipe, 400);
        tooLong.verify("a line that is too long says that a part is left out",
                () -> tooLong.rows().count() <= MOST_ROWS && tooLong.report().notes().stream().anyMatch(note -> note.getString().contains("very long")));
        director.step("big line: remove that", 200, () -> MultiblockShots.server(level -> tooLong.remove()));
    }

    /** As a player would. */
    private void look(Minecraft mc) {
        director.step("big line: hold the lens", 300, () -> {
            MultiblockShots.server(level -> line.rig.player().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(FrequencyLens.LINE_LENS.get())));
            mc.player.getAbilities().flying = true;
            director.teleport(line.macerators.get(0).offset(0, 0, -3), 0.0F, 10.0F);
        });
        director.waitForWorld();
        director.step("big line: click", 500, () -> MultiblockShots.click(line.macerators.get(0)));
        director.check("clicking the big line opens the screen at once", 1500, () -> mc.screen instanceof LineReportScreen screen
                && screen.isLive() && screen.seconds() == 0);
        director.step("big line: mouse away", 0, () -> director.hover(new int[] {0, 0}));
        director.check("the big line is understood after half a minute", 40000, () -> mc.screen instanceof LineReportScreen screen
                && screen.seconds() >= LineWatcher.SETTLED_SECONDS && LineRig.text(screen.report()).contains("always running"));
        director.step("shot: big line", 300, () -> director.shot("54_big_line_0.png"));
        director.step("big line: scroll", 100, () -> mc.screen.mouseScrolled(mc.screen.width / 2.0, mc.screen.height / 2.0, -20));
        director.step("shot: big line, scrolled", 300, () -> director.shot("54_big_line_1.png"));
        director.step("big line: close", 200, () -> mc.setScreen(null));
        director.step("big line: stand back", 200, () -> director.teleport(line.rig.at(10, 16, -8), 0.0F, 40.0F));
        director.waitForWorld();
        director.step("shot: big line marked", 1500, () -> director.shot("55_big_line_marked.png"));
    }
}
