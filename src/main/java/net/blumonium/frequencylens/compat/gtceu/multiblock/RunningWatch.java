package net.blumonium.frequencylens.compat.gtceu.multiblock;

import com.gregtechceu.gtceu.api.capability.IEnergyContainer;
import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.transfer.fluid.CustomFluidTank;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.LargeBoilerMachine;
import net.blumonium.frequencylens.multiblock.MachineReport.Icon;
import net.blumonium.frequencylens.multiblock.MachineReport.Limit;
import net.blumonium.frequencylens.multiblock.MachineReport.Problem;
import net.blumonium.frequencylens.multiblock.MachineReport.RecipeMatch;
import net.blumonium.frequencylens.multiblock.MachineReport.SlotState;
import net.blumonium.frequencylens.multiblock.MachineReport;
import net.blumonium.frequencylens.multiblock.MultiblockInspector.Observation;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * Follows a running machine tick by tick: how much of the time it works, and what its hatches hold meanwhile.
 * The subclasses say which numbers matter for their kind of machine, and which of them is the lowest.
 */
abstract class RunningWatch implements Observation {
    /** A machine that loses less than this share of its time or output counts as keeping up. */
    static final double NEGLIGIBLE = 0.02;
    /** What a hatch gains or loses must fall this far short of what passes through it to mean anything. */
    static final double FALLS_SHORT = 0.95;

    final WorkableMultiblockMachine machine;
    final RecipeLogic logic;
    private final ItemStack icon;
    private final Component name;

    /** The recipe as GregTech scaled it, or the last one between two of them. */
    GTRecipe recipe;
    /** Every tick is one of these three. */
    int worked;
    int waited;
    int idle;
    int ticks;

    private RecipeLogic.Status status;
    private int progress;
    private int duration;
    private long runningTime;

    RunningWatch(WorkableMultiblockMachine machine, ItemStack icon, Component name) {
        this.machine = machine;
        this.logic = machine.getRecipeLogic();
        this.icon = icon;
        this.name = name;
        this.recipe = logic.getLastRecipe();
        remember();
    }

    static RunningWatch of(WorkableMultiblockMachine machine, ItemStack icon, Component name, RecipeCheck recipes) {
        if (machine instanceof LargeBoilerMachine boiler) {
            return new BoilerWatch(boiler, icon, name);
        }
        GTRecipe current = machine.getRecipeLogic().getLastRecipe();
        // A turbine that starts from a standstill makes nothing at all in its first run.
        return machine.getDefinition().isGenerator() || current != null && !current.getOutputEUt().isEmpty() ? new GeneratorWatch(machine, icon, name)
                : new ProcessingWatch(machine, icon, name, recipes);
    }

    private void remember() {
        status = logic.getStatus();
        progress = logic.getProgress();
        duration = logic.getDuration();
        runningTime = logic.getTotalContinuousRunningTime();
    }

    @Override
    public final boolean sample() {
        if (machine.isInValid() || !machine.isFormed()) {
            return false;
        }
        boolean wasActive = status == RecipeLogic.Status.WORKING || status == RecipeLogic.Status.WAITING;
        // GregTech counts the ticks a machine works in a row, but starts over when it finishes and goes idle.
        boolean finished = wasActive && logic.isIdle() && progress + 1 >= duration;
        boolean works = finished || logic.getTotalContinuousRunningTime() > runningTime;
        boolean begins = (logic.isWorking() || logic.isWaiting()) && logic.getProgress() == 0 && (works || !wasActive);
        GTRecipe ran = recipe;
        if (logic.getLastRecipe() != null) {
            recipe = logic.getLastRecipe();
        }
        remember();
        ticks++;
        if (works) {
            worked++;
        } else if (status == RecipeLogic.Status.WAITING) {
            waited++;
        } else {
            idle++;
        }
        sample(works ? ran : null, begins);
        return true;
    }

    /**
     * @param ran    the recipe that made progress in this tick, or null
     * @param begins whether the ingredients of {@link #recipe} were taken in this tick
     */
    abstract void sample(@Nullable GTRecipe ran, boolean begins);

