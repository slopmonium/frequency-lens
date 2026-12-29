package net.blumonium.frequencylens.compat.gtceu.multiblock;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.fluids.store.FluidStorageKeys;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IRotorHolderMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.generator.LargeCombustionEngineMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.generator.LargeTurbineMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.RotorHolderPartMachine;
import net.blumonium.frequencylens.multiblock.MachineReport.Icon;
import net.blumonium.frequencylens.multiblock.MachineReport.Limit;
import net.blumonium.frequencylens.multiblock.MachineReport.Problem;
import net.blumonium.frequencylens.multiblock.MachineReport.RecipeMatch;
import net.blumonium.frequencylens.multiblock.MachineReport.SlotState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Finds what keeps a generator from making more power. Fuel goes in, the rotor or engine turns it into EU, the
 * dynamo hatch sends that out and something has to take it; each step allows so many EU/t, and the lowest wins.
 *
 * <p>Turbines and combustion engines burn as many batches of fuel at once as their size calls for, so the
 * input hatches must hold all of those together. With less they burn fewer: turbines go down by halves.
 */
final class GeneratorWatch extends RunningWatch {
    /** What oxygen makes of a large combustion engine's output, and liquid oxygen of an extreme one's. */
    private static final int OXYGEN_BOOST = 3;
    private static final int LIQUID_OXYGEN_BOOST = 4;
    private static final int WORN_PERCENT = 10;

    private final Energy dynamo;
    /** The first fluid the recipe burns, or null for solid fuel. */
    @Nullable
    private final Need fuel;
    @Nullable
    private final Fluid tank;

    private long made;
    private long mostMade;
    private long burned;
    /** Ticks without work, or with less, because the dynamo hatch had no room; and without because fuel had run out. */
    private int blocked;
    private int starved;
    /** Ticks with work, but on fewer batches than it could burn because there wasn't fuel for more. */
    private int reduced;
    /** What this run burned fewer batches for, when it did. */
    private boolean lacksFuel;
    private boolean lacksRoom;
    private int boosted;

    GeneratorWatch(WorkableMultiblockMachine machine, ItemStack icon, Component name) {
        super(machine, icon, name);
        dynamo = new Energy(machine, IO.OUT);
        fuel = Need.inputs(origin()).stream().filter(need -> need.fluid() != null && !need.perTick()).findFirst().orElse(null);
        tank = fuel == null ? null : new Fluid(machine, IO.IN, fuel::accepts);
    }

    /** What one batch of fuel makes in a tick. */
    private long base() {
        return Math.max(1, origin().getOutputEUt().getTotalEU());
    }

    /** As in GregTech's recipe modifiers for the two; the most batches at once. 0 when it isn't known. */
    private long batches(boolean oxygen) {
        if (machine instanceof LargeTurbineMachine turbine) {
            return (turbine.getOverclockVoltage() + base() - 1) / base();
        }
        return machine instanceof LargeCombustionEngineMachine engine
                ? GTValues.V[engine.getTier()] * (oxygen ? 2 : 1) / base() : 0;
    }

    /** With oxygen if there was any while it was watched. */
    private long batches() {
        return batches(boosted > 0);
    }

    private static boolean isBoosted(LargeCombustionEngineMachine engine) {
        return engine.getOverclockVoltage() > GTValues.V[engine.getTier()];
    }

    /** What the machine makes with as much fuel as it can use. */
    private long rated() {
        if (machine instanceof LargeTurbineMachine turbine && turbine.getOverclockVoltage() > 0) {
            return turbine.getOverclockVoltage();
        }
        if (machine instanceof LargeCombustionEngineMachine engine) {
            double boost = boosted == 0 ? 1 : engine.getTier() > GTValues.EV ? 2 : 1.5;
            return Math.round(batches() * base() * boost);
        }
        return mostMade;
    }

