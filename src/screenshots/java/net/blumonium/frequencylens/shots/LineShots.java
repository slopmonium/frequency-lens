package net.blumonium.frequencylens.shots;

import com.buuz135.functionalstorage.block.tile.StorageControllerTile;
import com.buuz135.functionalstorage.item.LinkingToolItem;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.WorkableTieredMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.data.machines.GTAEMachines;
import com.gregtechceu.gtceu.common.data.machines.GTResearchMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.part.DataAccessHatchMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import com.mojang.logging.LogUtils;
import net.blumonium.frequencylens.client.multiblock.LineReportScreen;
import net.blumonium.frequencylens.client.multiblock.LineState;
import net.blumonium.frequencylens.line.LineReport;
import net.blumonium.frequencylens.line.LineWatch;
import net.blumonium.frequencylens.line.LineWatcher;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;

/** Small production lines, each held back by something else, all running and watched side by side. */
final class LineShots {
    private static final Logger LOG = LogUtils.getLogger();
    private static final int WATCH_TICKS = 700;
    private static final int COLUMNS = 3;

    /** A is crushed to B in 5 seconds, and B pressed to C in 2. */
    static final Item A = Items.NAUTILUS_SHELL;
    static final Item B = Items.SCUTE;
    private static final Item D = Items.PRISMARINE_SHARD;
    static final Item C = Items.DISC_FRAGMENT_5;
    /** 32 at once, every 2 seconds. */
    private static final Item BULK = Items.POPPED_CHORUS_FRUIT;
    /** Washed in a bucket of water, for 5 seconds. */
    private static final Item DIRTY = Items.FERMENTED_SPIDER_EYE;

    private final ShotDirector director;
    private final List<Line> lines = new ArrayList<>();
    private boolean ticking;
    private long spent;
    private long spentReporting;

