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
import com.gregtechceu.gtceu.common.machine.multiblock.electric.research.HPCAMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.LargeBoilerMachine;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.material.Fluid;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.OptionalLong;
import java.util.stream.Stream;

/**
 * What the Multiblock Lens needs from GregTech that differs between its variants, the StarT fork and the official
 * one, or that only one of them has. {@link GregTech} picks the implementation for the installed GregTech.
 *
 * <p>Signatures here must only name classes that every variant has. Like everything that looks at machines,
 * implementations only read and simulate.
 */
public interface GregTechAdapter {

    // ---- recipes ---------------------------------------------------------------------------------

    /** Every recipe of a type; some may come more than once. */
    Stream<GTRecipe> recipes(GTRecipeType type);

    /** Why {@code result} isn't a success. Blank when GregTech doesn't say. */
    Component reason(ActionResult result);

    /** What a machine that stopped partway through a recipe waits for, if GregTech says. */
    @Nullable
    Component waitingReason(RecipeLogic logic);

    /** Null unless GregTech turned this recipe down when it last tried to start it. */
    @Nullable
    Refusal refusal(RecipeLogic logic, GTRecipe recipe);

    /** @param reason null when GregTech doesn't say */
    record Refusal(@Nullable Component reason) {
    }

    // ---- several recipes at once -----------------------------------------------------------------

    /** Whether machines of this kind do several recipes at once with a parallel control hatch. */
    boolean usesParallelHatch(MultiblockMachineDefinition definition);

    /** How many recipes at once the parallel control hatch made of this one, which GregTech has scaled; at least 1. */
    int hatchParallels(GTRecipe scaled);

    /** The fewest recipes at once the hatch is set to accept; 1 when it can't be set. */
    int minimumParallel(IParallelHatch hatch);

    /** How often {@code recipe} could run at once, up to {@code limit}. */
    Parallels parallels(WorkableMultiblockMachine machine, GTRecipe recipe, int limit);

    /** The most recipes at once that the ingredients, the power and the room for products allow. */
    record Parallels(int inputs, int energy, int outputs) {
        public int least() {
            return Math.min(inputs, Math.min(energy, outputs));
        }
    }

    // ---- hatches and machines --------------------------------------------------------------------

    /** Every kind of hatch that sends power out. */
    List<PartAbility> dynamoHatches();

    /** Whether running out of power switches the machine off, instead of just pausing it. */
    boolean stopsOnPowerFail(WorkableMultiblockMachine machine);

    /** What a large boiler boils. */
    Fluid boilerInput(LargeBoilerMachine boiler);

    /** What a large boiler makes. */
    Fluid boilerOutput(LargeBoilerMachine boiler);

    /** The EU/t a data bank or network switch always uses; empty for any other machine. */
    OptionalLong dataMachineEnergy(IMultiController machine);

    /** The most CWU/t that reaches a machine that needs computation. */
    int computation(WorkableMultiblockMachine machine);

    Computer computer(HPCAMachine machine);

    /**
     * @param energy  the EU/t a computation array uses
     * @param heat    the cooling it needs at full load
     * @param cooling the cooling it has
     * @param coolant the mB/t of coolant it uses at full load
     */
    record Computer(long energy, int heat, int cooling, int coolant) {
    }
}