    @Override
    void sample(@Nullable GTRecipe ran, boolean begins) {
        dynamo.sample(late());
        if (tank != null) {
            tank.sample(late());
        }
        if (begins && fuel != null) {
            long burns = 0;
            for (Need need : Need.inputs(recipe)) {
                if (need.fluid() != null && !need.perTick() && !need.icon().fluid().isEmpty()
                        && fuel.accepts(need.icon().fluid())) {
                    burns += need.amount();
                }
            }
            burned += burns;
            // The machine burns less when it can't have full batches, or has no room for what they make.
            boolean oxygen = machine instanceof LargeCombustionEngineMachine engine && isBoosted(engine);
            boolean fewer = recipe.parallels < batches(oxygen);
            lacksFuel = fewer && tank.last + burns < batches(oxygen) * fuel.amount();
            lacksRoom = fewer && !lacksFuel && dynamo.capacity - dynamo.last < batches(oxygen) * base() + dynamo.rating;
        }
        if (machine instanceof LargeCombustionEngineMachine engine && isBoosted(engine)) {
            boosted++;
        }
        if (ran != null) {
            long makes = ran.getOutputEUt().getTotalEU();
            made += makes;
            mostMade = Math.max(mostMade, makes);
            if (lacksFuel) {
                reduced++;
            } else if (lacksRoom) {
                blocked++;
            }
        } else if (dynamo.capacity - dynamo.last < recipe.getOutputEUt().getTotalEU() + dynamo.rating) {
            blocked++; // the hatch may have sent some on since the machine tried
        } else if (tank != null && tank.last < fuel.amount()) {
            starved++;
        }
    }

    @Override
    Component conclude(List<Problem> problems, List<Limit> limits, List<RecipeMatch> recipes) {
        double makes = (double) made / Math.max(1, ticks);
        long rated = Math.max(1, Math.max(rated(), Math.round(makes)));
        double sent = Math.max(0, (double) (made - dynamo.change()) / Math.max(1, ticks));

        // What each step allows; more than rated when it keeps up.
        boolean fills = dynamo.change() > dynamo.rating && dynamo.peakAfter > dynamo.peakBefore && sent < makes * FALLS_SHORT;
        boolean stuck = dynamo.isThere() && (share(blocked) >= NEGLIGIBLE || fills);
        boolean smallDynamo = dynamo.isThere() && dynamo.rating < rated;
        double taken = stuck && !(smallDynamo && sent >= dynamo.rating * 0.9) ? sent : Double.MAX_VALUE;
        double sends = dynamo.isThere() ? dynamo.rating : Double.MAX_VALUE;
        double holds = tank == null || batches() == 0 || tank.fromNetwork || tank.capacity == 0 ? Double.MAX_VALUE : held(rated);
        double arrives = arrives(rated, holds);
        double lowest = Math.min(Math.min(taken, sends), Math.min(holds, arrives));

        IRotorHolderMachine rotor = rotor();
        boolean slowRotor = rotor != null && rotor.getRotorSpeed() < rotor.getMaxRotorHolderSpeed();
        boolean steady = share(worked) >= 1 - NEGLIGIBLE;
        if (slowRotor && steady) {
            problems.add(spin(rotor, "spin", time(rotor.getMaxRotorHolderSpeed() - rotor.getRotorSpeed())));
        }
        SlotState source = SlotState.OK;
        if (lowest < rated * (1 - NEGLIGIBLE)) {
            problems.add(lowest == taken ? taken(sent) : lowest == holds ? smallHatch() : lowest == arrives ? shortOfFuel(rated)
                    : new Problem(dynamoIcon(), text("dynamo", power(dynamo.rating), power(rated), dynamoFor(rated))));
        } else {
            source = source(rated, problems);
        }
        if (slowRotor && !steady) {
            problems.add(spin(rotor, "spin_pauses"));
        }
        if (rotor != null && rotor.getRotorDurabilityPercent() <= WORN_PERCENT) {
            problems.add(new Problem(Icon.of(rotor.getRotorStack().copy()), text("worn", rotor.getRotorDurabilityPercent())));
        }

        limits.add(limit(rotor != null ? PartCheck.icon(rotor) : icon(), rotor != null ? "rotor"
                : machine instanceof LargeCombustionEngineMachine ? "engine" : "generator", power(rated), source));
        if (slowRotor) {
            limits.add(limit(Icon.of(rotor.getRotorStack().copy()), "speed", power(rated * speedShare(rotor)), SlotState.SHORT));
        }
        if (fuel != null) {
            limits.add(row(fuel.icon(), "fuel", arrives, rated, lowest));
            if (batches() > 0) {
                limits.add(row(inputHatch(), "input_hatch", holds, rated, lowest));
            }
        }
        if (dynamo.isThere()) {
            limits.add(row(dynamoIcon(), "dynamo", sends, rated, lowest));
            limits.add(row(Icon.of(ChemicalHelper.get(TagPrefix.cableGtSingle, GTMaterials.Copper)), "taken", taken, rated, lowest));
        }
        return Component.translatable("frequencylens.machine.status.makes", RecipeCheck.number(Math.round(makes)),
                RecipeCheck.number(rated));
    }