    LineShots(ShotDirector director) {
        this.director = director;
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ServerTickEvent event) -> {
            if (!ticking) {
                return;
            }
            if (event.phase == TickEvent.Phase.START) {
                lines.forEach(line -> line.rig.tick());
            } else {
                long start = System.nanoTime();
                lines.forEach(Line::watch);
                spent += System.nanoTime() - start;
            }
        });
    }

    void plan(MultiblockShots shots) {
        plan();
        Minecraft mc = Minecraft.getInstance();
        director.step("line: build", 500, () -> MultiblockShots.server(level -> {
            addRecipes(level);
            BlockPos base = shots.base().offset(-30, 90, 40);
            director.teleport(base.offset(20, 6, -8), 0, 30);
            for (int i = 0; i < lines.size(); i++) {
                lines.get(i).place(new LineRig(level, base.offset(i % COLUMNS * 16, 0, i / COLUMNS * 6)));
            }
        }));
        director.step("line: connect", 2000, () -> MultiblockShots.server(level -> {
            lines.forEach(line -> line.rig.finish());
            ticking = true;
        }));
        // Long enough for every machine to use up what it was given to begin with.
        director.step("line: watch", 15000, () -> MultiblockShots.server(level -> {
            lines.forEach(Line::start);
            spent = 0;
        }));
        director.waitUntil("line: reports", 1000, () -> lines.stream().allMatch(line -> line.done));
        director.step("line: cost", 0, () -> LOG.info("[shots] line: {} lines cost {} us a tick to watch, and {} us for each report",
                lines.size(), spent / WATCH_TICKS / 1000, spentReporting / lines.size() / 1000));
        for (Line line : lines) {
            director.step("line: check", 50, () -> {
                LineRig.log(line.name, line.report);
                director.verify("line: " + line.name, line.report != null && line.expected.test(line.report));
                director.verify("line: " + line.name + ", the counts add up " + line.mismatches, line.report != null
                        && line.mismatches.isEmpty());
                if (line.culprit != null) {
                    director.verify("line: " + line.name + ", the right block is marked", line.report != null
                            && line.report.culprits().contains(line.culprit));
                }
            });
        }
        screen(mc, line("a slow first machine"), 6, "50_line_slow_machine");
        screen(mc, line("a slow pipe"), 2, "51_line_slow_pipe");
        Line alone = line("a slow pipe");
        director.step("line: a lone machine", 200, () -> MultiblockShots.server(level ->
                alone.rig.machine(alone.at(0, 2, 0), GTMachines.MACERATOR[GTValues.LV], false)));
        director.step("line: click it", 800, () -> MultiblockShots.click(alone.at(0, 2, 0)));
        director.check("a machine with nothing connected says so", 2000, () -> mc.screen == null
                && director.actionBar().contains("Nothing is connected"));
        director.step("line: stop", 200, () -> MultiblockShots.server(level -> ticking = false));
        Line broken = line("a slow first machine");
        // The server ignores clicks from too far away.
        director.step("line: go to the first", 100, () -> director.teleport(broken.at(6, 1, -4), -5.0F, 25.0F));
        director.step("line: watch one that goes away", 1500, () -> MultiblockShots.click(broken.at(6, 0, 0)));
        director.check("a line that will go away is watched", 5000, () -> mc.screen instanceof LineReportScreen screen
                && screen.seconds() == 2);
        director.step("line: take it away", 100, () -> MultiblockShots.server(level -> lines.forEach(line -> line.rig.remove())));
        director.check("a line that goes away ends the watch, and what was seen stays", 5000, () -> mc.screen instanceof
                LineReportScreen screen && !screen.isLive() && !screen.report().sections().isEmpty() && !LineWatcher.isActive());
        director.step("line: close", 200, () -> mc.setScreen(null));
    }

    private Line line(String name) {
        return lines.stream().filter(line -> line.name.equals(name)).findFirst().orElseThrow();
    }

    /** As a player would: click, look at the screen while it updates, and close it. */
    private void screen(Minecraft mc, Line line, int x, String file) {
        director.step("line: go there", 300, () -> {
            mc.setScreen(null);
            MultiblockShots.holdLineLens();
            mc.player.getAbilities().flying = true;
            director.teleport(line.at(x, 1, -4), -5.0F, 25.0F);
        });
        director.waitForWorld();
        director.step("line: click", 500, () -> MultiblockShots.click(line.at(x, 0, 0)));
        director.check("clicking " + line.name + " opens the screen at once", 1500, () -> mc.screen instanceof LineReportScreen screen
                && screen.isLive() && screen.seconds() == 0);
        director.step("line: mouse away", 0, () -> director.hover(new int[] {0, 0}));
        director.check(line.name + " updates every second", 6000, () -> mc.screen instanceof LineReportScreen screen
                && screen.seconds() >= 3 && !screen.report().sections().isEmpty());
        director.step("shot: early", 100, () -> director.shot(file + "_early.png"));
        director.check(line.name + " is understood after half a minute", 40000, () -> mc.screen instanceof LineReportScreen screen
                && screen.seconds() >= LineWatcher.SETTLED_SECONDS && line.expected.test(screen.report()));
        director.step("shot: " + line.name, 300, () -> director.shot(file + ".png"));
        director.step("line: scroll", 300, () -> mc.screen.mouseScrolled(mc.screen.width / 2.0, mc.screen.height / 2.0, -20));
        director.step("shot: " + line.name + ", scrolled", 300, () -> director.shot(file + "_scrolled.png"));
        director.step("line: close", 200, () -> mc.setScreen(null));
        director.check("closing the screen ends the watch", 2000, () -> !LineWatcher.isActive());
        director.check("the cause of " + line.name + " is marked in the world", 1000, () -> !LineState.visibleTargets().isEmpty());
        director.step("shot: marked", 1200, () -> director.shot(file + "_marked.png"));
    }

    // ---- the lines -------------------------------------------------------------------------------

    private void plan() {
        // GregTech's machines don't exist yet when this runs.
        Supplier<MachineDefinition> mill = () -> GTMachines.MACERATOR[GTValues.LV];
        Supplier<MachineDefinition> press = () -> GTMachines.COMPRESSOR[GTValues.LV];
        Supplier<MachineDefinition> bath = () -> GTMachines.CHEMICAL_BATH[GTValues.LV];
        String busy = "Compressor: always running";
        line("a slow first machine", says("Compressor waits for Scute", "Macerator makes it and is always running"), line -> line
                .drawer(0, A, 2000).pipe(1).machine(2, mill).pipe(3).drawer(4, B, 0).pipe(5).machine(6, press).pipe(7).chest(8).blame(2));
        line("a line without enough to do", says("Compressor waits for Scute", "Macerator makes it, but waits for Nautilus Shell", "runs out of it",
                "Nothing in this line fills that up"), line -> line.drawer(0, A, 0).pipe(1).machine(2, mill).pipe(3).machine(4, press)
                .pipe(5).chest(6).supply(0, A, 175).blame(0));
        line("a slow pipe", says("Macerator waits for Popped", "There is enough in the", "It moves the most it can (4/s)"), line -> line
                .drawer(0, BULK, 2000).pipe(1).machine(2, mill).pipe(3).chest(4).blame(1));
        line("a full chest", says("Compressor has no room for its Disc Fragment", "Chest it goes to is full", "Nothing takes it from there"),
                line -> line.drawer(0, B, 2000).pipe(1).machine(2, press).pipe(3).chest(4, Items.COBBLESTONE).output(2, C).blame(4));
        line("a leftover without a place", says("Compressor has no room for its Nautilus Shell", "No storage it leads to takes it"), line -> line
                .drawer(0, B, 2000).pipe(1).machine(2, press).pipe(3).drawer(4, C, 0).output(2, A).blame(2));
        line("a slow last machine beside an idle one", says("Macerator is always running, and Nautilus Shell piles up before it"), line -> line
                .drawer(0, D, 2000).pipe(1).plainPipe(1, 1).plainPipe(1, 2).machine(2, 2, bath).machine(2, press).pipe(3).drawer(4, A, 64)
                .pipe(5).machine(6, mill).pipe(7).chest(8));
        line("machines that push", says("Compressor waits for Scute", "Macerator makes it and is always running"), line -> line
                .drawer(0, A, 2000).pipe(1).machine(2, mill).push(2).machine(3, press).push(3).chest(4).blame(2));
        line("covers instead of pipes", says(busy), line -> line.drawer(0, B, 2000).machine(1, press).conveyor(1, Direction.WEST, IO.IN)
                .conveyor(1, Direction.EAST, IO.OUT).chest(2).blame(1));
        line("GregTech's item pipes", says(busy), line -> line.drawer(0, B, 2000).itemPipe(1).conveyor(1, Direction.WEST, IO.IN).itemPipe(2)
                .machine(3, press).push(3).itemPipe(4).chest(5));
        line("a tank that ran out", says("Chemical Bath waits for Water", "Tank", "Nothing in this line fills that up"), line -> line
                .drawer(0, DIRTY, 2000).pipe(1).machine(2, bath).tank(2, -2, 1500).fluidPipe(2, -1, Direction.NORTH).pipe(3).chest(4)
                .blame(2, -2));
        line("fluids in Pipez' pipes", says("Chemical Bath: always running"), line -> line.drawer(0, DIRTY, 2000).pipe(1).machine(2, bath)
                .tank(2, -2, 2_000_000).fluidPipe(2, -1, Direction.NORTH).pipe(3).chest(4));
        line("fluids in GregTech's pipes", says("Chemical Bath: always running"), line -> line.drawer(0, DIRTY, 2000).pipe(1).machine(2, bath)
                .tank(2, -3, 2_000_000).gtFluidPipe(2, -2).pump(2, -2, Direction.NORTH, IO.IN).gtFluidPipe(2, -1).pipe(3).chest(4));
        line("an Ender Drawer at the start", says("Macerator waits for Nautilus Shell", "comes from the Ender Drawer. Only"), line -> line
                .enderDrawer(0).pipe(1).machine(2, mill).pipe(3).chest(4).supply(0, A, 175));
        line("Ender Item Links at both ends", says("Compressor waits for Scute", "comes from the Ender Item Link. Only"), line -> line
                .machine(0, press).itemLink(0, Direction.WEST, "11111111", IO.OUT).itemLink(0, Direction.EAST, "22222222", IO.IN)
                .supplyLink("11111111", B, 175));
        line("drawers behind a controller", says("Macerator waits for Nautilus Shell", "Storage Controller it comes from runs out of it"), line ->
                line.controller(0, A, false).pipe(1).machine(2, mill).pipe(3).chest(4).supply(0, A, 175));
        line("a controller with an Ender Drawer", says("Macerator waits for", "kept in an Ender Drawer"), line -> line.controller(0, A, true)
                .pipe(1).machine(2, mill).pipe(3).chest(4).supply(0, A, 175));
        line("two machines sharing the work", says("Compressor waits for", "2 × ", "always running"), line -> line.drawer(0, A, 2000)
                .pipe(1).plainPipe(1, 1).plainPipe(1, 2).machine(2, mill).machine(2, 2, mill).pipe(3).plainPipe(3, 1).pipe(3, 2)
                .machine(4, press).pipe(5).chest(6).input(2, 0, A).input(2, 2, A));
        line("a machine that is switched off", says("Compressor", "Macerator before it is switched off"), line -> line.drawer(0, A, 200).pipe(1)
                .machine(2, mill).pipe(3).machine(4, press).pipe(5).chest(6).off(2).blame(2));
        line("a machine without power", says("Macerator lacks power"), line -> line.drawer(0, A, 200).pipe(1).machine(2, mill).pipe(3).chest(4)
                .unpowered(2).blame(2));
        line("a circle", says("in a circle"), line -> line.machine(0, press).pipe(1).machine(2, mill).pipe(3).plainPipe(3, 1).plainPipe(3, 2)
                .plainPipe(2, 2).plainPipe(1, 2).plainPipe(0, 2).plainPipe(0, 1));
        line("a storage that hides the shortage", says(busy, "runs out of", "min at this rate"), line -> line.drawer(0, A, 2000).pipe(1)
                .machine(2, mill).pipe(3).drawer(4, B, 200).pipe(5).machine(6, press).pipe(7).chest(8));
        line("two kinds of pipes", says(busy), line -> line.drawer(0, B, 2000).pipe(1).itemPipe(2).itemPipe(3).machine(4, press).pipe(5)
                .chest(6));
        line("a multiblock", says("Maceration Tower [LMT] waits for", "There is enough in the", "moves the most it can"), line -> line.tower(false));
        line("a multiblock on an ME network", says("Maceration Tower", "ME network"), line -> line.tower(true));
        line("a data hatch without a cable", says("Assembly Line [AL]", "Optical Data Reception Hatch isn't connected"), Line::assemblyLine);
        line("a line into an unloaded chunk", report -> says(busy).test(report) && report.notes().stream()
                .anyMatch(note -> note.getString().contains("unloaded")), line -> {
            line.drawer(0, B, 2000).pipe(1).machine(2, press).push(2).chest(3);
            for (int z = 1; z <= 320; z++) {
                line.plainPipe(1, z);
            }
        });
    }

    private static Predicate<LineReport> says(String... parts) {
        return report -> Stream.of(parts).allMatch(LineRig.text(report)::contains);
    }

    static void addRecipes(ServerLevel level) {
        List<Recipe<?>> recipes = new ArrayList<>(level.getRecipeManager().getRecipes());
        add(recipes, "a_to_b", GTRecipeTypes.MACERATOR_RECIPES, new ItemStack(A), 100, builder -> builder.outputItems(new ItemStack(B)));
        add(recipes, "b_to_c", GTRecipeTypes.COMPRESSOR_RECIPES, new ItemStack(B), 40, builder -> builder.outputItems(new ItemStack(C)));
        add(recipes, "d_to_a", GTRecipeTypes.COMPRESSOR_RECIPES, new ItemStack(D), 40, builder -> builder.outputItems(new ItemStack(A)));
        add(recipes, "bulk", GTRecipeTypes.MACERATOR_RECIPES, new ItemStack(BULK, 32), 40, builder -> builder.outputItems(new ItemStack(C)));
        add(recipes, "assembled", GTRecipeTypes.ASSEMBLY_LINE_RECIPES, new ItemStack(B), 40, builder -> builder.outputItems(new ItemStack(C)));
        add(recipes, "dirty", GTRecipeTypes.CHEMICAL_BATH_RECIPES, new ItemStack(DIRTY), 100, builder ->
                builder.inputFluids(new FluidStack(Fluids.WATER, 1000)).outputItems(new ItemStack(C)));
        level.getRecipeManager().replaceRecipes(recipes);
    }

    private static void add(List<Recipe<?>> recipes, String name, GTRecipeType type, ItemStack input, int duration, Consumer<GTRecipeBuilder> rest) {
        BottleneckShots.add(recipes, "line_" + name, type, GTValues.LV, input, rest.andThen(builder -> builder.duration(duration)));
    }

    private void line(String name, Predicate<LineReport> expected, Consumer<Line> setup) {
        lines.add(new Line(name, expected, setup));
    }

    /** One of them. Built along the x axis; its columns count from the west. */
    private final class Line {
        final String name;
        final Predicate<LineReport> expected;
        private final Consumer<Line> setup;
        LineRig rig;
        private LineWatch watch;
        private BlockPos click;
        List<String> mismatches = List.of();
        volatile LineReport report;
        volatile boolean done;
        BlockPos culprit;

        Line(String name, Predicate<LineReport> expected, Consumer<Line> setup) {
            this.name = name;
            this.expected = expected;
            this.setup = setup;
        }

        void place(LineRig rig) {
            this.rig = rig;
            setup.accept(this);
        }

        BlockPos at(int x, int y, int z) {
            return rig.at(x, y, z);
        }

        void start() {
            watch = LineWatch.start(rig.player(), click);
            if (watch == null) {
                LOG.info("[shots] line: {} has nothing to watch", name);
                done = true;
            }
        }

        void watch() {
            if (watch == null || done) {
                return;
            }
            boolean goesOn = watch.tick(rig.player());
            if (watch.ticks() >= WATCH_TICKS || !goesOn) {
                report = watch.report().tidy();
                // Only the later ones count, as the first ones are slow in any program.
                for (int i = 0; i < 20; i++) {
                    long start = System.nanoTime();
                    watch.report();
                    spentReporting += i < 10 ? 0 : (System.nanoTime() - start) / 10;
                }
                mismatches = rig.mismatches(watch);
                watch.stop();
                done = true;
            }
        }

        // ---- parts

        Line blame(int x) {
            return blame(x, 0);
        }

        Line blame(int x, int z) {
            culprit = at(x, 0, z);
            return this;
        }

        Line drawer(int x, Item item, int count) {
            rig.drawer(at(x, 0, 0), new ItemStack(item, Math.max(1, count)));
            return this;
        }

        Line chest(int x) {
            rig.chest(at(x, 0, 0), null);
            return this;
        }

        Line chest(int x, Item full) {
            rig.chest(at(x, 0, 0), new ItemStack(full));
            return this;
        }

        Line enderDrawer(int x) {
            rig.enderDrawer(at(x, 0, 0), UUID.randomUUID().toString());
            return this;
        }

        Line controller(int x, Item item, boolean ender) {
            rig.set(at(x, 0, 0), ShotDirector.facing(LineRig.block("functionalstorage", "storage_controller").defaultBlockState(), Direction.NORTH));
            BlockPos drawer = at(x, 1, 0);
            if (ender) {
                rig.enderDrawer(drawer, UUID.randomUUID().toString());
                rig.insert(drawer, new ItemStack(item));
            } else {
                rig.drawer(drawer, new ItemStack(item));
            }
            ((StorageControllerTile<?>) rig.level.getBlockEntity(at(x, 0, 0))).addConnectedDrawers(LinkingToolItem.ActionMode.ADD, drawer);
            return this;
        }

        /** One of something every so many ticks. */
        Line supply(int x, Item item, int interval) {
            rig.every(interval, () -> rig.insert(at(x, 0, 0), new ItemStack(item)));
            return this;
        }

        Line supplyLink(String channel, Item item, int interval) {
            rig.every(interval, () -> GtScene.addItems(channel, new ItemStack(item)));
            return this;
        }

        Line tank(int x, int z, int water) {
            BlockPos pos = at(x, 0, z);
            rig.machine(pos, GTMachines.SUPER_TANK[GTValues.LV], false);
            rig.last(() -> rig.insert(pos, new FluidStack(Fluids.WATER, water)));
            return this;
        }

        Line machine(int x, Supplier<MachineDefinition> machine) {
            return machine(x, 0, machine);
        }

        Line machine(int x, int z, Supplier<MachineDefinition> machine) {
            click = at(x, 0, z);
            rig.machine(click, machine.get(), true);
            return this;
        }

        Line input(int x, int z, Item item) {
            rig.last(() -> ((WorkableTieredMachine) MetaMachine.getMachine(rig.level, at(x, 0, z))).importItems.setStackInSlot(0, new ItemStack(item, 8)));
            return this;
        }

        Line output(int x, Item item) {
            rig.last(() -> ((WorkableTieredMachine) MetaMachine.getMachine(rig.level, at(x, 0, 0))).exportItems.setStackInSlot(0, new ItemStack(item, 64)));
            return this;
        }

        Line off(int x) {
            rig.last(() -> ((WorkableTieredMachine) MetaMachine.getMachine(rig.level, at(x, 0, 0))).setWorkingEnabled(false));
            return this;
        }

        Line unpowered(int x) {
            rig.unpowered(at(x, 0, 0));
            return this;
        }

        Line push(int x) {
            rig.push(at(x, 0, 0), Direction.EAST, false);
            return this;
        }

        Line conveyor(int x, Direction side, IO io) {
            rig.conveyor(at(x, 0, 0), side, io);
            return this;
        }

        Line pump(int x, int z, Direction side, IO io) {
            rig.pump(at(x, 0, z), side, io);
            return this;
        }

        Line itemLink(int x, Direction side, String channel, IO io) {
            BlockPos pos = at(x, 0, 0);
            rig.last(() -> GtScene.activeItemLink(rig.level, rig.player(), pos, side, channel, io));
            return this;
        }

        /** Takes things out of what is west of it. */
        Line pipe(int x) {
            return pipe(x, 0);
        }

        Line pipe(int x, int z) {
            rig.pipe(at(x, 0, z), LineRig.ITEMS, Direction.WEST);
            return this;
        }

        Line plainPipe(int x, int z) {
            rig.pipe(at(x, 0, z), LineRig.ITEMS);
            return this;
        }

        Line fluidPipe(int x, int z, Direction from) {
            rig.pipe(at(x, 0, z), LineRig.FLUIDS, from);
            return this;
        }

        Line itemPipe(int x) {
            rig.gtPipe(at(x, 0, 0), false, Direction.WEST, Direction.EAST);
            return this;
        }

        Line gtFluidPipe(int x, int z) {
            rig.gtPipe(at(x, 0, z), true, Direction.NORTH, Direction.SOUTH);
            return this;
        }

        /** A Large Maceration Tower with a drawer in front of its input bus and a chest at the output, or with an ME bus. */
        Line tower(boolean network) {
            LineMultiblock tower = rig.multiblock(at(3, 5, 0), "large_maceration_tower", GTValues.MV, part -> network
                    && part instanceof ItemBusPartMachine bus && bus.getInventory().getHandlerIO() == IO.IN ? GTAEMachines.ITEM_IMPORT_BUS_ME
                    : null);
            return connect(tower, network ? null : BULK);
        }

        /** An Assembly Line whose optical data hatch leads nowhere. That stops recipes without research too. */
        Line assemblyLine() {
            LineMultiblock line = rig.multiblock(at(3, 5, 0), "assembly_line", GTValues.LuV, part -> part instanceof DataAccessHatchMachine
                    ? GTResearchMachines.DATA_HATCH_RECEIVER : null);
            culprit = line.controller;
            return connect(line, B);
        }

        /** Puts a chest at the output of a multiblock, and a drawer with {@code input} in front of it. */
        private Line connect(LineMultiblock multiblock, @Nullable Item input) {
            click = multiblock.controller;
            BlockPos out = at(9, 5, -4);
            rig.chest(out, null);
            rig.connect(LineRig.ITEMS, multiblock.items(IO.OUT), List.of(new LineRig.Face(out, Direction.SOUTH)));
            if (input != null) {
                BlockPos in = at(1, 5, -4);
                rig.drawer(in, new ItemStack(input, 2000));
                rig.connect(LineRig.ITEMS, List.of(new LineRig.Face(in, Direction.SOUTH)), multiblock.items(IO.IN));
            }
            rig.layPipes();
            return this;
        }
    }
}
