package net.blumonium.frequencylens.compat.gtceu.multiblock;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.IParallelHatch;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.IRecipeHandler;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableEnergyContainer;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.common.capability.EnvironmentalHazardSavedData;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTMedicalConditions;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.AssemblyLineMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.FusionReactorMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.generator.LargeCombustionEngineMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.generator.LargeTurbineMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.LargeBoilerMachine;
import com.gregtechceu.gtceu.config.ConfigHolder;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import net.blumonium.frequencylens.compat.gtceu.adapter.GregTech;
import net.blumonium.frequencylens.compat.gtceu.adapter.GregTechAdapter;
import net.blumonium.frequencylens.multiblock.MachineReport.Icon;
import net.blumonium.frequencylens.multiblock.MachineReport.Problem;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/**
 * What single kinds of machine need on top of a recipe's ingredients. GregTech checks most of this in recipe
 * modifiers, many of which turn a recipe down without giving a reason. They can't be asked either, since
 * some spend energy, so their rules are repeated here.
 */
final class MachineRules {
    /** As in GTRecipeModifiers#DEFAULT_ENVIRONMENT_REQUIREMENT. */
    private static final int MOST_POLLUTION = 1000;
    private static final int MAX_MISPLACED = 4;

    private final Field heat;

    MachineRules() throws ReflectiveOperationException {
        heat = OwnLogic.field(FusionReactorMachine.class, "heat");
    }

    /** What a machine needs whichever recipe it runs, and will miss even while it is running. */
    static void always(WorkableMultiblockMachine machine, List<Problem> problems) {
        DataHatches.unconnected(machine, problems);
        if (machine instanceof LargeCombustionEngineMachine engine) {
            FluidStack lubricant = GTMaterials.Lubricant.getFluid(1);
            if (!RecipeHelper.matchRecipe(engine, GTRecipeBuilder.ofRaw().inputFluids(lubricant).buildRawRecipe()).isSuccess()) {
                problems.add(new Problem(Icon.of(GTMaterials.Lubricant.getFluid(1000)), PartCheck.text("lubricant")));
            }
            if (intakesBlocked(engine)) {
                problems.add(Problem.of(PartCheck.text("intakes")));
            }
        } else if (machine instanceof LargeBoilerMachine boiler) {
            // What it boils off between two looks at its tanks when hot. Finding less, it explodes.
            long uses = Math.max(1, (long) boiler.getMaxTemperature() * boiler.getThrottle()
                    * LargeBoilerMachine.TICKS_PER_STEAM_GENERATION
                    / (ConfigHolder.INSTANCE.machines.largeBoilers.steamPerWater * 100L));
            FluidStack water = new FluidStack(GregTech.adapter().boilerInput(boiler), 1000);
            if (OwnLogic.fluidStored(machine, fluid -> fluid.isFluidEqual(water)) < uses) {
                problems.add(new Problem(Icon.of(water), PartCheck.text("boiler_water", water.getDisplayName())));
            }
        }
    }

    /** As in LargeCombustionEngineMachine#isIntakesObstructed: the ring around the block in front of the controller. */
    private static boolean intakesBlocked(LargeCombustionEngineMachine engine) {
        for (int up = -1; up <= 1; up++) {
            for (int left = -1; left <= 1; left++) {
                BlockPos pos = RelativeDirection.offsetPos(engine.getPos(), engine.getFrontFacing(),
                        engine.getUpwardsFacing(), engine.isFlipped(), up, left, 1);
                if ((up != 0 || left != 0) && !engine.getLevel().getBlockState(pos).isAir()) {
                    return true;
                }
            }
        }
        return false;
    }

    /** What {@code machine} needs for this recipe besides its ingredients. */
    void forRecipe(IRecipeLogicMachine machine, GTRecipe recipe, List<Problem> problems) {
        if (machine instanceof FusionReactorMachine reactor) {
            fusion(reactor, recipe, problems);
        }
        if (machine instanceof LargeTurbineMachine turbine && turbine.hasRotor() && !recipe.getOutputEUt().isEmpty()
                && (turbine.getOverclockVoltage() <= recipe.getOutputEUt().voltage() || turbine.getTotalEfficiency() <= 0)) {
            problems.add(Problem.of(PartCheck.text("weak_rotor")));
        }
    }

