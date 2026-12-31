package net.blumonium.frequencylens.shots;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMaintenanceMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler;
import com.gregtechceu.gtceu.api.pattern.MultiblockShapeInfo;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.machines.GTMultiMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.mojang.logging.LogUtils;
import net.blumonium.frequencylens.FrequencyLens;
import net.blumonium.frequencylens.client.multiblock.MachineReportScreen;
import net.blumonium.frequencylens.client.multiblock.StructureHud;
import net.blumonium.frequencylens.client.multiblock.StructureState;
import net.blumonium.frequencylens.multiblock.MachineReport;
import net.blumonium.frequencylens.multiblock.MultiblockInspector;
import net.blumonium.frequencylens.multiblock.Multiblocks;
import net.blumonium.frequencylens.multiblock.StructureReport;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Consumer;

/** The Multiblock Lens part of the harness: a broken blast furnace, repaired step by step, then its recipes. */
final class MultiblockShots {
    private static final int LINE_LENS_SLOT = 4;
    private static final Logger LOG = LogUtils.getLogger();

    private final ShotDirector director;
    private final GeneratorShots generators;
    private final CleanroomShots cleanrooms;
    /** The blast furnace's lowest north-west corner; its controller is in the middle of the north side. */
    private BlockPos base;
    private BlockPos controller;
    /** A second blast furnace whose controller faces the wrong way. */
    private BlockPos turned;
    private BlockPos tower;

    MultiblockShots(ShotDirector director) {
        this.director = director;
        this.generators = new GeneratorShots(director);
        this.cleanrooms = new CleanroomShots(director);
    }

    BlockPos base() {
        return base;
    }

