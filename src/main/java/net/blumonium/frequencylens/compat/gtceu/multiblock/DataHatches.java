package net.blumonium.frequencylens.compat.gtceu.multiblock;

import com.gregtechceu.gtceu.api.capability.IDataAccessHatch;
import com.gregtechceu.gtceu.api.capability.IOpticalDataAccessHatch;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IWorkableMultiController;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.blockentity.OpticalPipeBlockEntity;
import com.gregtechceu.gtceu.common.machine.multiblock.part.DataAccessHatchMachine;
import com.gregtechceu.gtceu.common.pipelike.optical.OpticalPipeNet;
import com.gregtechceu.gtceu.common.pipelike.optical.OpticalRoutePath;
import com.gregtechceu.gtceu.utils.ResearchManager;
import net.blumonium.frequencylens.multiblock.MachineReport.Problem;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Research data, in a machine's own hatch or in a data bank at the other end of an optical cable. GregTech asks every
 * data hatch of a machine about every recipe and gives no reason when one refuses. One that reaches no running data bank
 * refuses them all, also those that need no research.
 */
final class DataHatches {
    private DataHatches() {
    }

    /** Hatches that reach no running data bank, which stops a machine whatever the recipe. */
    static void unconnected(IMultiController controller, List<Problem> problems) {
        for (IMultiPart part : controller.getParts()) {
            if (isReceiver(part)) {
                Link link = Link.of(part);
                if (link.problem != null) {
                    problems.add(problem(part, link.problem));
                }
            }
        }
    }

    /** Hatches that refuse {@code recipe}, apart from those that {@link #unconnected} tells about. */
    static void refusing(IMultiController controller, GTRecipe recipe, List<Problem> problems) {
        for (IMultiPart part : controller.getParts()) {
            if (!(part instanceof IDataAccessHatch hatch) || hatch.isCreative() || hatch.isRecipeAvailable(recipe)) {
                continue;
            }
            if (!isReceiver(part)) {
                problems.add(problem(part, holdsResearch(part, new HashSet<>()) ? "research" : "research_empty"));
                continue;
            }
            IMultiController bank = Link.of(part).bank;
            if (bank != null) {
                problems.add(problem(part, holdsResearch(bank) ? "research_bank" : "research_bank_empty"));
            }
        }
    }

    /** Whether a data bank, or one that it is connected to, holds research for any recipe. */
    static boolean holdsResearch(IMultiController bank) {
        return holdsResearch(bank, new HashSet<>());
    }

    private static boolean holdsResearch(IMultiController bank, Set<IMultiController> seen) {
        return seen.add(bank) && bank.getParts().stream().anyMatch(part -> holdsResearch(part, seen));
    }

    private static boolean holdsResearch(IMultiPart part, Set<IMultiController> seen) {
        if (isReceiver(part)) {
            IMultiController bank = Link.of(part).bank;
            return bank != null && holdsResearch(bank, seen);
        }
        if (part instanceof DataAccessHatchMachine hatch) {
            return hatch.isCreative() || holdsResearch(hatch.getDataItems());
        }
        // An add-on's hatch may keep its data elsewhere.
        return part instanceof IDataAccessHatch && !(part instanceof IOpticalDataAccessHatch);
    }

    private static boolean holdsResearch(IItemHandler items) {
        for (int slot = 0; slot < items.getSlots(); slot++) {
            if (ResearchManager.readResearchId(items.getStackInSlot(slot)) != null) {
                return true;
            }
        }
        return false;
    }

    private static boolean isReceiver(IMultiPart part) {
        return part instanceof IOpticalDataAccessHatch optical && !optical.isTransmitter();
    }

    private static Problem problem(IMultiPart part, String key) {
        Component name = PartCheck.name(part);
        return new Problem(PartCheck.icon(part), PartCheck.text(key, name));
    }

    /**
     * Where the cable of a reception hatch leads.
     *
     * @param bank    the running data bank it reaches
     * @param problem why it reaches none
     */
    private record Link(@Nullable IMultiController bank, @Nullable String problem) {
        static Link of(IMultiPart receiver) {
            MetaMachine machine = receiver.self();
            Direction front = machine.getFrontFacing();
            if (machine.getLevel() == null || !(machine.getLevel().getBlockEntity(machine.getPos().relative(front))
                    instanceof OpticalPipeBlockEntity cable) || !cable.isConnected(front.getOpposite())) {
                return new Link(null, "data_no_cable");
            }
            OpticalPipeNet net = cable.getOpticalPipeNet();
            OpticalRoutePath path = net == null ? null : net.getNetData(cable.getPipePos(), front.getOpposite());
            IOpticalDataAccessHatch end = path == null ? null : path.getDataHatch();
            if (end == null || !end.isTransmitter() || !(end instanceof IMultiPart transmitter)) {
                return new Link(null, "data_no_bank");
            }
            if (!transmitter.isFormed()) {
                return new Link(null, "data_bank_broken");
            }
            return transmitter.getControllers().first() instanceof IWorkableMultiController bank
                    && bank.getRecipeLogic().isWorking() ? new Link(bank, null) : new Link(null, "data_bank_stopped");
        }
    }
}