    /** Fusion recipes start with one big spark from the reactor's own store, which its energy hatches fill. */
    private void fusion(FusionReactorMachine reactor, GTRecipe recipe, List<Problem> problems) {
        long start = recipe.data.getLong("eu_to_start");
        NotifiableEnergyContainer store = reactor.getTraits().stream()
                .filter(NotifiableEnergyContainer.class::isInstance).map(NotifiableEnergyContainer.class::cast)
                .findFirst().orElse(null);
        if (start <= 0 || store == null) {
            return;
        }
        if (start > store.getEnergyCapacity()) {
            problems.add(Problem.of(PartCheck.text("fusion_capacity", RecipeCheck.number(start),
                    RecipeCheck.number(store.getEnergyCapacity()))));
            return;
        }
        long hot;
        try {
            hot = heat.getLong(reactor);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Could not read the heat of a GregTech fusion reactor", e);
        }
        if (start - hot > store.getEnergyStored()) {
            problems.add(Problem.of(PartCheck.text("fusion_charging", RecipeCheck.number(start - hot),
                    RecipeCheck.number(store.getEnergyStored()))));
        }
    }

    /** A parallel hatch can be told not to bother with fewer than some number at once. */
    @Nullable
    static Problem parallelMinimum(WorkableMultiblockMachine machine, GTRecipe recipe) {
        IParallelHatch hatch = machine.getParallelHatch().orElse(null);
        int least = hatch == null ? 1 : GregTech.adapter().minimumParallel(hatch);
        if (least <= 1) {
            return null;
        }
        GregTechAdapter.Parallels amounts = GregTech.adapter().parallels(machine, recipe, hatch.getCurrentParallel());
        String lacks = amounts.inputs() < least ? "input" : amounts.energy() < least ? "energy"
                : amounts.outputs() < least ? "output" : null;
        return lacks == null ? null : Problem.of(PartCheck.text("parallel_" + lacks, least, amounts.least()));
    }

    /** Some large machines refuse to work in thick carbon monoxide, which GregTech doesn't mention. */
    static boolean isPolluted(MetaMachine machine) {
        if (!ConfigHolder.INSTANCE.gameplay.environmentalHazards || !(machine.getLevel() instanceof ServerLevel level)) {
            return false;
        }
        var zone = EnvironmentalHazardSavedData.getOrCreate(level)
                .getZoneByContainedPosAndCondition(machine.getPos(), GTMedicalConditions.CARBON_MONOXIDE_POISONING);
        return zone != null && zone.strength() >= MOST_POLLUTION;
    }

    // ---- assembly lines --------------------------------------------------------------------------

    /**
     * Assembly lines take the first ingredient from the first bus, the second from the second and so on,
     * and likewise for fluids. Lists the buses with something else in front.
     */
    static List<Problem> misplaced(AssemblyLineMachine line, GTRecipe recipe) {
        List<Problem> problems = new ArrayList<>();
        if (ConfigHolder.INSTANCE.machines.orderedAssemblyLineItems) {
            misplaced(line, recipe.getInputContents(ItemRecipeCapability.CAP), ItemRecipeCapability.CAP, "order_item", problems);
        }
        if (ConfigHolder.INSTANCE.machines.orderedAssemblyLineFluids) {
            misplaced(line, recipe.getInputContents(FluidRecipeCapability.CAP), FluidRecipeCapability.CAP, "order_fluid", problems);
        }
        return problems.size() > MAX_MISPLACED ? problems.subList(0, MAX_MISPLACED) : problems;
    }

    private static void misplaced(AssemblyLineMachine line, List<Content> contents, RecipeCapability<?> cap, String key,
                                  List<Problem> problems) {
        List<Object> first = new ArrayList<>();
        for (IRecipeHandler<?> handler : line.getCapabilitiesFlat(IO.IN, cap)) {
            if (handler.shouldSearchContent()) {
                first.add(handler.getContents().stream().filter(MachineRules::isIngredient).findFirst().orElse(null));
            }
        }
        for (int i = 0; i < contents.size(); i++) {
            Need need = Need.of(contents.get(i), cap == FluidRecipeCapability.CAP, false);
            Object held = i < first.size() ? first.get(i) : null;
            boolean enough = !(held instanceof FluidStack fluid) || need != null && fluid.getAmount() >= need.amount();
            if (need != null && (held == null || !need.accepts(held) || !enough)) {
                problems.add(new Problem(need.icon(), PartCheck.text(key, i + 1, need.describe(need.amount()))));
            }
        }
    }

    private static boolean isIngredient(Object held) {
        return held instanceof ItemStack stack ? !stack.isEmpty() && !IntCircuitBehaviour.isIntegratedCircuit(stack)
                : held instanceof FluidStack fluid && !fluid.isEmpty();
    }

    /** Steam machines have no voltage of their own, but stop at LV recipes. */
    static final int STEAM_TIER = GTValues.LV;
}