    @Override
    public final MachineReport report() {
        if (ticks == 0) {
            return new MachineReport(icon, name, Component.translatable("frequencylens.machine.status.watching"), List.of(),
                    List.of(), Component.translatable("frequencylens.machine.hint.watching"));
        }
        List<Problem> problems = new ArrayList<>();
        List<Limit> limits = new ArrayList<>();
        List<RecipeMatch> recipes = new ArrayList<>();
        Component status = conclude(problems, limits, recipes);
        problems.addAll(PartCheck.problems(machine));
        return new MachineReport(icon, name, status, problems, recipes,
                Component.translatable("frequencylens.machine.hint.watched"), limits);
    }

    /** Fills in what holds the machine back, worst first, and what each part allows. Returns the status line. */
    abstract Component conclude(List<Problem> problems, List<Limit> limits, List<RecipeMatch> recipes);

    // ---- for the subclasses ----------------------------------------------------------------------

    double share(int count) {
        return ticks == 0 ? 0 : (double) count / ticks;
    }

    /** The recipe before GregTech scaled it to the machine. */
    GTRecipe origin() {
        return RecipeCheck.unscaled(machine, recipe);
    }

    Icon icon() {
        return Icon.of(icon);
    }

    static Component text(String key, Object... args) {
        return Component.translatable("frequencylens.machine.limit." + key, args);
    }

    static Limit limit(Icon icon, String label, Component value, SlotState state) {
        return new Limit(icon, Component.translatable("frequencylens.machine.part." + label), value, state);
    }

    static Component power(double amount) {
        return Component.literal(RecipeCheck.number(Math.round(amount)) + " EU/t");
    }

    static Component percent(double share) {
        // Not "100%" for something that falls just short of it.
        long percent = share < 1 ? Math.min(99, (long) Math.rint(share * 100)) : 100;
        return Component.literal(percent + "%");
    }

    static String rate(double amount) {
        return amount >= 100 || amount == Math.rint(amount) ? RecipeCheck.number(Math.round(amount))
                : String.format(Locale.ROOT, amount < 1 ? "%.2f" : "%.1f", amount);
    }

    static Component time(double ticks) {
        long seconds = Math.max(1, Math.round(ticks / 20));
        return seconds < 120 ? Component.translatable("frequencylens.machine.seconds", seconds)
                : Component.translatable("frequencylens.machine.minutes", Math.round(seconds / 60.0));
    }

    /** The most of a fluid that fits in the empty hatches. {@link Long#MAX_VALUE} when they have no such limit. */
    static long room(WorkableMultiblockMachine machine, IO io, Predicate<FluidStack> fluid) {
        long room = 0;
        for (Object handler : machine.getCapabilitiesFlat(io, FluidRecipeCapability.CAP)) {
            if (handler.getClass() != NotifiableFluidTank.class) {
                return Long.MAX_VALUE; // an ME hatch
            }
            for (CustomFluidTank tank : ((NotifiableFluidTank) handler).getStorages()) {
                if (tank.getFluid().isEmpty() || fluid.test(tank.getFluid())) {
                    room += tank.getCapacity();
                }
            }
        }
        return room;
    }

    /** The smallest hatch of a kind with room for this much, or null when none has. */
    @Nullable
    static MachineDefinition hatchFor(MachineDefinition[] hatches, long amount) {
        for (int tier = 0; tier < hatches.length; tier++) {
            if (hatches[tier] != null
                    && FluidHatchPartMachine.getTankCapacity(FluidHatchPartMachine.INITIAL_TANK_CAPACITY_1X, tier) >= amount) {
                return hatches[tier];
            }
        }
        return null;
    }

    static Icon icon(@Nullable MachineDefinition definition) {
        return definition == null ? Icon.NONE : Icon.of(new ItemStack(definition.getBlock()));
    }

    static Component name(MachineDefinition definition) {
        return definition.getBlock().getName();
    }

