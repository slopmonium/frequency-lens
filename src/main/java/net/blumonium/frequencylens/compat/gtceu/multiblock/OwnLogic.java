package net.blumonium.frequencylens.compat.gtceu.multiblock;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.IEnergyContainer;
import com.gregtechceu.gtceu.api.capability.IHPCAComputationProvider;
import com.gregtechceu.gtceu.api.capability.IHPCACoolantProvider;
import com.gregtechceu.gtceu.api.capability.IOpticalComputationProvider;
import com.gregtechceu.gtceu.api.capability.recipe.CWURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.data.worldgen.bedrockfluid.BedrockFluidVeinSavedData;
import com.gregtechceu.gtceu.api.data.worldgen.bedrockore.BedrockOreVeinSavedData;
import com.gregtechceu.gtceu.api.data.worldgen.bedrockore.WeightedMaterial;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMaintenanceMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeHandlerList;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.ActiveTransformerMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.BedrockOreMinerMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.CentralMonitorMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.FluidDrillMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.LargeMinerMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.PowerSubstationMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.research.HPCAMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.research.NetworkSwitchMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.primitive.CharcoalPileIgniterMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.primitive.PrimitivePumpMachine;
import com.gregtechceu.gtceu.config.ConfigHolder;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import com.gregtechceu.gtceu.utils.GTUtil;
import net.blumonium.frequencylens.compat.gtceu.adapter.GregTech;
import net.blumonium.frequencylens.compat.gtceu.adapter.GregTechAdapter;
import net.blumonium.frequencylens.multiblock.MachineReport.Icon;
import net.blumonium.frequencylens.multiblock.MachineReport.Problem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import java.util.function.Predicate;

/**
 * Multiblocks that do their work without a recipe list: drills and miners, power transfer and storage, computers,
 * the primitive pump and the charcoal pile. The recipe search has nothing to compare for these, so each is
 * checked against the conditions in its own GregTech class.
 */
final class OwnLogic {
    /** From HPCAMachine, which keeps it private. */
    private static final double HPCA_DAMAGE_TEMPERATURE = 1000;

    private final Field hasAir;
    private final Field temperature;
    private final Field drillingFluid;

    OwnLogic() throws ReflectiveOperationException {
        hasAir = field(CharcoalPileIgniterMachine.class, "hasAir");
        temperature = field(HPCAMachine.class, "temperature");
        drillingFluid = field(LargeMinerMachine.class, "drillingFluidConsumePerTick");
    }

    static Field field(Class<?> owner, String name) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    /**
     * @param running  whether it is doing its work
     * @param message  says how it is doing, for when nothing is wrong
     * @param problems what stops it, or soon will
     * @param recipe   what it would make next, to be explained like any other recipe
     */
    record State(boolean running, Component message, List<Problem> problems, @Nullable GTRecipe recipe) {
        static State of(boolean running, Component message, List<Problem> problems) {
            return new State(running, message, problems, null);
        }
    }

    /** Null when the machine runs ordinary recipes. */
    @Nullable
    State check(IMultiController controller, Component name) {
        if (!(controller.self().getLevel() instanceof ServerLevel level)) {
            return null;
        }
        BlockPos pos = controller.self().getPos();
        if (controller instanceof PrimitivePumpMachine pump) {
            return pump(pump, level, pos, name);
        }
        if (controller instanceof CharcoalPileIgniterMachine pile) {
            return charcoal(pile, name);
        }
        if (controller instanceof ActiveTransformerMachine transformer) {
            return transformer(transformer, name);
        }
        if (controller instanceof PowerSubstationMachine substation) {
            return substation(substation, name);
        }
        if (controller instanceof HPCAMachine computer) {
            return computer(computer, name);
        }
        OptionalLong always = GregTech.adapter().dataMachineEnergy(controller);
        if (always.isPresent() && controller instanceof WorkableMultiblockMachine machine) {
            return dataMachine(machine, always.getAsLong(), name);
        }
        if (controller instanceof CentralMonitorMachine monitor) {
            int tier = Math.max(GTValues.ULV, Math.min(GTValues.MAX, monitor.getTier()));
            List<Problem> problems = new ArrayList<>();
            energy(monitor, GTValues.VA[tier], problems);
            return State.of(problems.isEmpty(), message("works", name), problems);
        }
        if (controller instanceof FluidDrillMachine drill) {
            return fluidDrill(drill, level, pos, name);
        }
        if (controller instanceof BedrockOreMinerMachine miner) {
            return bedrockMiner(miner, level, pos, name);
        }
        return controller instanceof LargeMinerMachine miner ? largeMiner(miner, name) : null;
    }

