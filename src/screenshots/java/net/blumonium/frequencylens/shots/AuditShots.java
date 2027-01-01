package net.blumonium.frequencylens.shots;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.IObjectHolder;
import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.worldgen.bedrockfluid.BedrockFluidVeinSavedData;
import com.gregtechceu.gtceu.api.data.worldgen.bedrockfluid.FluidVeinWorldEntry;
import com.gregtechceu.gtceu.api.data.worldgen.bedrockore.BedrockOreVeinSavedData;
import com.gregtechceu.gtceu.api.data.worldgen.bedrockore.OreVeinWorldEntry;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMaintenanceMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableEnergyContainer;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.data.machines.GTAEMachines;
import com.gregtechceu.gtceu.common.data.machines.GTMultiMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.hpca.HPCAComponentPartMachine;
import com.mojang.logging.LogUtils;
import net.blumonium.frequencylens.multiblock.MachineReport;
import net.blumonium.frequencylens.multiblock.MultiblockInspector;
import net.blumonium.frequencylens.multiblock.StructureReport;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Predicate;

/**
 * Puts every kind of machine and hatch with rules of its own into the states that stop it, and checks that the
 * lens names the reason. Runs on the machines that the sweep in {@link MultiblockShots} builds, in one go, so
 * nothing ticks in between.
 */
final class AuditShots {
    private static final Logger LOG = LogUtils.getLogger();
    /** What the lens says when it has nothing to compare; no answer for a machine without a recipe list. */
    private static final String[] NO_ANSWER = {"the inputs are empty", "no matching recipe", "doesn't say why"};

    private final TreeSet<String> checked = new TreeSet<>();
    private final List<String> failures = new ArrayList<>();

    private ServerLevel level;
    private MultiblockInspector inspector;
    private ServerPlayer player;
    private IMultiController controller;
    private BlockPos at;
    private String id;

