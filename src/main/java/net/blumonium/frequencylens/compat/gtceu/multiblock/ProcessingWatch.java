package net.blumonium.frequencylens.compat.gtceu.multiblock;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.IParallelHatch;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.feature.IOverclockMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.multiblock.CoilWorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTParallelTypes;
import com.gregtechceu.gtceu.common.data.GTRecipeModifiers;
import com.gregtechceu.gtceu.utils.GTUtil;
import net.blumonium.frequencylens.multiblock.MachineReport.Icon;
import net.blumonium.frequencylens.multiblock.MachineReport.Limit;
import net.blumonium.frequencylens.multiblock.MachineReport.Problem;
import net.blumonium.frequencylens.multiblock.MachineReport.RecipeMatch;
import net.blumonium.frequencylens.multiblock.MachineReport.SlotState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;

/** Finds what keeps a machine that uses power from working faster: pauses first, then how fast each run goes. */
final class ProcessingWatch extends RunningWatch {
    /** One tick between runs is normal when a machine takes turns between recipes. */
    private static final double LONG_PAUSES = 0.05;
    /** GregTech overclocks by four times the voltage. */
    private static final int OVERCLOCK = 4;

    private final RecipeCheck recipes;
    private final Energy energy;

    private long used;
    private int powerless;
    private int inARow;
    @Nullable
    private Component waitingFor;
    /** What the machine lacked for its next run while it stood idle. */
    @Nullable
    private RecipeMatch lacked;

    ProcessingWatch(WorkableMultiblockMachine machine, ItemStack icon, Component name, RecipeCheck recipes) {
        super(machine, icon, name);
        this.recipes = recipes;
        energy = new Energy(machine, IO.IN);
    }

    private long uses() {
        return recipe.getInputEUt().getTotalEU();
    }

    @Override
    void sample(@Nullable GTRecipe ran, boolean begins) {
        energy.sample(late());
        if (ran != null) {
            used += ran.getInputEUt().getTotalEU();
            inARow = 0;
        } else if (logic.isWaiting()) {
            inARow = 0;
            if (energy.isThere() && energy.last < uses()) {
                powerless++;
            } else {
                waitingFor = logic.getWaitingReason();
            }
        } else {
            inARow++;
            // Ingredients may come in one by one, so look again a little later.
            if (lacked == null || inARow == 5) {
                lacked = recipes.nextRun(machine, origin());
            }
        }
    }