    private static Component message(String key, Object... args) {
        return Component.translatable("message.frequencylens.multiblock." + key, args);
    }

    private static Problem problem(String key, Object... args) {
        return Problem.of(PartCheck.text(key, args));
    }

    private static Problem problem(Icon icon, String key, Object... args) {
        return new Problem(icon, PartCheck.text(key, args));
    }

    // ---- what the hatches hold -------------------------------------------------------------------

    static long energyStored(WorkableMultiblockMachine machine) {
        long stored = 0;
        for (Object handler : machine.getCapabilitiesFlat(IO.IN, EURecipeCapability.CAP)) {
            stored += handler instanceof IEnergyContainer container ? container.getEnergyStored() : 0;
        }
        return stored;
    }

    /** Power that came in over the last second. */
    private static long energyIncoming(WorkableMultiblockMachine machine) {
        long incoming = 0;
        for (Object handler : machine.getCapabilitiesFlat(IO.IN, EURecipeCapability.CAP)) {
            incoming += handler instanceof IEnergyContainer container ? container.getInputPerSec() : 0;
        }
        return incoming;
    }

    private static boolean energy(WorkableMultiblockMachine machine, long uses, List<Problem> problems) {
        long stored = energyStored(machine);
        if (stored >= uses) {
            return true;
        }
        long capacity = 0;
        for (Object handler : machine.getCapabilitiesFlat(IO.IN, EURecipeCapability.CAP)) {
            capacity += handler instanceof IEnergyContainer container ? container.getEnergyCapacity() : 0;
        }
        if (capacity < uses) {
            problems.add(problem("small_hatches", RecipeCheck.number(uses), RecipeCheck.number(capacity)));
            return false;
        }
        problems.add(problem("energy", RecipeCheck.number(uses), RecipeCheck.number(stored)));
        return false;
    }

    static long fluidStored(WorkableMultiblockMachine machine, Predicate<FluidStack> wanted) {
        long stored = 0;
        for (var handler : machine.getCapabilitiesFlat(IO.IN, FluidRecipeCapability.CAP)) {
            for (Object content : handler.getContents()) {
                stored += content instanceof FluidStack fluid && wanted.test(fluid) ? fluid.getAmount() : 0;
            }
        }
        return stored;
    }

    // ---- primitive machines ----------------------------------------------------------------------

    private static State pump(PrimitivePumpMachine pump, ServerLevel level, BlockPos pos, Component name) {
        List<Problem> problems = new ArrayList<>();
        if (GTUtil.getPumpBiomeModifier(level.getBiome(pos)) <= 0) {
            problems.add(problem(Icon.of(new FluidStack(Fluids.WATER, 1000)), "pump_biome"));
        }
        for (IMultiPart part : pump.getParts()) {
            if (part instanceof FluidHatchPartMachine hatch && hatch.tank.getHandlerIO().support(IO.OUT)
                    && hatch.tank.getFluidInTank(0).getAmount() >= hatch.tank.getTankCapacity(0)) {
                problems.add(problem(PartCheck.icon(part), "pump_full"));
            }
        }
        int water = pump.getFluidProduction(); // 0 for the first second
        return State.of(problems.isEmpty(), water <= 0 ? message("works", name)
                : message("pumping", name, RecipeCheck.number(water)), problems);
    }

    private State charcoal(CharcoalPileIgniterMachine pile, Component name) {
        List<Problem> problems = new ArrayList<>();
        boolean burning = pile.getRecipeLogic().isWorking();
        if (!burning) {
            boolean gaps;
            try {
                gaps = hasAir.getBoolean(pile);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException("Could not read whether a charcoal pile has gaps", e);
            }
            problems.add(gaps ? problem(Icon.of(new ItemStack(Items.OAK_LOG)), "charcoal_gaps")
                    : problem(Icon.of(new ItemStack(Items.FLINT_AND_STEEL)), "charcoal_unlit"));
        }
        return State.of(burning, message("burning", name, (int) (pile.getRecipeLogic().getProgressPercent() * 100)), problems);
    }

    // ---- power -----------------------------------------------------------------------------------

