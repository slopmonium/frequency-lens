package net.blumonium.frequencylens.compat.gtceu.multiblock;

import appeng.api.networking.IManagedGridNode;
import com.gregtechceu.gtceu.api.capability.IControllable;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.integration.ae2.machine.MEPatternBufferPartMachine;
import com.gregtechceu.gtceu.integration.ae2.machine.MEPatternBufferProxyPartMachine;
import com.gregtechceu.gtceu.integration.ae2.machine.feature.IGridConnectedMachine;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** GregTech's hatches and buses on an ME network. Only loaded when AE2 is installed. */
final class MeParts {
    private MeParts() {
    }

    static boolean isMePart(IMultiPart part) {
        return part instanceof IGridConnectedMachine || part instanceof MEPatternBufferProxyPartMachine;
    }

    /** These take items and fluids, whatever kind of hatch they count as. */
    static boolean isPatternBuffer(MetaMachine machine) {
        return machine instanceof MEPatternBufferPartMachine || machine instanceof MEPatternBufferProxyPartMachine;
    }

    /** Why a part gets nothing from its network, or passes nothing on to it. */
    @Nullable
    static Component problem(IMultiPart part) {
        if (part instanceof MEPatternBufferProxyPartMachine proxy) {
            MEPatternBufferPartMachine buffer = proxy.getBuffer();
            return buffer == null ? PartCheck.text("me_unlinked", PartCheck.name(part)) : network(buffer);
        }
        Component network = network((IGridConnectedMachine) part);
        return network == null && part instanceof IControllable switchable && !switchable.isWorkingEnabled()
                ? PartCheck.text("me_off", PartCheck.name(part)) : network;
    }

    @Nullable
    private static Component network(IGridConnectedMachine machine) {
        IManagedGridNode node = machine.getMainNode();
        Component name = machine.self().getBlockState().getBlock().getName();
        return !node.isPowered() ? PartCheck.text("me_unpowered", name)
                : !node.isOnline() ? PartCheck.text("me_no_channel", name) : null;
    }
}
