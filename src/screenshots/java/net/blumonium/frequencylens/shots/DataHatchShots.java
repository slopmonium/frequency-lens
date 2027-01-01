package net.blumonium.frequencylens.shots;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.blockentity.PipeBlockEntity;
import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMaintenanceMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableEnergyContainer;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.ResearchData;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.data.machines.GTResearchMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.part.DataAccessHatchMachine;
import com.gregtechceu.gtceu.common.recipe.condition.ResearchCondition;
import com.gregtechceu.gtceu.utils.ResearchManager;
import net.blumonium.frequencylens.multiblock.MachineReport;
import net.blumonium.frequencylens.multiblock.MultiblockInspector;
import net.blumonium.frequencylens.multiblock.Multiblocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * An assembly line with every kind of data hatch, and data banks at the other end of its cable. Each time, GregTech is
 * made to look for a recipe, and the lens must find something wrong exactly when it doesn't start one.
 */
final class DataHatchShots {
    private static final int SPREAD = 90;

    /** Takes a name, what the lens said, and what is expected of it. */
    interface Expectation {
        void check(String name, String said, Predicate<String> expected);
    }

    private final ServerLevel level;
    private final MultiblockInspector inspector = Multiblocks.inspector();
    private final IMultiController line;
    private final Map<BlockPos, BlockState> blocks;
    private final Expectation expectation;
    /** Everything placed besides the line's own blocks. */
    private final Set<BlockPos> placed = new HashSet<>();

    /** @param blocks the blocks of {@code line}, which are all in place */
    DataHatchShots(ServerLevel level, IMultiController line, Map<BlockPos, BlockState> blocks, Expectation expectation) {
        this.level = level;
        this.line = line;
        this.blocks = blocks;
        this.expectation = expectation;
    }

    /** Leaves the line unformed, with its own blocks in place. */
    void check() {
        prepareLine();
        List<GTRecipe> recipes = recipes();
        GTRecipe researched = recipes.stream().filter(recipe -> research(recipe) != null).findFirst().orElseThrow();
        GTRecipe other = recipes.stream().filter(recipe -> research(recipe) != null
                && !research(recipe).getResearchId().equals(research(researched).getResearchId())).findFirst().orElseThrow();
        GTRecipe plain = recipes.stream().filter(recipe -> research(recipe) == null).findFirst().orElseThrow();
        BlockPos hatch = find(blocks, PartAbility.DATA_ACCESS, PartAbility.OPTICAL_DATA_RECEPTION);
        try {
            ownHatch(hatch, researched, other, plain);
            dataBanks(hatch, researched, other, plain);
        } finally {
            remove();
        }
    }

    private void ownHatch(BlockPos hatch, GTRecipe researched, GTRecipe other, GTRecipe plain) {
        setHatch(hatch, GTResearchMachines.DATA_ACCESS_HATCH);
        refused("an empty data hatch", researched, "Data Access Hatch holds no research");
        starts("an empty data hatch, no research needed", plain);
        store(hatch, other);
        refused("other research", researched, "Data Access Hatch doesn't hold the research for this recipe");
        store(hatch, researched);
        starts("the right research", researched);
        setHatch(hatch, GTResearchMachines.CREATIVE_DATA_ACCESS_HATCH);
        starts("a creative data hatch", researched);
    }

    private void dataBanks(BlockPos hatch, GTRecipe researched, GTRecipe other, GTRecipe plain) {
        setHatch(hatch, GTResearchMachines.DATA_HATCH_RECEIVER);
        refused("no cable", researched, "isn't connected");
        refused("no cable, no research needed", plain, "isn't connected");

        Bank bank = new Bank(line.self().getPos().offset(0, 20, 0));
        List<BlockPos> cable = cable(hatch, bank.transmitter);
        bank.controller.onStructureInvalid();
        refused("a broken data bank", researched, "isn't formed");
        bank.form();
        bank.run(false);
        refused("a stopped data bank", researched, "isn't running");
        refused("a stopped data bank, no research needed", plain, "isn't running");
        bank.run(true);
        refused("an empty data bank", researched, "The data bank connected to the", "holds no research");
        starts("an empty data bank, no research needed", plain);
        expect("an empty data bank itself", ask(bank.controller), "It holds no research", "isn't connected");
        store(bank.store, other);
        refused("a data bank with other research", researched, "The data bank connected to the", "doesn't hold the research");
        store(bank.store, researched);
        starts("a data bank with the research", researched);

        // One bank can pass on what another holds.
        Bank second = new Bank(line.self().getPos().offset(0, 40, 0));
        store(bank.store, null);
        store(second.store, researched);
        List<BlockPos> chain = cable(bank.receiver, second.transmitter);
        second.run(false);
        refused("a stopped data bank behind a data bank", researched, "holds no research");
        expect("a data bank behind which another one stopped", ask(bank.controller), "isn't running");
        second.run(true);
        starts("a data bank behind a data bank", researched);
        String said = ask(bank.controller);
        expectation.check("data hatches: a data bank that passes on research", said,
                text -> !text.contains("holds no research") && !text.contains("isn't connected"));
        cut(chain);
        store(bank.store, researched);

        cut(cable);
        refused("a cut cable", researched, "doesn't reach a data bank");
    }