    private static State transformer(ActiveTransformerMachine machine, Component name) {
        List<Problem> problems = new ArrayList<>();
        long incoming = energyIncoming(machine);
        // What comes in goes straight on, so empty hatches alone say nothing.
        if (energyStored(machine) == 0 && incoming == 0) {
            problems.add(problem("no_power_in"));
        }
        Problem full = RecipeCheck.dynamoProblem(machine, 1);
        if (full != null) {
            problems.add(full);
        }
        return State.of(!machine.getRecipeLogic().isSuspend(), message("passing_power", name,
                RecipeCheck.number(incoming / 20)), problems);
    }

    private static State substation(PowerSubstationMachine machine, Component name) {
        List<Problem> problems = new ArrayList<>();
        BigInteger stored = machine.getEnergyInfo().stored();
        if (stored.signum() == 0 && energyStored(machine) == 0 && energyIncoming(machine) == 0) {
            problems.add(problem("no_power_in"));
        }
        // GregTech switches it back on by itself, so it is never "off".
        return State.of(true, message("storing_power", name, String.format(java.util.Locale.ROOT, "%,d", stored),
                String.format(java.util.Locale.ROOT, "%,d", machine.getEnergyInfo().capacity())), problems);
    }

    // ---- computers -------------------------------------------------------------------------------

    /** Every maintenance problem costs these a tenth more. */
    private static long withMaintenance(IMultiController controller, long uses) {
        if (ConfigHolder.INSTANCE.machines.enableMaintenance) {
            for (IMultiPart part : controller.getParts()) {
                if (part instanceof IMaintenanceMachine maintenance) {
                    return uses + maintenance.getNumMaintenanceProblems() * uses / 10;
                }
            }
        }
        return uses;
    }

    /** They stop when energy runs short, and only start again once it comes in as fast as they use it. */
    private static void steadyEnergy(WorkableMultiblockMachine machine, long uses, List<Problem> problems) {
        if (energy(machine, uses, problems) && machine.getRecipeLogic().isWaiting()) {
            problems.add(problem("steady_energy", RecipeCheck.number(uses)));
        }
    }

    /** Data banks and network switches. */
    private static State dataMachine(WorkableMultiblockMachine machine, long uses, Component name) {
        List<Problem> problems = new ArrayList<>();
        steadyEnergy(machine, withMaintenance(machine, uses), problems);
        if (!(machine instanceof NetworkSwitchMachine network)) {
            DataHatches.unconnected(machine, problems);
            if (!DataHatches.holdsResearch(machine)) {
                problems.add(problem("no_research"));
            }
            return State.of(true, message("works", name), problems);
        }
        int computation = 0;
        for (IMultiPart part : machine.getParts()) {
            if (!PartAbility.COMPUTATION_DATA_RECEPTION.isApplicable(part.self().getBlockState().getBlock())) {
                continue;
            }
            for (RecipeHandlerList handlers : part.getRecipeHandlers()) {
                for (Object handler : handlers.getCapability(CWURecipeCapability.CAP)) {
                    if (handler instanceof IOpticalComputationProvider source) {
                        computation += source.getMaxCWUt();
                        if (!source.canBridge()) {
                            problems.add(problem(PartCheck.icon(part), "no_bridge"));
                        }
                    }
                }
            }
        }
        if (computation == 0) {
            problems.add(problem("no_computation"));
        }
        return State.of(true, message("computing", name, RecipeCheck.number(network.getMaxCWUt())), problems);
    }

    private State computer(HPCAMachine machine, Component name) {
        List<Problem> problems = new ArrayList<>();
        GregTechAdapter.Computer computer = GregTech.adapter().computer(machine);
        steadyEnergy(machine, withMaintenance(machine, computer.energy()), problems);
        int computation = 0;
        long passive = 0;
        for (IMultiPart part : machine.getParts()) {
            computation += part instanceof IHPCAComputationProvider provider ? provider.getCWUPerTick() : 0;
            passive += part instanceof IHPCACoolantProvider cooler && !cooler.isActiveCooler() ? cooler.getCoolingAmount() : 0;
        }
        if (computation == 0) {
            problems.add(problem("no_computers"));
        }
        double heat;
        try {
            heat = temperature.getDouble(machine);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Could not read the temperature of a GregTech computer", e);
        }
        if (heat >= HPCA_DAMAGE_TEMPERATURE) {
            problems.add(problem("overheated"));
        }
        if (computer.heat() > computer.cooling()) {
            problems.add(problem("cooling", computer.heat(), computer.cooling()));
        } else if (computer.heat() > passive && fluidStored(machine, fluid -> fluid.getFluid().is(CustomTags.HPCA_COOLANTS)) == 0) {
            problems.add(problem(Icon.of(GTMaterials.PCBCoolant.getFluid(1000)), "coolant", computer.coolant()));
        }
        return State.of(!machine.getRecipeLogic().isSuspend(), message("computing", name, RecipeCheck.number(computation)), problems);
    }