    private static Limit row(Icon icon, String label, double allows, double rated, double lowest) {
        SlotState state = allows >= rated * (1 - NEGLIGIBLE) ? SlotState.OK : allows == lowest ? SlotState.MISSING : SlotState.SHORT;
        return limit(icon, label, allows == Double.MAX_VALUE ? Component.translatable("frequencylens.machine.keeps_up")
                : power(allows), state);
    }

    // ---- fuel ------------------------------------------------------------------------------------

    /** What the machine makes on a full input hatch. */
    private double held(long rated) {
        long wanted = batches();
        if (tank.capacity >= wanted * fuel.amount()) {
            return (double) rated * tank.capacity / (wanted * fuel.amount());
        }
        long burns = wanted;
        if (machine instanceof LargeTurbineMachine) {
            while (burns > 1 && burns * fuel.amount() > tank.capacity) {
                burns /= 2;
            }
            return Math.min(rated, burns * base());
        }
        return (double) rated * (tank.capacity / fuel.amount()) / wanted;
    }

    private double arriving() {
        return Math.max(0, (double) (burned + tank.change()) / Math.max(1, ticks));
    }

    /** Fuel burned in a tick at full output. */
    private double burnsAtMost() {
        return (double) Math.max(1, batches()) * fuel.amount() / Math.max(1, recipe.duration);
    }

    private boolean runsLow() {
        return share(starved + reduced) >= NEGLIGIBLE;
    }

    private double arrives(long rated, double holds) {
        if (tank == null) {
            return Double.MAX_VALUE;
        }
        boolean dries = tank.falls() && arriving() < FALLS_SHORT * burned / Math.max(1, ticks)
                && -tank.change() >= Math.max(1, batches()) * fuel.amount();
        if (!runsLow() && !dries || holds < rated && !dries && share(starved) < NEGLIGIBLE) {
            return Double.MAX_VALUE;
        }
        // An idle machine that is fed in full now and then still counts what it lost.
        double most = batches() == 0 ? (double) made / Math.max(1, ticks) : rated * arriving() / burnsAtMost();
        return Math.min(most, rated * (1 - NEGLIGIBLE) - 1);
    }