    // ---- asking GregTech and the lens ----------------------------------------------------------------

    private void starts(String name, GTRecipe recipe) {
        boolean started = tryToStart(recipe);
        String said = about(recipe);
        expectation.check("data hatches: " + name, "started=" + started + " " + said, text -> started && said.equals("[][]"));
    }

    private void refused(String name, GTRecipe recipe, String... expected) {
        boolean started = tryToStart(recipe);
        String said = about(recipe);
        expectation.check("data hatches: " + name, "started=" + started + " " + said,
                text -> !started && List.of(expected).stream().allMatch(said::contains));
    }

    private void expect(String name, String said, String... expected) {
        expectation.check("data hatches: " + name, said, text -> List.of(expected).stream().allMatch(text::contains));
    }

    /** Whether GregTech starts the recipe. Leaves the line idle, with everything for the recipe in it. */
    private boolean tryToStart(GTRecipe recipe) {
        RecipeLogic logic = ((WorkableMultiblockMachine) line).getRecipeLogic();
        logic.resetRecipeLogic();
        fill(recipe);
        logic.findAndHandleRecipe();
        boolean started = logic.isWorking();
        if (started) {
            logic.resetRecipeLogic();
            fill(recipe);
        }
        return started;
    }

    /** The machine's problems, and those of one recipe. */
    private String about(GTRecipe recipe) {
        MachineReport report = inspect(line).report();
        String name = ItemRecipeCapability.CAP.of(recipe.getOutputContents(ItemRecipeCapability.CAP).get(0).content)
                .getItems()[0].getHoverName().getString();
        return report == null ? "no report" : texts(report.problems()) + report.recipes().stream()
                .filter(match -> match.title().getString().endsWith(name)).findFirst()
                .map(match -> texts(match.problems()).toString()).orElse("not listed");
    }

    private String ask(IMultiController controller) {
        MultiblockInspector.MachineResult result = inspect(controller);
        return result.report() == null ? String.valueOf(result.message()) : texts(result.report().problems()).toString();
    }

    private MultiblockInspector.MachineResult inspect(IMultiController controller) {
        return inspector.inspectMachine(level, controller.self().getPos(), level.getServer().getPlayerList().getPlayers().get(0));
    }

    private static List<String> texts(List<MachineReport.Problem> problems) {
        return problems.stream().map(problem -> problem.text().getString()).toList();
    }

    // ---- the line --------------------------------------------------------------------------------------

    /** Its preview has no fluid hatches and the weakest energy hatch. */
    private void prepareLine() {
        List<BlockPos> buses = blocks.keySet().stream().filter(pos -> is(blocks.get(pos), PartAbility.IMPORT_ITEMS)).sorted().toList();
        buses.stream().limit(4).forEach(bus -> Direction.Plane.HORIZONTAL.stream().map(bus::relative)
                .filter(pos -> blocks.containsKey(pos) && blocks.get(pos).is(GTBlocks.CASING_STEEL_SOLID.get())).findFirst()
                .ifPresent(pos -> set(pos, GTMachines.FLUID_IMPORT_HATCH[GTValues.UV].defaultBlockState())));
        blocks.forEach((pos, state) -> {
            if (is(state, PartAbility.INPUT_ENERGY)) {
                set(pos, GTMachines.ENERGY_INPUT_HATCH[GTValues.UV].defaultBlockState());
            }
        });
        form(line);
    }

    private void setHatch(BlockPos pos, MachineDefinition definition) {
        line.onStructureInvalid();
        BlockState state = definition.defaultBlockState();
        for (Property<?> property : state.getProperties()) {
            if (property instanceof DirectionProperty facing && blocks.get(pos).hasProperty(facing)) {
                state = state.setValue(facing, blocks.get(pos).getValue(facing));
            }
        }
        set(pos, state);
        form(line);
    }

