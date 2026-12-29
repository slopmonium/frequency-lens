package net.blumonium.frequencylens.shots;

import appeng.core.definitions.AEBlocks;
import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMaintenanceMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableEnergyContainer;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.machines.GTAEMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.PowerSubstationMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.mojang.logging.LogUtils;
import net.blumonium.frequencylens.multiblock.MachineReport;
import net.blumonium.frequencylens.multiblock.MultiblockInspector;
import net.blumonium.frequencylens.multiblock.Multiblocks;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fluids.capability.IFluidHandler;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Machines that work without recipes, left to run by themselves so that GregTech sets their state. */
final class LiveShots {
    private static final Logger LOG = LogUtils.getLogger();

    private final ShotDirector director;
    private final Map<String, BlockPos> controllers = new LinkedHashMap<>();
    private final List<BlockPos> placed = new ArrayList<>();

    private BlockPos gap;

    LiveShots(ShotDirector director) {
        this.director = director;
    }

    void plan(MultiblockShots shots) {
        String transformer = "active_transformer";
        String substation = "power_substation";
        String pump = "primitive_pump";
        String furnace = "electric_blast_furnace";
        String monitor = "central_monitor";
        director.step("live: build", 500, () -> MultiblockShots.server(level -> {
            BlockPos next = shots.base().offset(-20, 60, 0);
            for (String definition : List.of(transformer, substation, pump, furnace, monitor)) {
                build(level, definition, next);
                next = next.offset(12, 0, 0);
            }
        }));
        director.step("live: wait", 5000, () -> { });
        director.step("live: empty the pump hatch", 100, () -> MultiblockShots.server(level -> {
            for (IMultiPart part : machine(level, pump).getParts()) {
                if (part instanceof FluidHatchPartMachine hatch) {
                    hatch.tank.drainInternal(Integer.MAX_VALUE, IFluidHandler.FluidAction.EXECUTE);
                }
            }
        }));
        ask("a pump at work", pump, text -> text.contains("is pumping") && !text.contains("pumping 0"));
        ask("a substation without power", substation, text -> text.contains("No power is coming in"));
        ask("a transformer without power", transformer, text -> text.contains("No power is coming in") && !text.contains("Turned off"));
        ask("a monitor without power", monitor, text -> text.contains("Not enough energy"));

        director.step("live: power, and an ME network", 200, () -> MultiblockShots.server(level -> {
            energy(level, transformer, IO.IN, 1000);
            energy(level, substation, IO.OUT, Long.MAX_VALUE); // or it would pass everything on
            charge((PowerSubstationMachine) machine(level, substation));
            for (IMultiPart part : machine(level, furnace).getParts()) {
                if (part instanceof ItemBusPartMachine bus && bus.getInventory().getHandlerIO() == IO.IN) {
                    var front = bus.getFrontFacing();
                    MultiblockShots.machine(level, bus.getPos(), GTAEMachines.ITEM_IMPORT_BUS_ME, front);
                    set(level, bus.getPos().relative(front), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
                    break;
                }
            }
        }));
        director.step("live: wait", 3000, () -> { });
        ask("a substation with power", substation, text -> text.contains("EU stored") && !text.contains(": 0 of"));
        ask("a transformer that passed its power on", transformer, text -> !text.contains("dynamo hatch is full"));
        director.step("live: power the monitor", 100, () -> MultiblockShots.server(level -> energy(level, monitor, IO.IN, Long.MAX_VALUE)));
        director.step("live: wait", 400, () -> { });
        ask("a monitor with power", monitor, text -> text.contains("is running"));
        ask("a furnace with a bus on an ME network", furnace, text -> !text.contains("ME ") && !text.equals("null"));

        director.step("live: fill the transformer", 200, () -> MultiblockShots.server(level -> {
            energy(level, transformer, IO.OUT, Long.MAX_VALUE);
            energy(level, transformer, IO.IN, 1000);
        }));
        director.step("live: wait", 3000, () -> { });
        ask("a transformer with full outputs", transformer, text -> text.contains("dynamo hatch is full") && !text.contains("No power"));
        director.step("live: empty the transformer", 200, () -> MultiblockShots.server(level -> {
            energy(level, transformer, IO.OUT, 0);
            energy(level, transformer, IO.IN, 1000);
        }));
        director.step("live: wait", 3000, () -> { });
        ask("a transformer that has room again", transformer, text -> !text.contains("dynamo hatch is full"));
        director.step("live: break the transformer", 100, () -> MultiblockShots.server(level -> {
            // It would explode if it was still working.
            ((WorkableMultiblockMachine) machine(level, transformer)).getRecipeLogic().setStatus(RecipeLogic.Status.IDLE);
            level.setBlock(spare(level, transformer), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }));
        director.step("live: mend it", 3000, () -> MultiblockShots.server(level ->
                level.setBlock(gap, GTBlocks.HIGH_POWER_CASING.getDefaultState(), Block.UPDATE_ALL)));
        director.step("live: power it", 5000, () -> MultiblockShots.server(level -> energy(level, transformer, IO.IN, 1000)));
        director.step("live: wait", 3000, () -> { });
        // GregTech leaves it switched off after this, even with power.
        ask("a transformer that was broken and mended", transformer, text -> text.contains("Turned off"));
        director.step("live: switch it on", 100, () -> MultiblockShots.server(level ->
                ((WorkableMultiblockMachine) machine(level, transformer)).setWorkingEnabled(true)));
        director.step("live: wait", 2000, () -> { });
        ask("a transformer that was switched on again", transformer, text -> !text.contains("Turned off"));
        director.step("live: remove", 200, () -> MultiblockShots.server(level ->
                placed.forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS))));
    }

