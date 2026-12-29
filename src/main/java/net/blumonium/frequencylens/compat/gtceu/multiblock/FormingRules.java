package net.blumonium.frequencylens.compat.gtceu.multiblock;

import com.gregtechceu.gtceu.api.capability.IObjectHolder;
import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.trait.RecipeHandlerList;
import com.gregtechceu.gtceu.api.pattern.MultiblockState;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.ActiveTransformerMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.LargeMinerMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.PowerSubstationMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.research.ResearchStationMachine;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * Rules some machines check after their pattern has matched. Breaking one, the structure silently comes apart
 * again although every block is right.
 */
final class FormingRules {
    private FormingRules() {
    }

    /** @param state the result of matching the controller's pattern */
    static List<Component> broken(IMultiController controller, MultiblockState state) {
        List<Component> broken = new ArrayList<>();
        Set<IMultiPart> parts = state.getMatchContext().getOrCreate("parts", Collections::emptySet);
        if (controller instanceof ActiveTransformerMachine) {
            if (!hasEnergy(parts, IO.IN)) {
                broken.add(note("needs_input"));
            }
            if (!hasEnergy(parts, IO.OUT)) {
                broken.add(note("needs_dynamo"));
            }
        } else if (controller instanceof ResearchStationMachine) {
            Direction towards = controller.self().getFrontFacing().getOpposite();
            for (IMultiPart part : parts) {
                if (part instanceof IObjectHolder holder && holder.getFrontFacing() != towards) {
                    broken.add(note("object_holder", Component.translatable("frequencylens.side." + towards.getName())));
                }
            }
        } else if (controller instanceof LargeMinerMachine) {
            Direction up = controller.self().getUpwardsFacing();
            if (up != Direction.NORTH && up != Direction.SOUTH) {
                broken.add(note("sideways"));
            }
        } else if (controller instanceof PowerSubstationMachine && state.getMatchContext().entrySet().stream()
                .noneMatch(entry -> entry.getKey().startsWith(PowerSubstationMachine.PMC_BATTERY_HEADER))) {
            broken.add(note("no_battery"));
        }
        return broken;
    }

    private static boolean hasEnergy(Set<IMultiPart> parts, IO io) {
        for (IMultiPart part : parts) {
            for (RecipeHandlerList handlers : part.getRecipeHandlers()) {
                if (handlers.getHandlerIO().support(io) && !handlers.getCapability(EURecipeCapability.CAP).isEmpty()) {
                    return true;
                }
            }
        }
        return false;
    }

    private static Component note(String key, Object... args) {
        return Component.translatable("frequencylens.multiblock.note." + key, args);
    }
}