    void plan() {
        Minecraft mc = Minecraft.getInstance();
        director.step("multiblock: build", 500, this::build);
        director.step("multiblock: hold the lens", 500, () -> mc.player.getInventory().selected = 3);
        director.step("multiblock: stand in front", 3000, () -> standClose());
        director.waitForWorld();

        // ---- structure ----
        director.step("multiblock: click the controller", 1500, () -> click(controller));
        director.check("the lens finds exactly the 6 wrong blocks", 8000, () -> {
            StructureReport report = StructureState.visible();
            if (report == null) {
                return false;
            }
            Map<BlockPos, StructureReport.Kind> found = new HashMap<>();
            report.fixes().forEach(fix -> found.put(fix.pos(), fix.kind()));
            logOnce(report);
            return report.total() == 6 && found.equals(Map.of(
                    base.offset(0, 0, 0), StructureReport.Kind.MISSING,
                    base.offset(2, 3, 0), StructureReport.Kind.MISSING,
                    base.offset(0, 2, 0), StructureReport.Kind.MISSING,
                    base.offset(2, 1, 0), StructureReport.Kind.WRONG,
                    base.offset(1, 2, 0), StructureReport.Kind.RULE,
                    base.offset(1, 1, 1), StructureReport.Kind.NOT_EMPTY));
        });
        director.check("it also says the maintenance hatch is missing", 100, () -> StructureState.visible() != null
                && StructureState.visible().notes().stream().anyMatch(note -> note.getString().contains("Maintenance Hatch")));
        director.step("multiblock: step back", 300, () -> director.teleport(controller.offset(-3, 1, -5), -31.0F, 17.0F));
        director.step("multiblock: look at the wrong block", 500, () -> director.aimAt(Vec3.atCenterOf(base.offset(2, 1, 0))));
        director.check("looking at a highlighted block says what belongs there", 2000, () -> {
            List<Component> lines = StructureState.visible() == null ? List.of()
                    : StructureHud.describeLookedAt(mc, StructureState.visible(), 1);
            LOG.info("[shots] looked at: {}", text(lines));
            return text(lines).contains("Cupronickel Coil Block") && text(lines).contains("Dirt");
        });
        director.step("shot: incomplete multiblock", 1500, () -> director.shot("33_multiblock_incomplete.png"));
        director.step("multiblock: put the lens away", 300, () -> mc.player.getInventory().selected = 1);
        director.check("nothing shows without the lens in hand", 1000, () -> StructureState.visibleTargets().isEmpty());
        director.step("multiblock: take it out again", 300, () -> mc.player.getInventory().selected = 3);
        director.step("multiblock: fix all but the hatch", 300, () -> server(level -> {
            casing(level, 0, 0, 0);
            casing(level, 2, 3, 0);
            coil(level, 0, 2, 0);
            coil(level, 2, 1, 0);
            coil(level, 1, 2, 0);
            level.setBlock(base.offset(1, 1, 1), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }));
        director.check("fixed blocks drop off by themselves, and the places for the hatch show", 8000, () -> {
            StructureReport report = StructureState.visible();
            return report != null && report.total() == 0 && !report.options().isEmpty() && report.optionLabel() != null
                    && report.optionLabel().getString().equals("Maintenance Hatch");
        });
        director.step("shot: missing hatch", 1500, () -> director.shot("34_multiblock_missing_hatch.png"));
        director.step("multiblock: place the hatch", 300, () -> server(level ->
                machine(level, base.offset(2, 0, 2), GTMachines.MAINTENANCE_HATCH, Direction.EAST)));
        director.check("the highlights go away once it forms", 15000, () -> StructureState.visible() == null
                && director.actionBar().contains("formed"));

        director.step("multiblock: stand close", 300, this::standClose);

        // ---- recipes ----
        report("empty hatches", null, report -> report.recipes().isEmpty()
                && has(report.problems(), "Needs maintenance") && report.hint().getString().contains("nothing in the input"));
        report("a missing fluid", level -> {
            for (IMaintenanceMachine hatch : parts(level, IMaintenanceMachine.class)) {
                hatch.setMaintenanceProblems(IMaintenanceMachine.NO_PROBLEMS);
            }
            items(level, new ItemStack(Items.IRON_INGOT, 4));
            energy(level, Long.MAX_VALUE);
        }, report -> top(report, "Steel") && has(first(report), "Missing 200 mB Oxygen") && first(report).size() == 1);
        director.step("shot: missing fluid", 800, () -> director.shot("35_multiblock_missing_input.png"));
        report("too little fluid, a full output bus and no power", level -> {
            fluid(level, GTMaterials.Oxygen.getFluid(50));
            energy(level, 0);
            for (ItemBusPartMachine bus : parts(level, ItemBusPartMachine.class)) {
                if (bus.getInventory().getHandlerIO() == IO.OUT) {
                    fill(bus.getInventory(), new ItemStack(Items.COBBLESTONE, 64));
                }
            }
        }, report -> top(report, "Steel") && has(first(report), "Not enough Oxygen") && has(first(report), "No room in the output buses")
                && has(first(report), "Not enough energy"));
        director.step("shot: several problems", 800, () -> director.shot("36_multiblock_several_problems.png"));
        director.step("multiblock: hover a slot", 300, () -> director.hover(screenPoint(20, 70)));
        director.step("shot: slot tooltip", 800, () -> director.shot("36b_multiblock_slot_tooltip.png"));
        report("coils and voltage too low", level -> {
            for (ItemBusPartMachine bus : parts(level, ItemBusPartMachine.class)) {
                fill(bus.getInventory(), ItemStack.EMPTY);
            }
            items(level, com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper.get(
                    com.gregtechceu.gtceu.api.data.tag.TagPrefix.dust, GTMaterials.Tungsten, 1));
        }, report -> has(first(report), "Too cold") && has(first(report), "power; the energy hatches allow"));
        director.step("shot: coils and voltage", 800, () -> director.shot("37_multiblock_coils_voltage.png"));
        report("only a programmed circuit missing", level -> items(level, com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper.get(
                com.gregtechceu.gtceu.api.data.tag.TagPrefix.dust, GTMaterials.Aluminium, 1)),
                report -> !report.recipes().isEmpty());
        director.step("multiblock: next recipe", 300, () -> director.clickAt(((MachineReportScreen) mc.screen).pageButtonCenter(true)));
        director.check("the arrow button shows the next recipe", 1000, () -> ((MachineReportScreen) mc.screen).shownRecipe() == 1);
        director.step("multiblock: turned off", 300, () -> server(level -> {
            WorkableMultiblockMachine machine = (WorkableMultiblockMachine) MetaMachine.getMachine(level, controller);
            machine.getRecipeLogic().setWorkingEnabled(false);
        }));
        report("the machine is turned off", null, report -> has(report.problems(), "Turned off"));
        // The hatch holds about two seconds of power, and less when the server is catching up on ticks.
        boolean[] powered = {false};
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ServerTickEvent event) -> {
            if (powered[0]) {
                energy(event.getServer().overworld(), Long.MAX_VALUE);
            }
        });
        director.step("multiblock: give it everything", 300, () -> server(level -> {
            powered[0] = true;
            items(level, new ItemStack(Items.IRON_INGOT, 4));
            fluid(level, GTMaterials.Oxygen.getFluid(8000));
            energy(level, Long.MAX_VALUE);
            WorkableMultiblockMachine machine = (WorkableMultiblockMachine) MetaMachine.getMachine(level, controller);
            machine.getRecipeLogic().setWorkingEnabled(true);
        }));
        director.step("multiblock: close the screen", 200, () -> mc.setScreen(null));
        director.step("multiblock: click the running machine", 2000, () -> click(controller));
        director.step("multiblock: log the answer", 400, () -> {
            LOG.info("[shots] running machine: action bar '{}', screen {}", director.actionBar(), mc.screen);
            if (mc.screen instanceof MachineReportScreen screen) {
                log(screen.report());
            }
            server(level -> {
                var logic = ((WorkableMultiblockMachine) MetaMachine.getMachine(level, controller)).getRecipeLogic();
                long stored = parts(level, EnergyHatchPartMachine.class).stream()
                        .mapToLong(hatch -> hatch.energyContainer.getEnergyStored()).sum();
                LOG.info("[shots] running machine: status {} progress {} of {} with {} EU", logic.getStatus(),
                        logic.getProgress(), logic.getMaxProgress(), stored);
            });
        });
        director.check("a running machine opens a live screen", 5000, () -> mc.screen instanceof MachineReportScreen screen
                && screen.isLive());
        director.step("close the live screen", 300, () -> mc.setScreen(null));
        director.step("multiblock: cut the power", 300, () -> server(level -> {
            powered[0] = false;
            energy(level, 0);
        }));
        director.step("multiblock: click the waiting machine", 6000, () -> click(controller));
        director.step("multiblock: log it", 1500, () -> log(((MachineReportScreen) mc.screen).report()));
        director.check("a machine that ran out of power partway says so", 5000, () -> mc.screen instanceof MachineReportScreen screen
                && has(first(screen.report()), "Not enough energy")
                && !has(first(screen.report()), "Missing"));
        director.step("shot: paused", 800, () -> director.shot("38_multiblock_paused.png"));
        director.step("multiblock: close", 200, () -> mc.setScreen(null));

