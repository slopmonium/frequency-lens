package net.blumonium.frequencylens.compat.gtceu.multiblock;

import com.gregtechceu.gtceu.api.capability.IHPCAComponentHatch;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMaintenanceMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMufflerMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IRotorHolderMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.config.ConfigHolder;
import com.gregtechceu.gtceu.utils.GTTransferUtils;
import net.blumonium.frequencylens.multiblock.MachineReport.Icon;
import net.blumonium.frequencylens.multiblock.MachineReport.Problem;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** What is wrong with a multiblock's hatches and buses themselves, whatever recipe it should run. */
final class PartCheck {
    private static final String[] MAINTENANCE_TOOLS =
            {"wrench", "screwdriver", "soft_mallet", "hard_hammer", "wire_cutter", "crowbar"};

    private static final boolean AE2 = ModList.get().isLoaded("ae2");

    private PartCheck() {
    }

    static List<Problem> problems(IMultiController controller) {
        List<Problem> problems = new ArrayList<>();
        Set<String> told = new HashSet<>(); // a row of hatches with the same problem needs saying once
        for (IMultiPart part : controller.getParts()) {
            Component problem = problem(part);
            if (problem != null && told.add(problem.getString())) {
                problems.add(new Problem(icon(part), problem));
            }
        }
        return problems;
    }

    static Icon icon(IMultiPart part) {
        return Icon.of(new ItemStack(part.self().getBlockState().getBlock()));
    }

    @Nullable
    private static Component problem(IMultiPart part) {
        if (part instanceof IMaintenanceMachine maintenance) {
            return maintenance.hasMaintenanceProblems() && ConfigHolder.INSTANCE.machines.enableMaintenance
                    ? maintenance(maintenance) : null;
        }
        if (part instanceof IMufflerMachine muffler) {
            return muffler.isFrontFaceFree() ? null : text("muffler");
        }
        if (part instanceof IRotorHolderMachine rotor) {
            return !rotor.hasRotor() ? text("no_rotor") : rotor.isFrontFaceFree() ? null : text("rotor_blocked");
        }
        if (part instanceof IHPCAComponentHatch component) {
            return component.isDamaged() ? text("damaged", name(part)) : null;
        }
        if (AE2 && MeParts.isMePart(part)) {
            return MeParts.problem(part);
        }
        return switchedOff(part);
    }

    private static Component maintenance(IMaintenanceMachine maintenance) {
        MutableComponent tools = Component.empty();
        int missing = 0;
        for (int i = 0; i < MAINTENANCE_TOOLS.length; i++) {
            if ((maintenance.getMaintenanceProblems() >> i & 1) == 0) {
                tools.append(missing++ == 0 ? "" : ", ")
                        .append(Component.translatable("frequencylens.tool." + MAINTENANCE_TOOLS[i]));
            }
        }
        return text("maintenance", tools);
    }

    /**
     * A bus that is switched off still works for recipes, but no longer moves things to or from what it faces.
     * That is only worth a line when it faces something, and is empty (or full) because of it.
     */
    @Nullable
    private static Component switchedOff(IMultiPart part) {
        MetaMachine machine = part.self();
        if (part instanceof ItemBusPartMachine bus && !bus.isWorkingEnabled()
                && GTTransferUtils.hasAdjacentItemHandler(machine.getLevel(), machine.getPos(), machine.getFrontFacing())) {
            return switchedOff(part, bus.getInventory().getHandlerIO(), bus.getInventory().isEmpty());
        }
        if (part instanceof FluidHatchPartMachine hatch && !hatch.isWorkingEnabled()
                && GTTransferUtils.hasAdjacentFluidHandler(machine.getLevel(), machine.getPos(), machine.getFrontFacing())) {
            return switchedOff(part, hatch.tank.getHandlerIO(), hatch.tank.isEmpty());
        }
        return null;
    }

    @Nullable
    private static Component switchedOff(IMultiPart part, IO io, boolean empty) {
        return io == IO.IN && empty ? text("input_off", name(part)) : io == IO.OUT && !empty ? text("output_off", name(part)) : null;
    }

    static Component name(IMultiPart part) {
        return part.self().getBlockState().getBlock().getName();
    }

    static Component text(String problem, Object... args) {
        return Component.translatable("frequencylens.machine.problem." + problem, args);
    }
}
