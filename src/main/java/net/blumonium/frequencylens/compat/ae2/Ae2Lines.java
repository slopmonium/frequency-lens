package net.blumonium.frequencylens.compat.ae2;

import appeng.api.networking.IInWorldGridNodeHost;
import appeng.api.parts.IPart;
import appeng.api.parts.IPartHost;
import appeng.helpers.patternprovider.PatternProviderLogicHost;
import appeng.parts.automation.ExportBusPart;
import appeng.parts.automation.ImportBusPart;
import appeng.parts.storagebus.StorageBusPart;
import net.blumonium.frequencylens.line.LineNode;
import net.blumonium.frequencylens.line.LineProvider.Mover;
import net.blumonium.frequencylens.line.LineProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Applied Energistics 2: a line ends at an ME network. Pipes count what they bring to one or take from it; what the
 * network moves by itself isn't known.
 */
public final class Ae2Lines implements LineProvider {
    private static final List<Mover> GIVES = List.of(new Mover(true, false, 0), new Mover(true, true, 0));
    private static final List<Mover> TAKES = List.of(new Mover(false, false, 0), new Mover(false, true, 0));

    private Ae2Lines() {
    }

    public static LineProvider create() {
        // Touch the classes now, so an AE2 version with a different API fails here and not later.
        IInWorldGridNodeHost.class.getName();
        PatternProviderLogicHost.class.getName();
        ExportBusPart.class.getName();
        ImportBusPart.class.getName();
        StorageBusPart.class.getName();
        return new Ae2Lines();
    }

    @Override
    @Nullable
    public LineNode node(ServerLevel level, ServerPlayer player, BlockPos pos, BlockEntity block) {
        if (block instanceof IPartHost host) {
            for (Direction side : Direction.values()) {
                IPart part = host.getPart(side);
                if (part != null) {
                    ItemStack icon = new ItemStack(part.getPartItem().asItem());
                    return LineNode.end(pos, null, icon, icon.getHoverName(), false);
                }
            }
            return LineNode.end(pos, null, ItemStack.EMPTY, Component.translatable("frequencylens.line.me_network"), false);
        }
        return !(block instanceof IInWorldGridNodeHost) ? null : LineNode.end(pos, null,
                new ItemStack(block.getBlockState().getBlock()), block.getBlockState().getBlock().getName(), false);
    }

    @Override
    public List<Mover> movers(ServerLevel level, BlockPos pos, BlockEntity block, Direction side) {
        if (block instanceof PatternProviderLogicHost) {
            return GIVES;
        }
        IPart part = block instanceof IPartHost host ? host.getPart(side) : null;
        return part instanceof ExportBusPart || part instanceof PatternProviderLogicHost ? GIVES
                : part instanceof ImportBusPart ? TAKES
                : part instanceof StorageBusPart ? List.of(GIVES.get(0), GIVES.get(1), TAKES.get(0), TAKES.get(1)) : List.of();
    }
}