    private Problem shortOfFuel(long rated) {
        Component batch = fuel.describeAmount(Math.max(1, batches()) * fuel.amount());
        if (runsLow() && tank.fromNetwork) {
            return new Problem(fuel.icon(), text("fuel_network", fuel.name(), batch, fuel.describeAmount(tank.peak())));
        }
        if (runsLow() && tank.capacity > 0 && tank.peak() >= tank.capacity * 0.9) {
            return new Problem(inputHatch(), text("fuel_bursts", fuel.name(), fuel.describeAmount(tank.capacity), batch));
        }
        if (batches() == 0) {
            return new Problem(fuel.icon(), text("fuel_pauses", fuel.name(), percent(share(starved))));
        }
        String arrives = rate(arriving());
        String burns = rate(burnsAtMost());
        if (!runsLow()) {
            double loss = (double) -tank.change() / ticks;
            return new Problem(fuel.icon(), text("fuel_dries", fuel.name(), arrives, burns, time(tank.last / loss)));
        }
        return new Problem(fuel.icon(), text("fuel", fuel.name(), arrives, burns));
    }

    private Problem smallHatch() {
        long batch = batches() * fuel.amount();
        MachineDefinition better = hatchFor(batch);
        Object[] args = {fuel.name(), fuel.describeAmount(batch), fuel.describeAmount(tank.capacity),
                better == null ? "" : name(better)};
        return new Problem(inputHatch(), text(better == null ? "input_hatches" : "input_hatch", args));
    }

    @Nullable
    private static MachineDefinition hatchFor(long amount) {
        for (int tier = 0; tier < GTMachines.FLUID_IMPORT_HATCH.length; tier++) {
            if (GTMachines.FLUID_IMPORT_HATCH[tier] != null
                    && FluidHatchPartMachine.getTankCapacity(FluidHatchPartMachine.INITIAL_TANK_CAPACITY_1X, tier) >= amount) {
                return GTMachines.FLUID_IMPORT_HATCH[tier];
            }
        }
        return null;
    }

    /** The hatch with the fuel in it, or else the first one. */
    private Icon inputHatch() {
        Icon first = Icon.NONE;
        for (IMultiPart part : machine.getParts()) {
            if (part instanceof FluidHatchPartMachine hatch && hatch.tank.getHandlerIO() == IO.IN) {
                for (int i = 0; i < hatch.tank.getTanks(); i++) {
                    if (fuel.accepts(hatch.tank.getStorages()[i].getFluid())) {
                        return PartCheck.icon(part);
                    }
                }
                first = first.isEmpty() ? PartCheck.icon(part) : first;
            }
        }
        return first;
    }

    // ---- the rotor or engine ---------------------------------------------------------------------

    @Nullable
    private IRotorHolderMachine rotor() {
        for (IMultiPart part : machine.getParts()) {
            if (part instanceof IRotorHolderMachine rotor && rotor.hasRotor()) {
                return rotor;
            }
        }
        return null;
    }

    /** As in LargeTurbineMachine#productionBoost. */
    private static double speedShare(IRotorHolderMachine rotor) {
        return Math.pow(Math.min(1, (double) rotor.getRotorSpeed() / Math.max(1, rotor.getMaxRotorHolderSpeed())), 2);
    }

    private static Problem spin(IRotorHolderMachine rotor, String key, Object... args) {
        Object[] all = new Object[args.length + 2];
        all[0] = percent((double) rotor.getRotorSpeed() / Math.max(1, rotor.getMaxRotorHolderSpeed()));
        all[1] = percent(speedShare(rotor));
        System.arraycopy(args, 0, all, 2, args.length);
        return new Problem(Icon.of(rotor.getRotorStack().copy()), text(key, all));
    }