    @Override
    Component conclude(List<Problem> problems, List<Limit> limits, List<RecipeMatch> matches) {
        double drew = (double) used / Math.max(1, ticks);
        double arrives = Math.max(0, (double) (used + energy.change()) / Math.max(1, ticks));
        boolean drains = energy.isThere() && energy.falls() && arrives < drew * FALLS_SHORT
                && -energy.change() > 2 * uses();
        boolean lacksPower = share(powerless) >= NEGLIGIBLE || drains;
        boolean lacksItems = share(idle) >= LONG_PAUSES;
        boolean waits = share(waited - powerless) >= NEGLIGIBLE;
        IParallelHatch hatch = machine.getParallelHatch().orElse(null);
        int parallels = Math.max(1, recipe.parallelsByType.getInt(GTParallelTypes.HATCH));

        if (lacksPower) {
            problems.add(energy.rating < uses() ? new Problem(energyIcon(), text("energy_hatch", power(energy.rating), power(uses())))
                    : drains && share(powerless) < NEGLIGIBLE
                    ? new Problem(energyIcon(), text("power_dries", power(arrives), power(uses()),
                    time(energy.last * (double) ticks / Math.max(1, -energy.change()))))
                    : new Problem(energyIcon(), text("power", power(arrives), power(uses()))));
        }
        if (lacksItems) {
            boolean told = lacked != null && !lacked.problems().isEmpty();
            problems.add(new Problem(icon(), text(told ? "idle" : "idle_late", percent(share(idle)))));
            if (told) {
                matches.add(lacked);
            }
        }
        if (waits) {
            problems.add(new Problem(icon(), waitingFor == null || waitingFor.getString().isBlank()
                    ? text("waits", percent(share(waited - powerless)))
                    : text("waits_for", percent(share(waited - powerless)), waitingFor)));
        }
        if (problems.isEmpty()) {
            speed(problems, hatch, parallels);
        }
        if (matches.isEmpty() && !lacksItems && ticks > 0) {
            RecipeMatch next = recipes.nextRun(machine, origin());
            // Its own run holds some of the output room, so only missing ingredients count.
            if (logic.getDuration() > ticks && next.inputs().stream().anyMatch(slot -> slot.state() != SlotState.OK)) {
                problems.add(new Problem(icon(), text("next_run")));
                matches.add(next);
            }
        }

        double busy = share(worked);
        limits.add(limit(icon(), "busy", percent(busy), busy >= 1 - NEGLIGIBLE ? SlotState.OK
                : lacksPower || lacksItems || waits ? SlotState.MISSING : SlotState.SHORT));
        if (energy.isThere() && uses() > 0) {
            limits.add(limit(energyIcon(), "power_use", Component.translatable("frequencylens.machine.of",
                    RecipeCheck.number(uses()), power(energy.rating)), lacksPower ? SlotState.MISSING : SlotState.OK));
        }
        if (hatch != null) {
            int allowed = hatch.getCurrentParallel();
            limits.add(limit(hatchIcon(hatch), "parallels", Component.translatable("frequencylens.machine.of",
                    RecipeCheck.number(parallels), RecipeCheck.number(allowed)), parallels < allowed ? SlotState.SHORT : SlotState.OK));
        }
        return Component.translatable("frequencylens.machine.status.busy", percent(busy));
    }

    /** It never pauses, so only what it does at once and how fast it goes are left. */
    private void speed(List<Problem> problems, @Nullable IParallelHatch hatch, int parallels) {
        long voltage = machine instanceof IOverclockMachine overclock ? overclock.getOverclockVoltage() : 0;
        long single = Math.max(1, origin().getInputEUt().getTotalEU());
        if (hatch != null && parallels < hatch.getCurrentParallel()) {
            boolean power = voltage / single < hatch.getCurrentParallel();
            problems.add(new Problem(hatchIcon(hatch), text(power ? "parallel_power" : "parallel_inputs", parallels,
                    hatch.getCurrentParallel(), power(voltage), power(single * hatch.getCurrentParallel()))));
        }
        // GregTech wants a tier of voltage for every overclock, and one more for ULV recipes.
        int tier = GTUtil.getTierByVoltage(single * parallels);
        int nextTier = Math.min(GTValues.MAX, tier + (tier == GTValues.ULV ? 1 : 0) + recipe.ocLevel + 1);
        long next = Math.max(uses() * OVERCLOCK, GTValues.V[nextTier]);
        if (voltage > 0 && uses() > 0 && recipe.duration > 1 && next > voltage) {
            problems.add(new Problem(energyIcon(), text("overclock", power(voltage), power(next),
                    RecipeCheck.voltage(GTUtil.getTierByVoltage(next)))));
        }
        if (hatch == null && Arrays.asList(machine.getDefinition().getRecipeModifier().modifiers())
                .contains(GTRecipeModifiers.PARALLEL_HATCH)) {
            problems.add(new Problem(Icon.NONE, text("add_parallel")));
        }
        if (machine instanceof CoilWorkableElectricMultiblockMachine) {
            problems.add(new Problem(Icon.NONE, text("coils")));
        }
        if (problems.isEmpty()) {
            problems.add(new Problem(icon(), text("machine_best")));
        }
    }

    private static Icon hatchIcon(IParallelHatch hatch) {
        return hatch instanceof IMultiPart part ? PartCheck.icon(part) : Icon.NONE;
    }

    private Icon energyIcon() {
        for (IMultiPart part : machine.getParts()) {
            if (PartNames.isEnergyHatch(part.self().getBlockState().getBlock())) {
                return PartCheck.icon(part);
            }
        }
        return Icon.NONE;
    }
}
