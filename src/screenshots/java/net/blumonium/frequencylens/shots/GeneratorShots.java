package net.blumonium.frequencylens.shots;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMaintenanceMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.machines.GTMultiMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.generator.LargeCombustionEngineMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.mojang.logging.LogUtils;
import net.blumonium.frequencylens.client.multiblock.MachineReportScreen;
import net.blumonium.frequencylens.multiblock.MachineReport;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** A combustion engine with its dynamo hatch full and empty. */
final class GeneratorShots {
    private static final Logger LOG = LogUtils.getLogger();

    private final ShotDirector director;
    /** The engine's lowest north-west corner; its controller is in the middle of the north side. */
    private BlockPos corner;
    private BlockPos controller;

    private volatile boolean outOfLubricant;

    GeneratorShots(ShotDirector director) {
        this.director = director;
    }

    void plan(MultiblockShots shots) {
        Minecraft mc = Minecraft.getInstance();
        director.step("generator: build", 500, () -> MultiblockShots.server(level -> build(level, shots.base().offset(0, 40, 0))));
        director.step("generator: hold the lens", 300, () -> mc.player.getInventory().selected = 3);
        director.step("generator: go there", 1500, () -> director.teleport(controller.offset(-1, -1, -3), -15.0F, 10.0F));
        report("a generator with a full dynamo hatch, no fuel and no lubricant", level -> {
            for (var part : machine(level).getParts()) {
                if (part instanceof IMaintenanceMachine hatch) {
                    hatch.setMaintenanceProblems(IMaintenanceMachine.NO_PROBLEMS);
                }
            }
            stored(level, Long.MAX_VALUE);
        }, 1000, report -> report.problems().size() == 2 && dynamoFull(report) && noLubricant(report));
        report("a fuelled generator that a full dynamo hatch keeps from starting", level -> fuel(level), 3000,
                report -> report.problems().size() == 1 && dynamoFull(report) && report.recipes().size() == 1
                        && report.recipes().get(0).problems().isEmpty());
        director.step("shot: full dynamo hatch", 800, () -> director.shot("40_multiblock_dynamo_full.png"));
        director.step("generator: close the screen", 200, () -> mc.setScreen(null));
        director.step("generator: empty the dynamo hatch", 1500, () -> MultiblockShots.server(level -> stored(level, 0)));
        director.step("generator: click", 1000, () -> MultiblockShots.click(controller));
        director.check("a generator with room in its dynamo hatch runs", 5000, () -> mc.screen instanceof MachineReportScreen screen
                && screen.isLive());
        director.step("close the live screen", 300, () -> mc.setScreen(null));
        report("a generator stopped partway by a full dynamo hatch", level -> stored(level, Long.MAX_VALUE), 1500,
                report -> dynamoFull(report) && !MultiblockShots.has(MultiblockShots.first(report), "Missing"));
        report("a generator whose dynamo hatch has room, but not for a whole tick", level -> stored(level, -100), 1500,
                GeneratorShots::dynamoFull);
        director.step("generator: close the screen", 200, () -> mc.setScreen(null));
        director.step("generator: let it run again", 2000, () -> MultiblockShots.server(level -> stored(level, 0)));
        // A run only takes 0.8 s, so the click has to follow right after one starts.
        director.waitUntil("generator: run out of lubricant", 0, () -> {
            MultiblockShots.server(this::runOutOfLubricant);
            return outOfLubricant;
        });
        click("a running generator that is out of lubricant", 0,
                report -> report.status().getString().startsWith("Running") && noLubricant(report));
        report("a generator that stopped without lubricant", level -> stored(level, 0), 5000,
                report -> report.status().getString().startsWith("Idle") && noLubricant(report)
                        && MultiblockShots.first(report).isEmpty());
        director.step("shot: no lubricant", 800, () -> director.shot("43_multiblock_no_lubricant.png"));
        report("a generator with lubricant and a blocked intake", level -> {
            tanks(level, GTMaterials.Lubricant.getFluid(8000), GTMaterials.Diesel.getFluid(8000));
            level.setBlock(controller.offset(1, 1, -1), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        }, 5000, report -> !noLubricant(report) && MultiblockShots.has(report.problems(), "air intakes are blocked"));
        director.step("generator: close the screen", 200, () -> mc.setScreen(null));
        director.step("generator: clear the intake", 3000, () -> MultiblockShots.server(level ->
                level.setBlock(controller.offset(1, 1, -1), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL)));
        director.step("generator: click", 1000, () -> MultiblockShots.click(controller));
        director.check("a generator with lubricant and clear intakes runs", 5000, () -> mc.screen instanceof MachineReportScreen screen
                && screen.isLive());
        director.step("close the live screen", 300, () -> mc.setScreen(null));
        director.step("generator: remove", 200, () -> MultiblockShots.server(this::clear));
    }

    private static boolean noLubricant(MachineReport report) {
        return MultiblockShots.has(report.problems(), "No lubricant");
    }

    private static boolean dynamoFull(MachineReport report) {
        return report.status().getString().equals("Stopped: the dynamo hatch is full")
                && MultiblockShots.has(report.problems(), "The dynamo hatch is full") && !report.problems().get(0).icon().isEmpty();
    }

    private void runOutOfLubricant(ServerLevel level) {
        RecipeLogic logic = ((WorkableMultiblockMachine) machine(level)).getRecipeLogic();
        if (outOfLubricant || !logic.isWorking() || logic.getProgress() > 1) {
            return;
        }
        tanks(level, GTMaterials.Diesel.getFluid(8000), GTMaterials.Diesel.getFluid(8000));
        try {
            // The engine looks for lubricant every 72 ticks: not during this run.
            Field timer = LargeCombustionEngineMachine.class.getDeclaredField("runningTimer");
            timer.setAccessible(true);
            timer.setInt(machine(level), 1);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        outOfLubricant = true;
    }

    private void report(String name, Consumer<ServerLevel> change, long wait, Predicate<MachineReport> expected) {
        Minecraft mc = Minecraft.getInstance();
        director.step("generator: close the screen", 200, () -> mc.setScreen(null));
        director.step("generator: set up " + name, 300, () -> MultiblockShots.server(change));
        click(name, wait, expected);
    }

    private void click(String name, long wait, Predicate<MachineReport> expected) {
        Minecraft mc = Minecraft.getInstance();
        director.step("generator: click", wait, () -> MultiblockShots.click(controller));
        boolean[] logged = {false};
        director.check("report on " + name, 8000, () -> {
            if (!(mc.screen instanceof MachineReportScreen screen)) {
                return false;
            }
            if (!logged[0]) {
                logged[0] = MultiblockShots.log(screen.report());
                MultiblockShots.server(level -> LOG.info("[shots] generator is {}",
                        ((WorkableMultiblockMachine) machine(level)).getRecipeLogic().getStatus()));
            }
            return expected.test(screen.report());
        });
    }

    // ---- building --------------------------------------------------------------------------------

    private void build(ServerLevel level, BlockPos at) {
        corner = at;
        controller = corner.offset(1, 1, 0);
        for (int x = -4; x <= 6; x++) {
            for (int z = -6; z <= 6; z++) {
                level.setBlock(corner.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState(), Block.UPDATE_ALL);
            }
        }
        BlockState casing = GTBlocks.CASING_TITANIUM_STABLE.getDefaultState();
        for (int x = 0; x < 3; x++) {
            for (int y = 0; y < 3; y++) {
                for (int z = 0; z < 4; z++) {
                    boolean middle = x == 1 && y == 1;
                    level.setBlock(corner.offset(x, y, z), z == 0 ? GTBlocks.CASING_ENGINE_INTAKE.getDefaultState()
                            : middle && z < 3 ? GTBlocks.CASING_TITANIUM_GEARBOX.getDefaultState() : casing, Block.UPDATE_ALL);
                }
            }
        }
        MultiblockShots.machine(level, corner.offset(1, 1, 3), GTMachines.ENERGY_OUTPUT_HATCH[GTValues.EV], Direction.SOUTH);
        MultiblockShots.machine(level, corner.offset(0, 1, 1), GTMachines.FLUID_IMPORT_HATCH[GTValues.EV], Direction.WEST);
        MultiblockShots.machine(level, corner.offset(0, 1, 2), GTMachines.FLUID_IMPORT_HATCH[GTValues.EV], Direction.WEST);
        MultiblockShots.machine(level, corner.offset(2, 1, 1), GTMachines.MAINTENANCE_HATCH, Direction.EAST);
        MultiblockShots.machine(level, corner.offset(1, 2, 1), GTMachines.MUFFLER_HATCH[GTValues.EV], Direction.UP);
        MultiblockShots.machine(level, controller, GTMultiMachines.LARGE_COMBUSTION_ENGINE, Direction.NORTH);
    }

    private void clear(ServerLevel level) {
        for (BlockPos pos : BlockPos.betweenClosed(corner.offset(-4, -1, -6), corner.offset(6, 3, 6))) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private IMultiController machine(ServerLevel level) {
        return (IMultiController) MetaMachine.getMachine(level, controller);
    }

    /** @param amount what the dynamo hatch holds; when negative, that much less than it can */
    private void stored(ServerLevel level, long amount) {
        for (var part : machine(level).getParts()) {
            if (part instanceof EnergyHatchPartMachine hatch) {
                long capacity = hatch.energyContainer.getEnergyCapacity();
                hatch.energyContainer.setEnergyStored(amount < 0 ? capacity + amount : Math.min(amount, capacity));
            }
        }
    }

    /** Empties the fluid hatches and puts these in. */
    private void tanks(ServerLevel level, FluidStack first, FluidStack second) {
        FluidStack next = first;
        for (var part : machine(level).getParts()) {
            if (part instanceof FluidHatchPartMachine hatch) {
                hatch.tank.drainInternal(Integer.MAX_VALUE, IFluidHandler.FluidAction.EXECUTE);
                hatch.tank.fillInternal(next, IFluidHandler.FluidAction.EXECUTE);
                next = second;
            }
        }
    }

    private void fuel(ServerLevel level) {
        FluidStack next = GTMaterials.Lubricant.getFluid(8000);
        for (var part : machine(level).getParts()) {
            if (part instanceof FluidHatchPartMachine hatch) {
                hatch.tank.fillInternal(next, IFluidHandler.FluidAction.EXECUTE);
                next = GTMaterials.Diesel.getFluid(8000);
            }
        }
    }
}