    /** Every other step keeps up, so the machine itself is the limit: says how to raise it. */
    private SlotState source(long rated, List<Problem> problems) {
        IRotorHolderMachine rotor = rotor();
        if (machine instanceof LargeTurbineMachine && rotor != null) {
            MachineDefinition better = rotor instanceof RotorHolderPartMachine holder
                    && holder.getTier() + 1 < GTMachines.ROTOR_HOLDER.length ? GTMachines.ROTOR_HOLDER[holder.getTier() + 1] : null;
            Icon icon = PartCheck.icon(rotor);
            if (better == null) {
                problems.add(new Problem(icon, text("rotor_best_holder", rotor.getRotorPower())));
            } else {
                problems.add(new Problem(icon, text("rotor", name(better), rotor.getRotorPower())));
                next(rated * 2, 2, problems);
            }
            return SlotState.MISSING;
        }
        if (machine instanceof LargeCombustionEngineMachine engine) {
            boolean extreme = engine.getTier() > GTValues.EV;
            int factor = extreme ? LIQUID_OXYGEN_BOOST : OXYGEN_BOOST;
            FluidStack oxygen = extreme ? GTMaterials.Oxygen.getFluid(FluidStorageKeys.LIQUID, 1000) : GTMaterials.Oxygen.getFluid(1000);
            if (!engine.isBoostAllowed()) {
                problems.add(new Problem(dynamoIcon(), text("engine_dynamo", oxygen.getDisplayName(), factor,
                        dynamoFor(GTValues.V[engine.getTier() + 1]))));
                return SlotState.MISSING;
            }
            if (boosted < ticks * (1 - NEGLIGIBLE)) {
                problems.add(new Problem(Icon.of(oxygen), text(boosted == 0 ? "engine_oxygen" : "engine_oxygen_short",
                        oxygen.getDisplayName(), extreme ? 4 : 1, factor, percent(share(boosted)))));
                return SlotState.MISSING;
            }
            problems.add(new Problem(icon(), text("engine_best")));
            return SlotState.OK;
        }
        problems.add(new Problem(icon(), text("generator_best")));
        return SlotState.OK;
    }

    /** What would hold the machine back once it can make {@code output} by burning {@code times} as much. */
    private void next(long output, int times, List<Problem> problems) {
        if (dynamo.isThere() && dynamo.rating < output) {
            problems.add(new Problem(dynamoIcon(), text("next_dynamo", power(dynamo.rating), dynamoFor(output))));
        }
        if (fuel != null && !tank.fromNetwork && tank.capacity > 0 && tank.capacity < batches() * times * fuel.amount()) {
            MachineDefinition better = hatchFor(batches() * times * fuel.amount());
            problems.add(new Problem(inputHatch(), better == null ? text("next_input_hatches")
                    : text("next_input_hatch", fuel.describeAmount(batches() * times * fuel.amount()), name(better))));
        }
    }

    // ---- the dynamo hatch ------------------------------------------------------------------------

    private Problem taken(double sent) {
        for (IMultiPart part : machine.getParts()) {
            if (part instanceof EnergyHatchPartMachine hatch && !hatch.isWorkingEnabled()
                    && PartNames.isDynamo(part.self().getBlockState().getBlock())) {
                return new Problem(PartCheck.icon(part), text("dynamo_off", PartCheck.name(part)));
            }
        }
        return new Problem(dynamoIcon(), sent < 1 ? text("taken_none") : text("taken", power(sent)));
    }

    private Icon dynamoIcon() {
        return machine.getParts().stream().filter(part -> PartNames.isDynamo(part.self().getBlockState().getBlock()))
                .findFirst().map(PartCheck::icon).orElse(Icon.NONE);
    }

    /** The smallest dynamo hatch that sends this much. */
    private static Component dynamoFor(long power) {
        MachineDefinition[][] kinds = {GTMachines.ENERGY_OUTPUT_HATCH, GTMachines.ENERGY_OUTPUT_HATCH_4A,
                GTMachines.ENERGY_OUTPUT_HATCH_16A};
        int[] amps = {2, 4, 16};
        MachineDefinition best = null;
        long least = Long.MAX_VALUE;
        for (int kind = 0; kind < kinds.length; kind++) {
            for (int tier = 0; tier < kinds[kind].length && tier < GTValues.V.length; tier++) {
                long sends = GTValues.V[tier] * amps[kind];
                if (kinds[kind][tier] != null && sends >= power && sends < least) {
                    best = kinds[kind][tier];
                    least = sends;
                }
            }
        }
        return best == null ? Component.translatable("frequencylens.part.output_laser") : name(best);
    }
}
