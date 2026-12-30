package net.blumonium.frequencylens.compat.gtceu.multiblock;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.LargeBoilerMachine;
import net.blumonium.frequencylens.compat.gtceu.adapter.GregTech;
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

/** Finds what keeps a large boiler from making more steam: each degree is worth 1 mB/t at full throttle. */
final class BoilerWatch extends RunningWatch {
    private final LargeBoilerMachine boiler;
    private final FluidStack steam;
    private final Fluid outlet;
    private long made;
    /** Ticks with no room for steam, which the boiler throws away. */
    private int full;

    BoilerWatch(LargeBoilerMachine boiler, ItemStack icon, Component name) {
        super(boiler, icon, name);
        this.boiler = boiler;
        steam = new FluidStack(GregTech.adapter().boilerOutput(boiler), 1000);
        outlet = new Fluid(boiler, IO.OUT, held -> held.isFluidEqual(steam));
    }

    @Override
    void sample(@Nullable GTRecipe ran, boolean begins) {
        outlet.sample(late());
        made += boiler.getCurrentTemperature() * boiler.getThrottle() / 100;
        if (outlet.capacity > 0 && outlet.last >= outlet.capacity) {
            full++;
        }
    }

    @Override
    Component conclude(List<Problem> problems, List<Limit> limits, List<RecipeMatch> recipes) {
        int hottest = boiler.getMaxTemperature();
        double hot = (double) boiler.getCurrentTemperature() / Math.max(1, hottest);
        boolean pauses = share(idle + waited) >= NEGLIGIBLE;
        boolean cold = hot < 1 - NEGLIGIBLE;
        boolean stuck = share(full) >= NEGLIGIBLE;
        // GregTech makes the steam of five ticks at once.
        long batch = (long) hottest * boiler.getThrottle() * LargeBoilerMachine.TICKS_PER_STEAM_GENERATION / 100;
        long room = room(boiler, IO.OUT, held -> held.isFluidEqual(steam));
        boolean small = room < batch;
        if (small) {
            MachineDefinition better = hatchFor(GTMachines.FLUID_EXPORT_HATCH, batch);
            problems.add(new Problem(Icon.of(steam), text(better == null ? "steam_hatches" : "steam_hatch", RecipeCheck.number(batch),
                    RecipeCheck.number(room), better == null ? "" : name(better))));
        } else if (stuck) {
            problems.add(new Problem(Icon.of(steam), text("steam_full")));
        }
        if (pauses) {
            problems.add(new Problem(icon(), text("boiler_fuel", percent(share(idle + waited)))));
        } else if (cold) {
            problems.add(new Problem(icon(), text("boiler_cold", percent(hot),
                    time((hottest - boiler.getCurrentTemperature()) / (double) Math.max(1, boiler.heatSpeed)))));
        }
        if (boiler.getThrottle() < 100) {
            problems.add(new Problem(icon(), text("throttle", percent(boiler.getThrottle() / 100.0))));
        }
        if (problems.isEmpty()) {
            problems.add(new Problem(icon(), text("boiler_best")));
        }
        limits.add(limit(icon(), "heat", percent(hot), cold ? SlotState.MISSING : SlotState.OK));
        limits.add(limit(icon(), "throttle", percent(boiler.getThrottle() / 100.0),
                boiler.getThrottle() < 100 ? SlotState.MISSING : SlotState.OK));
        limits.add(limit(Icon.of(steam), "steam", small ? Component.literal(rate((double) room / LargeBoilerMachine.TICKS_PER_STEAM_GENERATION) + " mB/t") : Component.translatable(stuck ? "frequencylens.machine.full"
                : "frequencylens.machine.keeps_up"), stuck || small ? SlotState.MISSING : SlotState.OK));
        return Component.translatable("frequencylens.machine.status.steam",
                RecipeCheck.number(Math.round((double) made / Math.max(1, ticks))), RecipeCheck.number(hottest));
    }
}
