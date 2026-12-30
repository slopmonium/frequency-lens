package net.blumonium.frequencylens.compat.gtceu.adapter;

import com.gregtechceu.gtceu.api.capability.IParallelHatch;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.ActionResult;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.RecipeFailureReason;
import com.gregtechceu.gtceu.api.recipe.modifier.ParallelLogic;
import com.gregtechceu.gtceu.common.cover.MachineControllerCover;
import com.gregtechceu.gtceu.common.data.GTParallelTypes;
import com.gregtechceu.gtceu.common.data.GTRecipeModifiers;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.research.AlwaysActiveComputationMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.research.HPCAMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.research.OpticalComputationMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.LargeBoilerMachine;
import com.gregtechceu.gtceu.config.ConfigHolder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.material.Fluid;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.OptionalLong;
import java.util.stream.Stream;

/** The StarT fork of GregTech CEu Modern, 1.7.1 and later. */
final class StarTAdapter implements GregTechAdapter {
    /** Classes that official GregTech doesn't have. Keep in step with ApiCheck.BY_NAME. */
    static final List<String> CLASSES = List.of(
            "com.gregtechceu.gtceu.api.recipe.RecipeFailureReason",
            "com.gregtechceu.gtceu.common.data.GTParallelTypes",
            "com.gregtechceu.gtceu.common.machine.multiblock.electric.research.AlwaysActiveComputationMachine");

    @Override
    public Stream<GTRecipe> recipes(GTRecipeType type) {
        return type.getLookup().getLookup().getRecipes(false);
    }

    @Override
    public Component reason(ActionResult result) {
        return result.reasonComponent();
    }

    @Override
    @Nullable
    public Component waitingReason(RecipeLogic logic) {
        return logic.getWaitingReason();
    }

    @Override
    @Nullable
    public Refusal refusal(RecipeLogic logic, GTRecipe recipe) {
        RecipeFailureReason reason = logic.getFailureReasonMap().get(recipe);
        return reason == null ? null : new Refusal(reason.component());
    }

    @Override
    public boolean usesParallelHatch(MultiblockMachineDefinition definition) {
        return Arrays.asList(definition.getRecipeModifier().modifiers()).contains(GTRecipeModifiers.PARALLEL_HATCH);
    }

    @Override
    public int hatchParallels(GTRecipe scaled) {
        return Math.max(1, scaled.parallelsByType.getInt(GTParallelTypes.HATCH));
    }

    @Override
    public int minimumParallel(IParallelHatch hatch) {
        return hatch.getMinimumParallel();
    }

    @Override
    public Parallels parallels(WorkableMultiblockMachine machine, GTRecipe recipe, int limit) {
        var amounts = ParallelLogic.getParallelAmounts(machine, recipe, limit);
        return new Parallels(amounts.input(), amounts.tickInput(), amounts.output());
    }

    @Override
    public List<PartAbility> dynamoHatches() {
        return List.of(PartAbility.OUTPUT_ENERGY, PartAbility.OUTPUT_ENERGY_2A, PartAbility.OUTPUT_ENERGY_4A,
                PartAbility.OUTPUT_ENERGY_16A, PartAbility.OUTPUT_LASER, PartAbility.SUBSTATION_OUTPUT_ENERGY);
    }

    @Override
    public boolean stopsOnPowerFail(WorkableMultiblockMachine machine) {
        return ConfigHolder.INSTANCE.machines.multiblocksStallOnPowerFail || machine.getCoverContainer().getCovers().stream()
                .anyMatch(cover -> cover instanceof MachineControllerCover switcher && switcher.preventPowerFail());
    }

    @Override
    public Fluid boilerInput(LargeBoilerMachine boiler) {
        return boiler.getConsumedFluid();
    }

    @Override
    public Fluid boilerOutput(LargeBoilerMachine boiler) {
        return boiler.getProducedFluid();
    }

    @Override
    public OptionalLong dataMachineEnergy(IMultiController machine) {
        return machine instanceof AlwaysActiveComputationMachine always ? OptionalLong.of(always.getEnergyUsage())
                : OptionalLong.empty();
    }

    @Override
    public int computation(WorkableMultiblockMachine machine) {
        return machine instanceof OpticalComputationMachine computed && computed.getComputationProvider() != null
                ? computed.getComputationProvider().getMaxCWUt() : 0;
    }

    @Override
    public Computer computer(HPCAMachine machine) {
        return new Computer(machine.getEnergyUsage(), machine.getMaxCoolingDemand(), machine.getMaxCoolingAmount(),
                machine.getMaxCoolantDemand());
    }
}