        // ---- other structures ----
        director.step("multiblock: go to the furnace facing the wrong way", 300, () ->
                director.teleport(turned.offset(0, 0, -4), 0.0F, 10.0F));
        director.step("multiblock: click it", 1500, () -> click(turned));
        director.check("a controller facing the wrong way is the only thing to fix", 8000, () -> {
            StructureReport report = StructureState.visible();
            logOnce(report);
            return report != null && report.total() == 1 && report.fixes().get(0).pos().equals(turned)
                    && text(report.reasons()).contains("south");
        });
        director.step("multiblock: go to the tower", 300, () -> director.teleport(tower.offset(-1, 0, -3), 0.0F, 5.0F));
        director.step("multiblock: click it", 1500, () -> click(tower));
        director.step("multiblock: step back", 500, () -> director.teleport(tower.offset(-3, 2, -6), -27.0F, 8.0F));
        director.check("a half-built distillation tower is measured at the height it is being built to", 8000, () -> {
            StructureReport report = StructureState.visible();
            logOnce(report);
            return report != null && report.total() == 2;
        });
        director.step("shot: tower", 1500, () -> director.shot("39_multiblock_tower.png"));
        director.step("multiblock: clear the highlights", 300, () -> {
            mc.player.setShiftKeyDown(true);
            mc.player.connection.send(new net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket(mc.player,
                    net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action.PRESS_SHIFT_KEY));
            mc.gameMode.useItem(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND);
            mc.player.connection.send(new net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket(mc.player,
                    net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action.RELEASE_SHIFT_KEY));
        });
        director.check("sneak + right-click clears the highlights", 5000, () -> StructureState.visible() == null);