    /** Recipes that fit into the line. */
    private List<GTRecipe> recipes() {
        WorkableMultiblockMachine machine = (WorkableMultiblockMachine) line;
        int buses = machine.getCapabilitiesFlat(IO.IN, ItemRecipeCapability.CAP).size();
        int tanks = machine.getCapabilitiesFlat(IO.IN, FluidRecipeCapability.CAP).size();
        return level.getRecipeManager().getAllRecipesFor(GTRecipeTypes.ASSEMBLY_LINE_RECIPES).stream()
                .filter(recipe -> recipe.getInputContents(ItemRecipeCapability.CAP).size() <= buses
                        && recipe.getInputContents(FluidRecipeCapability.CAP).size() <= tanks
                        && RecipeHelper.getRecipeEUtTier(recipe) <= GTValues.UV)
                .sorted(Comparator.comparing(recipe -> recipe.getId().toString())).toList();
    }

    private void fill(GTRecipe recipe) {
        WorkableMultiblockMachine machine = (WorkableMultiblockMachine) line;
        List<Content> items = recipe.getInputContents(ItemRecipeCapability.CAP);
        List<Content> fluids = recipe.getInputContents(FluidRecipeCapability.CAP);
        int bus = 0;
        for (Object handler : machine.getCapabilitiesFlat(IO.IN, ItemRecipeCapability.CAP)) {
            if (handler instanceof NotifiableItemStackHandler slots && slots.shouldSearchContent()) {
                slots.setStackInSlot(0, bus >= items.size() ? ItemStack.EMPTY
                        : ItemRecipeCapability.CAP.of(items.get(bus).content).getItems()[0].copyWithCount(64));
                bus++;
            }
        }
        int tank = 0;
        for (Object handler : machine.getCapabilitiesFlat(IO.IN, FluidRecipeCapability.CAP)) {
            NotifiableFluidTank hatch = (NotifiableFluidTank) handler;
            hatch.drainInternal(Integer.MAX_VALUE, IFluidHandler.FluidAction.EXECUTE);
            if (tank < fluids.size()) {
                FluidStack fluid = FluidRecipeCapability.CAP.of(fluids.get(tank++).content).getStacks()[0].copy();
                fluid.setAmount(Integer.MAX_VALUE);
                hatch.fillInternal(fluid, IFluidHandler.FluidAction.EXECUTE);
            }
        }
        charge(line);
    }

    // ---- research -------------------------------------------------------------------------------------

    @Nullable
    private static ResearchData.ResearchEntry research(GTRecipe recipe) {
        return recipe.conditions.stream().filter(ResearchCondition.class::isInstance).map(ResearchCondition.class::cast)
                .map(condition -> condition.getData().iterator().next()).findFirst().orElse(null);
    }

    /** Puts the research for a recipe into a data access hatch in place of what it held, or nothing. */
    private void store(BlockPos hatch, @Nullable GTRecipe recipe) {
        ItemStack data = ItemStack.EMPTY;
        if (recipe != null) {
            data = research(recipe).getDataItem().copy();
            ResearchManager.writeResearchToNBT(data.getOrCreateTag(), research(recipe).getResearchId(), recipe.recipeType);
        }
        ((DataAccessHatchMachine) MetaMachine.getMachine(level, hatch)).importItems.setStackInSlot(0, data);
    }

    private final class Bank {
        final WorkableMultiblockMachine controller;
        final BlockPos transmitter;
        final BlockPos receiver;
        final BlockPos store;

        Bank(BlockPos corner) {
            MultiblockMachineDefinition definition = (MultiblockMachineDefinition) GTResearchMachines.DATA_BANK;
            BlockState[][][] shape = MultiblockShots.states(definition.getMatchingShapes().get(0));
            Map<BlockPos, BlockState> parts = new HashMap<>();
            for (int x = 0; x < shape.length; x++) {
                for (int y = 0; y < shape[x].length; y++) {
                    for (int z = 0; z < shape[x][y].length; z++) {
                        if (shape[x][y][z] != null && !shape[x][y][z].isAir()) {
                            parts.put(corner.offset(x, y, z), shape[x][y][z]);
                        }
                    }
                }
            }
            parts.forEach((pos, state) -> place(pos, is(state, PartAbility.INPUT_ENERGY)
                    ? GTMachines.ENERGY_INPUT_HATCH[GTValues.UV].defaultBlockState() : state));
            transmitter = find(parts, PartAbility.OPTICAL_DATA_TRANSMISSION);
            receiver = find(parts, PartAbility.OPTICAL_DATA_RECEPTION);
            store = find(parts, PartAbility.DATA_ACCESS);
            controller = (WorkableMultiblockMachine) MetaMachine.getMachine(level, parts.keySet().stream()
                    .filter(pos -> parts.get(pos).is(definition.getBlock())).findFirst().orElseThrow());
            form();
        }

        void form() {
            DataHatchShots.this.form(controller);
            charge(controller);
        }