    /** The level of something that is filled and emptied, to tell a trend from ups and downs. */
    static class Level {
        /** The peak of every {@link #span} ticks. When there is no more room, two at a time become one. */
        private final long[] peaks = new long[128];
        private int span = 1;
        private int samples;
        long first;
        long last;

        final void start(long amount) {
            first = last = amount;
        }

        final void add(long amount) {
            if (samples == peaks.length * span) {
                for (int i = 0; i < peaks.length; i++) {
                    peaks[i] = i < peaks.length / 2 ? Math.max(peaks[2 * i], peaks[2 * i + 1]) : 0;
                }
                span *= 2;
            }
            last = amount;
            int index = samples++ / span;
            peaks[index] = Math.max(peaks[index], amount);
        }

        private long peak(int from, int to) {
            long peak = 0;
            for (int i = from; i < to; i++) {
                peak = Math.max(peak, peaks[i]);
            }
            return peak;
        }

        final long peak() {
            return Math.max(first, peak(0, peaks.length));
        }

        /** The peak in the first half of the watch so far. */
        final long peakBefore() {
            return Math.max(first, peak(0, samples / 2 / span));
        }

        /** The peak in the second half of the watch so far. */
        final long peakAfter() {
            return peak(samples / 2 / span, peaks.length);
        }

        final long change() {
            return last - first;
        }

        final boolean falls() {
            return change() < 0 && peakAfter() < peakBefore();
        }
    }

    /** What the energy hatches (or for {@link IO#OUT} the dynamo hatches) hold and can pass on. */
    static final class Energy extends Level {
        private final List<IEnergyContainer> hatches = new ArrayList<>();
        /** Volts times amps, all hatches together. */
        long rating;
        /** One amp of every hatch: a dynamo hatch sends on whatever it holds beyond that. */
        long amp;
        long capacity;

        Energy(WorkableMultiblockMachine machine, IO io) {
            for (Object handler : machine.getCapabilitiesFlat(io, EURecipeCapability.CAP)) {
                if (handler instanceof IEnergyContainer container) {
                    hatches.add(container);
                    rating += io == IO.IN ? container.getInputVoltage() * container.getInputAmperage()
                            : container.getOutputVoltage() * container.getOutputAmperage();
                    amp += io == IO.IN ? container.getInputVoltage() : container.getOutputVoltage();
                    capacity += container.getEnergyCapacity();
                }
            }
            start(stored());
        }

        boolean isThere() {
            return !hatches.isEmpty();
        }

        private long stored() {
            return hatches.stream().mapToLong(IEnergyContainer::getEnergyStored).sum();
        }

        void sample() {
            add(stored());
        }
    }

    /** The hatches that hold one fluid. */
    static final class Fluid extends Level {
        private final WorkableMultiblockMachine machine;
        private final IO io;
        private final Predicate<FluidStack> fluid;
        /** The most room there was in hatches with this fluid in them. */
        long capacity;
        /** Whether some of it comes straight from an ME network, whose hatches have no size of their own. */
        boolean fromNetwork;

        Fluid(WorkableMultiblockMachine machine, IO io, Predicate<FluidStack> fluid) {
            this.machine = machine;
            this.io = io;
            this.fluid = fluid;
            start(look());
        }

        private long look() {
            long stored = 0;
            long room = 0;
            for (Object handler : machine.getCapabilitiesFlat(io, FluidRecipeCapability.CAP)) {
                if (!(handler instanceof NotifiableFluidTank tank)) {
                    continue;
                }
                for (int i = 0; i < tank.getTanks(); i++) {
                    FluidStack held = tank.getStorages()[i].getFluid();
                    if (!held.isEmpty() && fluid.test(held)) {
                        stored += held.getAmount();
                        room += tank.getStorages()[i].getCapacity();
                        fromNetwork |= tank.getStorages()[i].getCapacity() == 0;
                    }
                }
            }
            capacity = Math.max(capacity, room);
            return stored;
        }

        void sample() {
            add(look());
        }
    }
}