    // ---- drills and miners -----------------------------------------------------------------------

    private static State fluidDrill(FluidDrillMachine machine, ServerLevel level, BlockPos pos, Component name) {
        Fluid fluid = machine.getRecipeLogic().getVeinFluid();
        if (fluid == null) {
            fluid = BedrockFluidVeinSavedData.getOrCreate(level).getFluidInChunk(SectionPos.blockToSectionCoord(pos.getX()),
                    SectionPos.blockToSectionCoord(pos.getZ()));
            if (fluid == null || fluid == Fluids.EMPTY) {
                return State.of(false, name, List.of(problem("no_fluid_vein")));
            }
        }
        // The amount is 0 until the drill has looked for the deposit itself.
        int amount = Math.max(1, machine.getRecipeLogic().getFluidToProduce());
        return new State(false, name, List.of(), GTRecipeBuilder.ofRaw().duration(20)
                .EUt(GTValues.VA[machine.getEnergyTier()]).outputFluids(new FluidStack(fluid, amount)).buildRawRecipe());
    }

    private static State bedrockMiner(BedrockOreMinerMachine machine, ServerLevel level, BlockPos pos, Component name) {
        List<WeightedMaterial> ores = machine.getRecipeLogic().getVeinMaterials();
        if (ores == null) {
            ores = BedrockOreVeinSavedData.getOrCreate(level).getOreInChunk(SectionPos.blockToSectionCoord(pos.getX()),
                    SectionPos.blockToSectionCoord(pos.getZ()));
        }
        if (ores == null || ores.isEmpty()) {
            return State.of(false, name, List.of(problem("no_ore_vein")));
        }
        // It makes one of these at random; the likeliest stands for all.
        WeightedMaterial likeliest = ores.get(0);
        for (WeightedMaterial ore : ores) {
            likeliest = ore.weight() > likeliest.weight() ? ore : likeliest;
        }
        int amount = Math.max(1, machine.getRecipeLogic().getOreToProduce());
        ItemStack stack = ItemStack.EMPTY;
        for (TagPrefix form : new TagPrefix[] {TagPrefix.get(ConfigHolder.INSTANCE.machines.bedrockOreDropTagPrefix),
                TagPrefix.crushed, TagPrefix.gem, TagPrefix.ore, TagPrefix.dust}) {
            if (stack.isEmpty() && form != null) {
                stack = ChemicalHelper.get(form, likeliest.material(), amount);
            }
        }
        GTRecipeBuilder recipe = GTRecipeBuilder.ofRaw().duration(20).EUt(GTValues.VA[machine.getEnergyTier()]);
        return new State(false, name, List.of(), stack.isEmpty() ? recipe.buildRawRecipe()
                : recipe.outputItems(stack).buildRawRecipe());
    }

    private State largeMiner(LargeMinerMachine machine, Component name) {
        var logic = machine.getRecipeLogic();
        if (logic.isDone()) {
            return State.of(true, message("mined_out", name), List.of());
        }
        List<Problem> problems = new ArrayList<>();
        energy(machine, GTValues.VA[machine.getEnergyTier()], problems);
        try {
            int uses = drillingFluid.getInt(machine) * logic.getOverclockAmount();
            var tanks = machine.getCapabilitiesFlat(IO.IN, FluidRecipeCapability.CAP);
            // GregTech only looks in the very first tank.
            FluidStack first = !tanks.isEmpty() && tanks.get(0) instanceof net.minecraftforge.fluids.capability.IFluidHandler tank
                    ? tank.getFluidInTank(0) : FluidStack.EMPTY;
            FluidStack wanted = GTMaterials.DrillingFluid.getFluid(1000);
            int has = first.isFluidEqual(wanted) ? first.getAmount() : 0;
            if (!tanks.isEmpty() && has < uses) {
                boolean elsewhere = fluidStored(machine, fluid -> fluid.isFluidEqual(wanted)) >= uses;
                problems.add(problem(Icon.of(wanted), elsewhere ? "drilling_fluid_elsewhere" : "drilling_fluid", uses, has));
            }
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Could not read how much drilling fluid a GregTech miner uses", e);
        }
        if (logic.isInventoryFull()) {
            problems.add(problem("miner_full"));
        }
        return State.of(!logic.isSuspend(), message("mining", name), problems);
    }
}