        director.check("the crafting recipe is loaded, and every ingredient exists", 2000, () ->
                mc.level.getRecipeManager().byKey(new net.minecraft.resources.ResourceLocation("frequencylens", "multiblock_lens"))
                        .filter(recipe -> recipe.getIngredients().stream()
                                .filter(ingredient -> ingredient != net.minecraft.world.item.crafting.Ingredient.EMPTY)
                                .allMatch(ingredient -> java.util.Arrays.stream(ingredient.getItems())
                                        .anyMatch(stack -> !stack.is(Items.BARRIER)))).isPresent());
        cleanrooms.plan(this);
        audit();
    }

    /** Only the checks of single machines and hatches. */
    void planAudit() {
        director.step("multiblock: build", 500, this::build);
        director.waitForWorld();
        audit();
    }

    void planBottleneck() {
        director.step("multiblock: build", 500, this::build);
        director.waitForWorld();
        new BottleneckShots(director).plan(this);
    }

    void planLine() {
        director.step("multiblock: build", 500, this::build);
        director.waitForWorld();
        new LineShots(director).plan(this);
    }

    void planPlatline() {
        director.step("multiblock: build", 500, this::build);
        director.waitForWorld();
        new PlatlineShots(director).plan(this);
    }

    void planBigLine() {
        director.step("multiblock: build", 500, this::build);
        director.waitForWorld();
        new BigLineShots(director).plan(this);
    }

    void planVoidLine() {
        director.step("multiblock: build", 500, this::build);
        director.waitForWorld();
        new VoidLineShots(director).plan(this);
    }

    private void audit() {
        generators.plan(this);
        director.step("multiblock: sweep every multiblock", 500, () -> server(this::sweep));
        new LiveShots(director).plan(this);
        new BottleneckShots(director).plan(this);
        new LineShots(director).plan(this);
        new PlatlineShots(director).plan(this);
        new BigLineShots(director).plan(this);
    }

    /** Clicks the machine once {@code change} has been made, and checks the report that opens. */
    private void report(String name, Consumer<ServerLevel> change, java.util.function.Predicate<MachineReport> expected) {
        Minecraft mc = Minecraft.getInstance();
        director.step("report: close the screen", 200, () -> mc.setScreen(null));
        if (change != null) {
            director.step("report: set up " + name, 300, () -> server(change));
        }
        director.step("report: click", 1500, () -> click(controller));
        boolean[] logged = {false};
        director.check("report on " + name, 8000, () -> {
            if (!(mc.screen instanceof MachineReportScreen screen)) {
                return false;
            }
            if (!logged[0]) {
                logged[0] = log(screen.report());
            }
            return expected.test(screen.report());
        });
    }

    /** Within reach of the controller. */
    private void standClose() {
        director.teleport(controller.offset(-1, 0, -3), -15.0F, 10.0F);
    }

    // ---- building --------------------------------------------------------------------------------

    private void build() {
        server(level -> {
            BlockPos near = director.anchor().offset(-60, 0, -40);
            int top = 0;
            for (int x = -8; x <= 24; x++) {
                for (int z = -10; z <= 8; z++) {
                    top = Math.max(top, director.surface(level, near.getX() + x, near.getZ() + z).getY());
                }
            }
            base = new BlockPos(near.getX(), top, near.getZ());
            for (int x = -8; x <= 24; x++) {
                for (int z = -10; z <= 8; z++) {
                    level.setBlock(base.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState(), Block.UPDATE_ALL);
                }
            }
            controller = base.offset(1, 0, 0);
            furnace(level);
            // What is wrong with it: three gaps, a block in the way, dirt for a coil, and a better coil among the rest.
            for (BlockPos gap : List.of(base, base.offset(2, 3, 0), base.offset(0, 2, 0))) {
                level.setBlock(gap, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
            level.setBlock(base.offset(1, 1, 1), Blocks.COBBLESTONE.defaultBlockState(), Block.UPDATE_ALL);
            level.setBlock(base.offset(2, 1, 0), Blocks.DIRT.defaultBlockState(), Block.UPDATE_ALL);
            level.setBlock(base.offset(1, 2, 0), GTBlocks.COIL_KANTHAL.getDefaultState(), Block.UPDATE_ALL);

            // The same furnace again, whole, but with its controller turned round.
            BlockPos first = base;
            base = first.offset(9, 0, -2);
            turned = base.offset(1, 0, 0);
            furnace(level);
            machine(level, base.offset(2, 0, 2), GTMachines.MAINTENANCE_HATCH, Direction.EAST);
            // Its controller belongs on the south side, facing out; there it faces into the furnace instead.
            machine(level, turned, GTMachines.ENERGY_INPUT_HATCH[1], Direction.NORTH);
            turned = base.offset(1, 0, 2);
            machine(level, turned, GTMultiMachines.ELECTRIC_BLAST_FURNACE, Direction.NORTH);
            base = first;

            buildTower(level, first.offset(18, 0, 0));
            ServerPlayer player = level.getServer().getPlayerList().getPlayers().get(0);
            player.getInventory().setItem(3, new ItemStack(FrequencyLens.MULTIBLOCK_LENS.get()));
        });
    }

    /** A whole blast furnace at {@link #base}, less its maintenance hatch. */
    private void furnace(ServerLevel level) {
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                casing(level, x, 0, z);
                casing(level, x, 3, z);
                if (x != 1 || z != 1) {
                    coil(level, x, 1, z);
                    coil(level, x, 2, z);
                }
            }
        }
        machine(level, base.offset(1, 3, 1), GTMachines.MUFFLER_HATCH[1], Direction.UP);
        machine(level, base.offset(0, 0, 1), GTMachines.ITEM_IMPORT_BUS[1], Direction.WEST);
        machine(level, base.offset(0, 0, 2), GTMachines.FLUID_IMPORT_HATCH[1], Direction.WEST);
        machine(level, base.offset(2, 0, 1), GTMachines.ITEM_EXPORT_BUS[1], Direction.EAST);
        machine(level, base.offset(1, 0, 2), GTMachines.ENERGY_INPUT_HATCH[2], Direction.SOUTH);
        machine(level, base.offset(1, 0, 0), GTMultiMachines.ELECTRIC_BLAST_FURNACE, Direction.NORTH);
    }

    /** Five of a distillation tower's layers, with two casings missing. */
    private void buildTower(ServerLevel level, BlockPos corner) {
        tower = corner.offset(1, 0, 0);
        for (int y = 0; y < 5; y++) {
            for (int x = 0; x < 3; x++) {
                for (int z = 0; z < 3; z++) {
                    if (x != 1 || z != 1 || y == 0 || y == 4) {
                        level.setBlock(corner.offset(x, y, z), GTBlocks.CASING_STAINLESS_CLEAN.getDefaultState(), Block.UPDATE_ALL);
                    }
                }
            }
            if (y > 0) {
                machine(level, corner.offset(1, y, 0), GTMachines.FLUID_EXPORT_HATCH[1], Direction.NORTH);
            }
        }
        machine(level, corner.offset(0, 0, 1), GTMachines.FLUID_IMPORT_HATCH[1], Direction.WEST);
        machine(level, corner.offset(2, 0, 1), GTMachines.ENERGY_INPUT_HATCH[2], Direction.EAST);
        machine(level, corner.offset(1, 0, 2), GTMachines.MAINTENANCE_HATCH, Direction.SOUTH);
        machine(level, tower, GTMultiMachines.DISTILLATION_TOWER, Direction.NORTH);
        level.setBlock(corner.offset(0, 2, 0), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(corner.offset(2, 4, 0), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
    }

    private void casing(ServerLevel level, int x, int y, int z) {
        level.setBlock(base.offset(x, y, z), GTBlocks.CASING_INVAR_HEATPROOF.getDefaultState(), Block.UPDATE_ALL);
    }

    private void coil(ServerLevel level, int x, int y, int z) {
        level.setBlock(base.offset(x, y, z), GTBlocks.COIL_CUPRONICKEL.getDefaultState(), Block.UPDATE_ALL);
    }

    static void machine(ServerLevel level, BlockPos pos, MachineDefinition definition, Direction front) {
        level.setBlock(pos, ShotDirector.facing(definition.defaultBlockState(), front), Block.UPDATE_ALL);
    }

    // ---- the furnace's hatches -------------------------------------------------------------------

    private <T> List<T> parts(ServerLevel level, Class<T> type) {
        List<T> parts = new ArrayList<>();
        ((IMultiController) MetaMachine.getMachine(level, controller)).getParts().forEach(part -> {
            if (type.isInstance(part)) {
                parts.add(type.cast(part));
            }
        });
        return parts;
    }

    private void items(ServerLevel level, ItemStack stack) {
        for (ItemBusPartMachine bus : parts(level, ItemBusPartMachine.class)) {
            if (bus.getInventory().getHandlerIO() == IO.IN) {
                for (int slot = 1; slot < bus.getInventory().getSlots(); slot++) {
                    bus.getInventory().setStackInSlot(slot, ItemStack.EMPTY);
                }
                bus.getInventory().setStackInSlot(0, stack);
            }
        }
    }

    private static void fill(NotifiableItemStackHandler inventory, ItemStack stack) {
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            inventory.setStackInSlot(slot, stack.copy());
        }
    }

    private void fluid(ServerLevel level, FluidStack fluid) {
        for (FluidHatchPartMachine hatch : parts(level, FluidHatchPartMachine.class)) {
            hatch.tank.drainInternal(Integer.MAX_VALUE, IFluidHandler.FluidAction.EXECUTE);
            hatch.tank.fillInternal(fluid, IFluidHandler.FluidAction.EXECUTE);
        }
    }

    private void energy(ServerLevel level, long amount) {
        for (EnergyHatchPartMachine hatch : parts(level, EnergyHatchPartMachine.class)) {
            hatch.energyContainer.setEnergyStored(Math.min(amount, hatch.energyContainer.getEnergyCapacity()));
        }
    }

    /** By reflection: GregTech 1.7.1 and 1.7.2 return a class of the same name from different LDLib packages. */
    static BlockState[][][] states(MultiblockShapeInfo shape) {
        try {
            Object[][][] infos = (Object[][][]) MultiblockShapeInfo.class.getMethod("getBlocks").invoke(shape);
            BlockState[][][] states = new BlockState[infos.length][][];
            for (int x = 0; x < infos.length; x++) {
                states[x] = new BlockState[infos[x].length][];
                for (int y = 0; y < infos[x].length; y++) {
                    states[x][y] = new BlockState[infos[x][y].length];
                    for (int z = 0; z < infos[x][y].length; z++) {
                        Object info = infos[x][y][z];
                        states[x][y][z] = info == null ? null
                                : (BlockState) info.getClass().getMethod("getBlockState").invoke(info);
                    }
                }
            }
            return states;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- every multiblock --------------------------------------------------------------------------

    /**
     * Builds the preview of every multiblock in turn and compares the lens with GregTech's own check: both must
     * call it whole, and after breaking a random block the lens must report that block whenever GregTech rejects it.
     */
    private void sweep(ServerLevel level) {
        MultiblockInspector inspector = Multiblocks.inspector();
        ServerPlayer player = level.getServer().getPlayerList().getPlayers().get(0);
        BlockPos corner = new BlockPos(base.getX(), 200, base.getZ());
        Random random = new Random(7);
        AuditShots audit = new AuditShots();
        int machines = 0;
        int broken = 0;
        int skipped = 0;
        List<String> failures = new ArrayList<>();
        long recipes = 0;
        long slowest = 0;
        String slowestName = "";
        for (MachineDefinition definition : GTRegistries.MACHINES) {
            if (!(definition instanceof MultiblockMachineDefinition multiblock)) {
                continue;
            }
            String id = definition.getId().getPath();
            List<MultiblockShapeInfo> shapes;
            try {
                shapes = multiblock.getMatchingShapes();
            } catch (RuntimeException e) {
                LOG.warn("[shots] sweep: no preview for {}", id, e);
                skipped++;
                continue;
            }
            if (shapes.isEmpty()) {
                LOG.info("[shots] sweep: no preview for {}", id);
                skipped++;
                continue;
            }
            Map<BlockPos, BlockState> blocks = new HashMap<>();
            BlockPos at = null;
            BlockState[][][] shape = states(shapes.get(shapes.size() - 1));
            for (int x = 0; x < shape.length; x++) {
                for (int y = 0; y < shape[x].length; y++) {
                    for (int z = 0; z < shape[x][y].length; z++) {
                        BlockState state = shape[x][y][z];
                        if (state == null || state.isAir()) {
                            continue;
                        }
                        BlockPos pos = corner.offset(x, y, z);
                        blocks.put(pos, state);
                        if (state.is(definition.getBlock())) {
                            at = pos;
                        }
                    }
                }
            }
            if (at == null || corner.getY() + 60 > level.getMaxBuildHeight()) {
                skipped++;
                continue;
            }
            blocks.forEach((pos, state) -> level.setBlock(pos, state, Block.UPDATE_CLIENTS));
            try {
                IMultiController machine = (IMultiController) ((IMachineBlockEntity) level.getBlockEntity(at)).getMetaMachine();
                boolean whole = machine.checkPatternWithLock();
                inspector.inspectStructure(level, at, player);
                long start = System.nanoTime();
                StructureReport report = inspector.inspectStructure(level, at, player);
                long micros = (System.nanoTime() - start) / 1000;
                if (micros > slowest) {
                    slowest = micros;
                    slowestName = id + " (" + blocks.size() + " blocks)";
                }
                if (report == null) {
                    LOG.info("[shots] sweep: {} formed already", id);
                    skipped++;
                    continue;
                }
                machines++;
                boolean clean = report.total() == 0 && report.options().isEmpty() && report.notes().stream()
                        .allMatch(note -> note.getString().contains("Every block is right"));
                if (clean != whole) {
                    failures.add(id + " whole=" + whole + " lens says " + describe(report));
                }
                if (!whole) {
                    LOG.info("[shots] sweep: GregTech rejects the preview of {}: {}; lens: {}", id,
                            machine.getMultiblockState().error == null ? null
                                    : machine.getMultiblockState().error.getErrorInfo().getString(), describe(report));
                    continue;
                }
                recipes = Math.max(recipes, recipeSweep(level, inspector, player, machine, at, id));
                failures.addAll(audit.check(level, inspector, player, machine, blocks));
                List<BlockPos> spots = new ArrayList<>(blocks.keySet());
                spots.remove(at);
                spots.sort(null);
                for (int i = 0; i < 6 && !spots.isEmpty(); i++) {
                    BlockPos spot = spots.get(random.nextInt(spots.size()));
                    level.setBlock(spot, (i % 2 == 0 ? Blocks.AIR : Blocks.DIRT).defaultBlockState(), Block.UPDATE_CLIENTS);
                    boolean accepted = machine.checkPatternWithLock();
                    report = inspector.inspectStructure(level, at, player);
                    broken++;
                    Set<BlockPos> found = new HashSet<>();
                    report.fixes().forEach(fix -> found.add(fix.pos()));
                    // These two measure the world to work out their shape, so a gap changes the shape itself.
                    boolean measured = id.equals("central_monitor") || id.equals("cleanroom");
                    boolean right = accepted ? report.total() == 0
                            : measured ? report.total() > 0 || !report.notes().isEmpty()
                            : found.contains(spot) && report.total() <= 2;
                    if (!right) {
                        failures.add(id + " broken at " + spot.subtract(corner).toShortString() + " accepted=" + accepted
                                + " lens says " + describe(report));
                    }
                    level.setBlock(spot, blocks.get(spot), Block.UPDATE_CLIENTS);
                }
            } catch (RuntimeException e) {
                LOG.error("[shots] sweep: {} failed", id, e);
                failures.add(id + " " + e);
            } finally {
                blocks.keySet().forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS));
            }
        }
        failures.forEach(failure -> LOG.info("[shots] sweep mismatch: {}", failure));
        LOG.info("[shots] sweep: {} multiblocks, {} broken variants, {} skipped, slowest check {} us for {}", machines, broken,
                skipped, slowest, slowestName);
        LOG.info("[shots] sweep: slowest recipe search {} us", recipes);
        audit.finish();
        director.verify("the lens agrees with GregTech on every multiblock, whole and broken (" + machines + " machines, "
                + broken + " breaks)", failures.isEmpty() && machines > 20);
    }

    /** Forms a machine, puts a few common things in its hatches and asks the lens about it; returns how long that took. */
    private static long recipeSweep(ServerLevel level, MultiblockInspector inspector, ServerPlayer player,
                                    IMultiController controller, BlockPos at, String id) {
        controller.onStructureFormed();
        try {
            ItemStack[] stacks = {new ItemStack(Items.IRON_INGOT, 8), new ItemStack(Items.REDSTONE, 8),
                    new ItemStack(Items.COPPER_INGOT, 8), new ItemStack(Items.GLASS, 8), new ItemStack(Items.COAL, 8)};
            int next = 0;
            for (var part : controller.getParts()) {
                if (part instanceof ItemBusPartMachine bus && bus.getInventory().getHandlerIO() == IO.IN) {
                    for (int slot = 0; slot < bus.getInventory().getSlots(); slot++) {
                        bus.getInventory().setStackInSlot(slot, stacks[next++ % stacks.length].copy());
                    }
                } else if (part instanceof FluidHatchPartMachine hatch && hatch.tank.getHandlerIO() == IO.IN) {
                    hatch.tank.fillInternal(new FluidStack(net.minecraft.world.level.material.Fluids.WATER, 4000),
                            IFluidHandler.FluidAction.EXECUTE);
                }
            }
            inspector.inspectMachine(level, at, player);
            long start = System.nanoTime();
            MultiblockInspector.MachineResult result = inspector.inspectMachine(level, at, player);
            long micros = (System.nanoTime() - start) / 1000;
            MachineReport report = result.report();
            LOG.info("[shots] sweep recipes: {} {} us: {}", id, micros, report == null
                    ? result.message() == null ? null : result.message().getString()
                    : report.status().getString() + " " + report.problems().stream().map(p -> p.text().getString()).toList()
                            + report.recipes().stream().limit(2).map(r -> r.title().getString() + " "
                            + r.problems().stream().map(p -> p.text().getString()).toList()).toList()
                            + report.hint().getString());
            return micros;
        } finally {
            controller.onStructureInvalid();
        }
    }

    // ---- helpers ---------------------------------------------------------------------------------

    /** In a slot of its own, as the other lenses are still needed. */
    static void holdLineLens() {
        server(level -> level.getServer().getPlayerList().getPlayers().get(0).getInventory()
                .setItem(LINE_LENS_SLOT, new ItemStack(FrequencyLens.LINE_LENS.get())));
        Minecraft.getInstance().player.getInventory().selected = LINE_LENS_SLOT;
    }

    static void server(Consumer<ServerLevel> action) {
        var server = Minecraft.getInstance().getSingleplayerServer();
        server.executeBlocking(() -> action.accept(server.overworld()));
    }

    static void click(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        var hit = new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(pos).add(0, 0, -0.5), Direction.NORTH, pos, false);
        LOG.info("[shots] multiblock lens on {}: {}", pos,
                mc.gameMode.useItemOn(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND, hit));
    }

    private static int[] screenPoint(int x, int y) {
        Minecraft mc = Minecraft.getInstance();
        return new int[] {(mc.getWindow().getGuiScaledWidth() - 232) / 2 + x,
                Math.max(4, (mc.getWindow().getGuiScaledHeight() - 220) / 2) + y};
    }

    static List<MachineReport.Problem> first(MachineReport report) {
        return report.recipes().isEmpty() ? List.of() : report.recipes().get(0).problems();
    }

    private static boolean top(MachineReport report, String name) {
        return !report.recipes().isEmpty() && report.recipes().get(0).title().getString().contains(name);
    }

    static boolean has(List<MachineReport.Problem> problems, String text) {
        return problems.stream().anyMatch(problem -> problem.text().getString().contains(text));
    }

    static String text(List<Component> lines) {
        return String.join(" | ", lines.stream().map(Component::getString).toList());
    }

    private String lastLogged = "";

    private void logOnce(StructureReport report) {
        String text = report == null ? "none" : describe(report);
        if (!text.equals(lastLogged)) {
            lastLogged = text;
            LOG.info("[shots] structure report: {}", text);
        }
    }

    static String describe(StructureReport report) {
        List<String> fixes = new ArrayList<>();
        for (StructureReport.Fix fix : report.fixes()) {
            if (fixes.size() == 8) {
                fixes.add("...");
                break;
            }
            StructureReport.Expected expected = report.expected(fix);
            Component reason = report.reason(fix);
            fixes.add(fix.pos().subtract(report.controller()).toShortString() + " " + fix.kind()
                    + (expected == null ? "" : " -> " + expected.label().getString())
                    + (reason == null ? "" : " (" + reason.getString() + ")"));
        }
        return report.name().getString() + " total " + report.total() + " " + fixes + " options " + report.options().size()
                + " notes [" + text(report.notes()) + "]";
    }

    static boolean log(MachineReport report) {
        LOG.info("[shots] report: {} / {} / hint '{}'", report.name().getString(), report.status().getString(),
                report.hint().getString());
        report.problems().forEach(problem -> LOG.info("[shots]   machine: {}", problem.text().getString()));
        report.limits().forEach(limit -> LOG.info("[shots]   allows: {} {} ({})", limit.label().getString(),
                limit.value().getString(), limit.state()));
        for (MachineReport.RecipeMatch recipe : report.recipes()) {
            LOG.info("[shots]   recipe: {} ({}) {}", recipe.title().getString(), recipe.details().getString(),
                    recipe.problems().stream().map(problem -> problem.text().getString()).toList());
        }
        return true;
    }
}