    AuditShots() {
        try {
            for (var field : PartAbility.class.getFields()) {
                if (field.get(null) instanceof PartAbility ability
                        && !I18n.exists("frequencylens.part." + ability.getName())) {
                    failures.add("no name for the part " + ability.getName());
                }
            }
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    /** @param blocks the machine's blocks, all in place; they are again when this returns */
    List<String> check(ServerLevel level, MultiblockInspector inspector, ServerPlayer player, IMultiController controller,
                       Map<BlockPos, BlockState> blocks) {
        this.level = level;
        this.inspector = inspector;
        this.player = player;
        this.controller = controller;
        this.at = controller.self().getPos();
        this.id = controller.self().getDefinition().getId().getPath();
        structure(blocks);
        form();
        try {
            machine(blocks);
        } finally {
            controller.onStructureInvalid();
        }
        List<String> found = new ArrayList<>(failures);
        failures.clear();
        return found;
    }

    void finish() {
        LOG.info("[shots] audit: {} situations: {}", checked.size(), checked);
    }

    // ---- structures --------------------------------------------------------------------------------

    private void structure(Map<BlockPos, BlockState> blocks) {
        switch (id) {
            case "active_transformer" -> {
                without(blocks, IO.IN, "Needs at least one energy hatch");
                without(blocks, IO.OUT, "Needs at least one dynamo hatch");
            }
            case "research_station" -> {
                for (BlockPos pos : blocks.keySet()) {
                    if (MetaMachine.getMachine(level, pos) instanceof IObjectHolder holder && holder instanceof IMultiPart part) {
                        Direction right = holder.getFrontFacing();
                        part.self().setFrontFacing(right.getOpposite());
                        expectStructure("an object holder the wrong way round", "Turn the object holder to face");
                        part.self().setFrontFacing(right);
                    }
                }
            }
            case "power_substation" -> {
                BlockState empty = GTBlocks.BATTERY_EMPTY_TIER_I.getDefaultState();
                blocks.forEach((pos, state) -> {
                    if (com.gregtechceu.gtceu.api.GTCEuAPI.PSS_BATTERIES.values().stream().anyMatch(b -> state.is(b.get()))) {
                        level.setBlock(pos, empty, Block.UPDATE_CLIENTS);
                    }
                });
                expectStructure("a substation with only empty batteries", "Needs at least one battery that stores energy");
                blocks.forEach((pos, state) -> level.setBlock(pos, state, Block.UPDATE_CLIENTS));
            }
            case "ev_large_miner" -> {
                controller.self().setUpwardsFacing(Direction.EAST);
                expectStructure("an upright miner with its controller on its side", "The controller is rotated");
                controller.self().setUpwardsFacing(Direction.NORTH);
            }
            case "charcoal_pile_igniter" -> charcoalPiles(blocks);
            default -> {
            }
        }
    }

    /** Swaps every hatch that takes (or gives) energy for a casing. */
    private void without(Map<BlockPos, BlockState> blocks, IO io, String expected) {
        controller.checkPatternWithLock();
        for (BlockPos pos : blocks.keySet()) {
            if (MetaMachine.getMachine(level, pos) instanceof IMultiPart part && part.getRecipeHandlers().stream().anyMatch(
                    list -> list.getHandlerIO().support(io) && !list.getCapability(EURecipeCapability.CAP).isEmpty())) {
                level.setBlock(pos, GTBlocks.HIGH_POWER_CASING.getDefaultState(), Block.UPDATE_CLIENTS);
            }
        }
        expectStructure("a transformer without energy " + (io == IO.IN ? "input" : "output"), expected);
        blocks.forEach((pos, state) -> {
            if (level.getBlockState(pos) != state) {
                level.setBlock(pos, state, Block.UPDATE_CLIENTS);
            }
        });
    }

    /** Piles of other sizes than the preview, whole and with a block missing. */
    private void charcoalPiles(Map<BlockPos, BlockState> preview) {
        preview.keySet().stream().filter(pos -> !pos.equals(at)).forEach(this::air);
        int[][] sizes = {{2, 2, 2, 3}, {3, 3, 3, 4}, {3, 2, 4, 4}, {5, 5, 5, 5}, {1, 1, 1, 2}};
        for (int[] size : sizes) {
            Map<BlockPos, BlockState> pile = pile(size[0], size[1], size[2], size[2], size[3]);
            pile.forEach((pos, state) -> level.setBlock(pos, state, Block.UPDATE_CLIENTS));
            String name = "a charcoal pile of " + java.util.Arrays.toString(size);
            boolean whole = controller.checkPatternWithLock();
            String said = structure();
            expect(name, said, text -> text.contains("total 0") && text.contains(whole ? "Every block is right" : "Too long"));
            for (BlockPos gap : new BlockPos[] {at.offset(size[0] == 1 ? 1 : 1 - 2, 0, 0), at.below(size[3]), at.offset(size[1], -1, 0)}) {
                if (!pile.containsKey(gap)) {
                    continue;
                }
                air(gap);
                StructureReport report = inspector.inspectStructure(level, at, player);
                expect(name + " with a gap at " + gap.subtract(at).toShortString(), describe(report),
                        text -> report != null && report.total() == 1 && report.fixes().get(0).pos().equals(gap));
                level.setBlock(gap, pile.get(gap), Block.UPDATE_CLIENTS);
            }
            pile.keySet().forEach(this::air);
        }
        preview.forEach((pos, state) -> {
            if (!pos.equals(at)) {
                level.setBlock(pos, state, Block.UPDATE_CLIENTS);
            }
        });
    }

    private Map<BlockPos, BlockState> pile(int west, int east, int north, int south, int depth) {
        Map<BlockPos, BlockState> pile = new java.util.HashMap<>();
        for (int x = -west; x <= east; x++) {
            for (int z = -north; z <= south; z++) {
                boolean side = x == -west || x == east;
                boolean end = z == -north || z == south;
                if (side && end) {
                    continue;
                }
                for (int y = 1; y < depth; y++) {
                    pile.put(at.offset(x, -y, z), (side || end ? Blocks.DIRT : Blocks.OAK_LOG).defaultBlockState());
                }
                if (!side && !end) {
                    pile.put(at.offset(x, -depth, z), Blocks.BRICKS.defaultBlockState());
                    if (x != 0 || z != 0) {
                        pile.put(at.offset(x, 0, z), Blocks.DIRT.defaultBlockState());
                    }
                }
            }
        }
        return pile;
    }

    private void air(BlockPos pos) {
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    // ---- formed machines -----------------------------------------------------------------------------

    private void machine(Map<BlockPos, BlockState> blocks) {
        empty();
        if (!(controller instanceof WorkableMultiblockMachine machine) || machine.getRecipeTypes().length == 0
                || machine.getRecipeTypes()[0] == GTRecipeTypes.DUMMY_RECIPES) {
            expect("without a recipe list", ask(), text -> !text.equals("null") && !contains(text, NO_ANSWER));
        }
        switch (id) {
            case "large_combustion_engine", "extreme_combustion_engine" -> {
                expect("no lubricant", ask(), text -> text.contains("No lubricant") && !text.contains("air intakes"));
                fluid(GTMaterials.Lubricant.getFluid(1000));
                expect("with lubricant", ask(), text -> !text.contains("No lubricant"));
                BlockPos intake = at.relative(controller.self().getFrontFacing()).above();
                level.setBlock(intake, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                expect("blocked intakes", ask(), text -> text.contains("air intakes are blocked"));
                air(intake);
            }
            case "bronze_large_boiler" -> {
                expect("no water", ask(), text -> text.contains("Not enough Water"));
                fluid(new FluidStack(Fluids.WATER, 4000));
                expect("with water", ask(), text -> !text.contains("Not enough Water"));
            }
            case "active_transformer" -> {
                expect("nothing coming in", ask(), text -> text.contains("No power is coming in"));
                energy(IO.OUT, Long.MAX_VALUE);
                energy(IO.IN, Long.MAX_VALUE);
                expect("full outputs", ask(), text -> text.contains("dynamo hatch is full") && !text.contains("No power"));
            }
            case "power_substation" -> {
                expect("nothing coming in", ask(), text -> text.contains("No power is coming in"));
                energy(IO.IN, Long.MAX_VALUE);
                expect("with power", ask(), text -> text.contains("is running: 0 of"));
            }
            case "data_bank", "central_monitor" -> {
                expect("no energy", ask(), text -> text.contains(id.equals("data_bank") ? "hatches are too small" : "Not enough energy: uses"));
                if (id.equals("data_bank")) {
                    energy(IO.IN, Long.MAX_VALUE);
                    expect("energy hatches that are too small", ask(), text -> text.contains("energy hatches are too small"));
                    largerHatches(blocks);
                }
                energy(IO.IN, Long.MAX_VALUE);
                expect("with energy", ask(), text -> id.equals("data_bank") ? text.contains("It holds no research")
                        && !text.contains("energy") : text.contains("is running"));
            }
            case "network_switch" -> expect("no computers", ask(), text -> text.contains("No computation is coming in"));
            case "high_performance_computation_array" -> {
                energy(IO.IN, Long.MAX_VALUE);
                expect("with energy", ask(), text -> !text.contains("Not enough energy"));
                for (IMultiPart part : controller.getParts()) {
                    if (part instanceof HPCAComponentPartMachine component && component.canBeDamaged()) {
                        component.setDamaged(true);
                        expect("a damaged component", ask(), text -> text.contains("damaged from overheating"));
                        component.setDamaged(false);
                        break;
                    }
                }
            }
            case "primitive_pump" -> {
                expect("about to pump", ask(), text -> text.contains("is running"));
                for (IMultiPart part : controller.getParts()) {
                    if (part instanceof FluidHatchPartMachine hatch) {
                        hatch.tank.fillInternal(new FluidStack(Fluids.WATER, 1 << 20), IFluidHandler.FluidAction.EXECUTE);
                    }
                }
                expect("a full pump hatch", ask(), text -> text.contains("The pump hatch is full"));
            }
            case "charcoal_pile_igniter" -> {
                expect("not lit", ask(), text -> text.contains("flint and steel"));
                BlockPos log = blocks.keySet().stream().filter(pos -> blocks.get(pos).is(BlockTags.LOGS_THAT_BURN)).findFirst().orElseThrow();
                air(log);
                controller.onStructureInvalid();
                form();
                expect("a gap between the logs", ask(), text -> text.contains("air between the logs"));
                level.setBlock(log, blocks.get(log), Block.UPDATE_CLIENTS);
            }
            case "mv_fluid_drilling_rig" -> {
                var chunk = new net.minecraft.world.level.ChunkPos(at);
                var veins = BedrockFluidVeinSavedData.getOrCreate(level).veinFluids;
                var before = veins.put(chunk, new FluidVeinWorldEntry(null, 0, 0));
                expect("no deposit", ask(), text -> text.contains("no fluid deposit"));
                var oil = com.gregtechceu.gtceu.api.registry.GTRegistries.BEDROCK_FLUID_DEFINITIONS.values().iterator().next();
                veins.put(chunk, new FluidVeinWorldEntry(oil, 100, 100000));
                Fluid fluid = oil.getStoredFluid().get();
                expect("a deposit but no energy", ask(), text -> text.contains(new FluidStack(fluid, 1).getDisplayName().getString())
                        && text.contains("Not enough energy") && !contains(text, NO_ANSWER));
                if (before == null) {
                    veins.remove(chunk);
                } else {
                    veins.put(chunk, before);
                }
            }
            case "mv_bedrock_ore_miner" -> {
                var chunk = new net.minecraft.world.level.ChunkPos(at);
                var veins = BedrockOreVeinSavedData.getOrCreate(level).veinOres;
                var before = veins.put(chunk, new OreVeinWorldEntry(null, 0, 0));
                expect("no vein", ask(), text -> text.contains("no bedrock ore vein"));
                var ore = com.gregtechceu.gtceu.api.registry.GTRegistries.BEDROCK_ORE_DEFINITIONS.values().stream().findFirst().orElse(null);
                if (ore != null) {
                    veins.put(chunk, new OreVeinWorldEntry(ore, 100, 100000));
                    expect("a vein but no energy", ask(), text -> text.contains("Not enough energy") && !contains(text, NO_ANSWER));
                }
                if (before == null) {
                    veins.remove(chunk);
                } else {
                    veins.put(chunk, before);
                }
            }
            case "ev_large_miner" -> {
                expect("nothing in it", ask(), text -> text.contains("hatches are too small") && text.contains("Not enough drilling fluid"));
                largerHatches(blocks);
                energy(IO.IN, Long.MAX_VALUE);
                fluid(GTMaterials.DrillingFluid.getFluid(8000));
                expect("with energy and fluid", ask(), text -> !text.contains("Not enough"));
            }
            case "luv_fusion_reactor" -> {
                GTRecipe recipe = recipes(GTRecipeTypes.FUSION_RECIPES).stream()
                        .filter(r -> RecipeHelper.getRecipeEUtTier(r) <= GTValues.LuV)
                        .min(java.util.Comparator.comparingLong(r -> r.data.getLong("eu_to_start"))).orElseThrow();
                fill(recipe, false);
                expect("not charged", ask(), text -> text.contains("EU to start"));
            }
            case "assembly_line" -> {
                GTRecipe recipe = recipes(GTRecipeTypes.ASSEMBLY_LINE_RECIPES).stream()
                        .filter(r -> r.getInputContents(ItemRecipeCapability.CAP).size() >= 3
                                && r.getInputContents(ItemRecipeCapability.CAP).size() <= inputs(ItemBusPartMachine.class).size()
                                && r.getInputContents(FluidRecipeCapability.CAP).size() <= inputs(FluidHatchPartMachine.class).size())
                        .findFirst().orElseThrow();
                fill(recipe, false);
                expect("ingredients in order", ask(), text -> !text.contains("counted from the controller"));
                fill(recipe, true);
                expect("ingredients out of order", ask(), text -> text.contains("counted from the controller"));
                controller.onStructureInvalid();
                new DataHatchShots(level, controller, blocks, this::expect).check();
                form();
            }
            case "distillation_tower" -> {
                var tower = (com.gregtechceu.gtceu.common.machine.multiblock.electric.DistillationTowerMachine) controller;
                GTRecipe recipe = recipes(GTRecipeTypes.DISTILLERY_RECIPES).get(0);
                for (int mode = 0; mode < tower.getRecipeTypes().length; mode++) {
                    if (tower.getRecipeTypes()[mode] == GTRecipeTypes.DISTILLERY_RECIPES) {
                        tower.setActiveRecipeType(mode);
                    }
                }
                fill(recipe, false);
                expect("distillery mode", ask(), text -> !text.contains("No room"));
                tower.getFluidOutputs().stream().filter(com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank.class::isInstance)
                        .forEach(tank -> ((com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank) tank)
                                .fillInternal(new FluidStack(Fluids.LAVA, 1 << 20), IFluidHandler.FluidAction.EXECUTE));
                expect("distillery mode with full hatches", ask(), text -> text.contains("No room in the output hatches"));
                tower.setActiveRecipeType(0);
            }
            case "large_wiremill" -> parallelHatch(blocks);
            case "large_chemical_reactor" -> pollution();
            case "steam_grinder" -> {
                GTRecipe recipe = recipes(GTRecipeTypes.MACERATOR_RECIPES).stream()
                        .filter(r -> RecipeHelper.getRecipeEUtTier(r) > GTValues.LV
                                && r.getInputContents(ItemRecipeCapability.CAP).size() == 1).findFirst().orElse(null);
                if (recipe != null) {
                    fill(recipe, false);
                    expect("a recipe above LV", ask(), text -> text.contains("steam machines only go up to LV"));
                }
            }
            case "electric_blast_furnace" -> parts(blocks);
            default -> {
            }
        }
        empty();
        blocks.forEach((pos, state) -> {
            if (!pos.equals(at) && level.getBlockState(pos) != state) {
                level.setBlock(pos, state, Block.UPDATE_CLIENTS);
            }
        });
    }

    /** Buses that are switched off, and ones on an ME network, in a machine that takes most parts. */
    private void parts(Map<BlockPos, BlockState> blocks) {
        ItemBusPartMachine bus = (ItemBusPartMachine) inputs(ItemBusPartMachine.class).get(0);
        bus.setWorkingEnabled(false);
        BlockPos beside = bus.getPos().relative(bus.getFrontFacing());
        expect("a switched-off bus that faces nothing", ask(), text -> !text.contains("switched off"));
        level.setBlock(beside, Blocks.CHEST.defaultBlockState(), Block.UPDATE_CLIENTS);
        expect("a switched-off bus facing a chest", ask(), text -> text.contains("takes nothing in from the block it faces"));
        air(beside);
        bus.setWorkingEnabled(true);

        for (MachineDefinition part : new MachineDefinition[] {GTAEMachines.ITEM_IMPORT_BUS_ME,
                GTAEMachines.STOCKING_IMPORT_BUS_ME, GTAEMachines.ME_PATTERN_BUFFER, GTAEMachines.ME_PATTERN_BUFFER_PROXY}) {
            controller.onStructureInvalid();
            level.setBlock(bus.getPos(), part.defaultBlockState(), Block.UPDATE_CLIENTS);
            form();
            expect("an unconnected " + part.getId().getPath(), ask(), text -> text.contains(
                    part == GTAEMachines.ME_PATTERN_BUFFER_PROXY ? "not linked to a pattern buffer" : "has no powered ME network"));
        }
        controller.onStructureInvalid();
        level.setBlock(bus.getPos(), blocks.get(bus.getPos()), Block.UPDATE_CLIENTS);
        form();
    }

    /** A parallel hatch that insists on more at once than there is of something. */
    private void parallelHatch(Map<BlockPos, BlockState> blocks) {
        largerHatches(blocks);
        controller.onStructureInvalid();
        BlockState parallel = com.gregtechceu.gtceu.common.data.machines.GCYMMachines.PARALLEL_HATCH[GTValues.IV].defaultBlockState();
        for (BlockPos pos : blocks.keySet()) {
            BlockState before = level.getBlockState(pos);
            if (MetaMachine.getMachine(level, pos) != null) {
                continue;
            }
            level.setBlock(pos, parallel, Block.UPDATE_CLIENTS);
            if (controller.checkPatternWithLock()) {
                break;
            }
            level.setBlock(pos, before, Block.UPDATE_CLIENTS);
        }
        form();
        energy(IO.IN, Long.MAX_VALUE);
        for (IMultiPart part : controller.getParts()) {
            if (part instanceof com.gregtechceu.gtceu.common.machine.multiblock.part.ParallelHatchPartMachine hatch) {
                hatch.setMinimumParallel(4);
            }
        }
        ItemBusPartMachine bus = (ItemBusPartMachine) inputs(ItemBusPartMachine.class).get(0);
        bus.getCircuitInventory().setStackInSlot(0, com.gregtechceu.gtceu.common.item.IntCircuitBehaviour.stack(1));
        bus.getInventory().setStackInSlot(0, new ItemStack(net.minecraft.world.item.Items.IRON_INGOT, 2));
        expect("too little for the parallel hatch", ask(), text -> text.contains("set to at least 4 at once, and the ingredients allow 2"));
        bus.getInventory().setStackInSlot(0, new ItemStack(net.minecraft.world.item.Items.IRON_INGOT, 4));
        expect("enough for the parallel hatch", ask(), text -> !text.contains("The parallel hatch"));
        bus.getCircuitInventory().setStackInSlot(0, ItemStack.EMPTY);
    }

    /** GregTech's own search turns the recipe down without a reason; its pollution is off unless configured. */
    private void pollution() {
        var config = com.gregtechceu.gtceu.config.ConfigHolder.INSTANCE.gameplay;
        boolean before = config.environmentalHazards;
        var hazards = com.gregtechceu.gtceu.common.capability.EnvironmentalHazardSavedData.getOrCreate(level);
        var gas = com.gregtechceu.gtceu.common.data.GTMedicalConditions.CARBON_MONOXIDE_POISONING;
        GTRecipe recipe = recipes(GTRecipeTypes.LARGE_CHEMICAL_RECIPES).stream()
                .filter(r -> RecipeHelper.getRecipeEUtTier(r) <= GTValues.ULV && r.conditions.isEmpty()
                        && r.getInputContents(ItemRecipeCapability.CAP).size() == 1
                        && r.getInputContents(FluidRecipeCapability.CAP).size() == 1
                        && r.getOutputContents(FluidRecipeCapability.CAP).size() <= 1).findFirst().orElseThrow();
        config.environmentalHazards = true;
        try {
            hazards.addZone(at, 100000, false, com.gregtechceu.gtceu.api.data.chemical.material.properties.HazardProperty
                    .HazardTrigger.INHALATION, gas);
            fill(recipe, false);
            energy(IO.IN, Long.MAX_VALUE);
            ((WorkableMultiblockMachine) controller).getRecipeLogic().findAndHandleRecipe();
            expect("carbon monoxide", ask(), text -> text.contains("too much carbon monoxide"));
        } finally {
            hazards.removeZone(at, gas);
            config.environmentalHazards = before;
        }
    }

    private void largerHatches(Map<BlockPos, BlockState> blocks) {
        controller.onStructureInvalid();
        for (BlockPos pos : blocks.keySet()) {
            if (PartAbility.INPUT_ENERGY.isApplicable(blocks.get(pos).getBlock())) {
                level.setBlock(pos, com.gregtechceu.gtceu.common.data.GTMachines.ENERGY_INPUT_HATCH[GTValues.UV]
                        .defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        form();
    }

    // ---- helpers -----------------------------------------------------------------------------------

    private void form() {
        if (!controller.checkPatternWithLock()) {
            failures.add(id + " doesn't form for the audit: " + structure());
        }
        controller.onStructureFormed();
        for (IMultiPart part : controller.getParts()) {
            if (part instanceof IMaintenanceMachine hatch) {
                hatch.setMaintenanceProblems(IMaintenanceMachine.NO_PROBLEMS);
            }
        }
    }

    private void empty() {
        for (IMultiPart part : controller.getParts()) {
            if (part instanceof ItemBusPartMachine bus) {
                for (int slot = 0; slot < bus.getInventory().getSlots(); slot++) {
                    bus.getInventory().setStackInSlot(slot, ItemStack.EMPTY);
                }
            } else if (part instanceof FluidHatchPartMachine hatch) {
                hatch.tank.drainInternal(Integer.MAX_VALUE, IFluidHandler.FluidAction.EXECUTE);
                hatch.tank.drainInternal(Integer.MAX_VALUE, IFluidHandler.FluidAction.EXECUTE);
            }
        }
        energy(IO.BOTH, 0);
    }

    private void energy(IO io, long amount) {
        for (IMultiPart part : controller.getParts()) {
            for (var list : part.getRecipeHandlers()) {
                for (Object handler : list.getCapability(EURecipeCapability.CAP)) {
                    if (handler instanceof NotifiableEnergyContainer container && (io == IO.BOTH || list.getHandlerIO() == io)) {
                        container.setEnergyStored(Math.min(amount, container.getEnergyCapacity()));
                    }
                }
            }
        }
    }

    private List<IMultiPart> inputs(Class<? extends IMultiPart> type) {
        return controller.getParts().stream().filter(part -> type.isInstance(part)
                && (part instanceof ItemBusPartMachine bus ? bus.getInventory().getHandlerIO() == IO.IN
                : part instanceof FluidHatchPartMachine hatch && hatch.tank.getHandlerIO() == IO.IN)).toList();
    }

    private void fluid(FluidStack stack) {
        for (IMultiPart part : inputs(FluidHatchPartMachine.class)) {
            ((FluidHatchPartMachine) part).tank.fillInternal(stack, IFluidHandler.FluidAction.EXECUTE);
        }
    }

    private List<GTRecipe> recipes(com.gregtechceu.gtceu.api.recipe.GTRecipeType type) {
        return level.getRecipeManager().getAllRecipesFor(type).stream().map(GTRecipe.class::cast)
                .sorted(java.util.Comparator.comparing(recipe -> recipe.getId().toString())).toList();
    }

    /** Puts one ingredient in each bus and hatch, in GregTech's order or the other way round. */
    private void fill(GTRecipe recipe, boolean backwards) {
        empty();
        var items = ((WorkableMultiblockMachine) controller).getCapabilitiesFlat(IO.IN, ItemRecipeCapability.CAP).stream()
                .filter(com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler.class::isInstance)
                .map(com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler.class::cast)
                .filter(com.gregtechceu.gtceu.api.capability.recipe.IRecipeHandler::shouldSearchContent).toList();
        List<Content> contents = recipe.getInputContents(ItemRecipeCapability.CAP);
        for (int i = 0; i < contents.size() && !items.isEmpty(); i++) {
            Ingredient ingredient = ItemRecipeCapability.CAP.of(contents.get(backwards ? contents.size() - 1 - i : i).content);
            items.get(Math.min(i, items.size() - 1)).setStackInSlot(0, ingredient.getItems()[0].copyWithCount(64));
        }
        var tanks = inputs(FluidHatchPartMachine.class);
        List<Content> fluids = recipe.getInputContents(FluidRecipeCapability.CAP);
        var handlers = ((WorkableMultiblockMachine) controller).getCapabilitiesFlat(IO.IN, FluidRecipeCapability.CAP);
        for (int i = 0; i < Math.min(fluids.size(), tanks.size()); i++) {
            FluidStack stack = FluidRecipeCapability.CAP.of(fluids.get(i).content).getStacks()[0].copy();
            stack.setAmount(Integer.MAX_VALUE);
            ((com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank) handlers.get(i)).fillInternal(stack,
                    IFluidHandler.FluidAction.EXECUTE);
        }
    }

    private String ask() {
        MultiblockInspector.MachineResult result = inspector.inspectMachine(level, at, player);
        MachineReport report = result.report();
        return report == null ? result.message() == null ? "null" : result.message().getString()
                : report.status().getString() + " " + report.problems().stream().map(p -> p.text().getString()).toList()
                + report.recipes().stream().map(recipe -> recipe.title().getString() + " "
                + recipe.problems().stream().map(p -> p.text().getString()).toList()).toList();
    }

    private String structure() {
        return describe(inspector.inspectStructure(level, at, player));
    }

    private static String describe(StructureReport report) {
        return report == null ? "null" : MultiblockShots.describe(report);
    }

    private void expectStructure(String name, String expected) {
        expect(name, structure(), text -> text.contains(expected));
    }

    private void expect(String name, String said, Predicate<String> expected) {
        checked.add(id + ": " + name);
        LOG.info("[shots] audit {}: {} -> {}", id, name, said);
        if (!expected.test(said)) {
            failures.add("audit " + id + ": " + name + " -> " + said);
        }
    }

    private static boolean contains(String text, String[] parts) {
        for (String part : parts) {
            if (text.contains(part)) {
                return true;
            }
        }
        return false;
    }
}