    /** Its batteries lose more by themselves than one load of its hatches. */
    private static void charge(PowerSubstationMachine machine) {
        try {
            var bank = PowerSubstationMachine.class.getDeclaredField("energyBank");
            bank.setAccessible(true);
            ((PowerSubstationMachine.PowerStationEnergyBank) bank.get(machine)).fill(1L << 50);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A casing block of the machine. */
    private BlockPos spare(ServerLevel level, String definition) {
        gap = placed.stream().filter(pos -> pos.distManhattan(controllers.get(definition)) <= 6
                && level.getBlockState(pos).is(GTBlocks.HIGH_POWER_CASING.get())).findFirst().orElseThrow();
        return gap;
    }

    private void ask(String name, String definition, Predicate<String> expected) {
        director.step("live: ask about " + name, 50, () -> MultiblockShots.server(level -> {
            MultiblockInspector.MachineResult result = Multiblocks.inspector().inspectMachine(level, controllers.get(definition),
                    level.getServer().getPlayerList().getPlayers().get(0));
            MachineReport report = result.report();
            String said = report == null ? result.message() == null ? "null" : result.message().getString()
                    : report.status().getString() + " " + report.problems().stream().map(p -> p.text().getString()).toList()
                    + report.recipes().size();
            IMultiController machine = machine(level, definition);
            LOG.info("[shots] live: {} -> {} (formed {}, {})", name, said, machine.isFormed(),
                    machine instanceof WorkableMultiblockMachine workable ? workable.getRecipeLogic().getStatus()
                            + " in " + stored(level, definition, IO.IN) + " out " + stored(level, definition, IO.OUT) : "");
            director.verify("live: " + name, expected.test(said));
        }));
    }

    private void build(ServerLevel level, String definition, BlockPos corner) {
        MultiblockMachineDefinition machine = (MultiblockMachineDefinition) GTRegistries.MACHINES.get(
                new ResourceLocation("gtceu", definition));
        var shapes = machine.getMatchingShapes();
        BlockState[][][] shape = MultiblockShots.states(shapes.get(shapes.size() - 1));
        for (int x = 0; x < shape.length; x++) {
            for (int y = 0; y < shape[x].length; y++) {
                for (int z = 0; z < shape[x][y].length; z++) {
                    BlockState state = shape[x][y][z];
                    if (state != null && !state.isAir()) {
                        set(level, corner.offset(x, y, z), state);
                        if (state.is(machine.getBlock())) {
                            controllers.put(definition, corner.offset(x, y, z));
                        }
                        if (MetaMachine.getMachine(level, corner.offset(x, y, z)) instanceof IMaintenanceMachine hatch) {
                            hatch.setMaintenanceProblems(IMaintenanceMachine.NO_PROBLEMS);
                        }
                    }
                }
            }
        }
    }

    private void set(ServerLevel level, BlockPos pos, BlockState state) {
        level.setBlock(pos, state, Block.UPDATE_ALL);
        placed.add(pos);
    }

    private IMultiController machine(ServerLevel level, String definition) {
        return (IMultiController) MetaMachine.getMachine(level, controllers.get(definition));
    }

    private void each(ServerLevel level, String definition, IO io, Consumer<NotifiableEnergyContainer> action) {
        for (IMultiPart part : machine(level, definition).getParts()) {
            for (var list : part.getRecipeHandlers()) {
                for (Object handler : list.getCapability(EURecipeCapability.CAP)) {
                    if (list.getHandlerIO() == io && handler instanceof NotifiableEnergyContainer container) {
                        action.accept(container);
                    }
                }
            }
        }
    }

    private void energy(ServerLevel level, String definition, IO io, long amount) {
        each(level, definition, io, container -> container.setEnergyStored(Math.min(amount, container.getEnergyCapacity())));
    }

    private long stored(ServerLevel level, String definition, IO io) {
        long[] stored = {0};
        each(level, definition, io, container -> stored[0] += container.getEnergyStored());
        return stored[0];
    }
}