        /** Nothing ticks meanwhile, so it stays as it is set. */
        void run(boolean running) {
            controller.getRecipeLogic().setStatus(running ? RecipeLogic.Status.WORKING : RecipeLogic.Status.IDLE);
        }
    }

    // ---- blocks ---------------------------------------------------------------------------------------

    /** Runs a cable between what two hatches face, around everything that is in the way. */
    private List<BlockPos> cable(BlockPos from, BlockPos to) {
        Direction fromFront = MetaMachine.getMachine(level, from).getFrontFacing();
        Direction toFront = MetaMachine.getMachine(level, to).getFrontFacing();
        List<BlockPos> path = path(from.relative(fromFront), to.relative(toFront));
        path.forEach(pos -> place(pos, GTBlocks.OPTICAL_PIPES[0].getDefaultState()));
        for (int i = 0; i < path.size(); i++) {
            PipeBlockEntity<?, ?> pipe = (PipeBlockEntity<?, ?>) level.getBlockEntity(path.get(i));
            pipe.setConnection(i == 0 ? fromFront.getOpposite() : towards(path.get(i), path.get(i - 1)), true, true);
            pipe.setConnection(i == path.size() - 1 ? toFront.getOpposite() : towards(path.get(i), path.get(i + 1)), true, true);
        }
        // A tick after being placed, a pipe joins its network.
        path.forEach(pos -> level.getBlockState(pos).tick(level, pos, level.random));
        return path;
    }

    private List<BlockPos> path(BlockPos start, BlockPos end) {
        Map<BlockPos, BlockPos> cameFrom = new HashMap<>(Map.of(start, start));
        Deque<BlockPos> next = new ArrayDeque<>(List.of(start));
        while (!next.isEmpty() && !cameFrom.containsKey(end)) {
            BlockPos pos = next.poll();
            for (Direction side : Direction.values()) {
                BlockPos beside = pos.relative(side);
                if (!cameFrom.containsKey(beside) && beside.distManhattan(start) < SPREAD && level.getBlockState(beside).isAir()) {
                    cameFrom.put(beside, pos);
                    next.add(beside);
                }
            }
        }
        List<BlockPos> path = new ArrayList<>(List.of(end));
        while (!path.get(path.size() - 1).equals(start)) {
            path.add(cameFrom.get(path.get(path.size() - 1)));
        }
        Collections.reverse(path);
        return path;
    }

    private void cut(List<BlockPos> cable) {
        level.setBlockAndUpdate(cable.get(cable.size() / 2), Blocks.AIR.defaultBlockState());
    }

    private static Direction towards(BlockPos from, BlockPos to) {
        BlockPos step = to.subtract(from);
        return Direction.getNearest(step.getX(), step.getY(), step.getZ());
    }

    private static BlockPos find(Map<BlockPos, BlockState> blocks, PartAbility... abilities) {
        return blocks.keySet().stream().filter(pos -> List.of(abilities).stream().anyMatch(ability -> is(blocks.get(pos), ability)))
                .min(Comparator.naturalOrder()).orElseThrow();
    }

    private static boolean is(BlockState state, PartAbility ability) {
        return ability.isApplicable(state.getBlock());
    }

    private void set(BlockPos pos, BlockState state) {
        level.setBlock(pos, state, Block.UPDATE_CLIENTS);
    }

    private void place(BlockPos pos, BlockState state) {
        placed.add(pos);
        set(pos, state);
    }

    private void form(IMultiController controller) {
        if (!controller.checkPatternWithLock()) {
            throw new IllegalStateException("The machine at " + controller.self().getPos() + " doesn't form");
        }
        controller.onStructureFormed();
        for (IMultiPart part : controller.getParts()) {
            if (part instanceof IMaintenanceMachine hatch) {
                hatch.setMaintenanceProblems(IMaintenanceMachine.NO_PROBLEMS);
            }
        }
    }

    private static void charge(IMultiController controller) {
        for (Object handler : ((WorkableMultiblockMachine) controller).getCapabilitiesFlat(IO.IN, EURecipeCapability.CAP)) {
            if (handler instanceof NotifiableEnergyContainer store) {
                store.setEnergyStored(store.getEnergyCapacity());
            }
        }
    }

    private void remove() {
        ((WorkableMultiblockMachine) line).getRecipeLogic().resetRecipeLogic();
        line.onStructureInvalid();
        placed.forEach(pos -> set(pos, Blocks.AIR.defaultBlockState()));
        blocks.forEach((pos, state) -> {
            if (level.getBlockState(pos) != state) {
                set(pos, state);
            }
        });
        level.getEntitiesOfClass(ItemEntity.class, new AABB(line.self().getPos()).inflate(SPREAD)).forEach(ItemEntity::discard);
    }
}
