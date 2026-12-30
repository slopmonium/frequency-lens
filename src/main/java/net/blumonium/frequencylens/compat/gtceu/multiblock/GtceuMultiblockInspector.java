package net.blumonium.frequencylens.compat.gtceu.multiblock;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.common.machine.owner.MachineOwner;
import net.blumonium.frequencylens.compat.gtceu.adapter.GregTech;
import net.blumonium.frequencylens.multiblock.MultiblockInspector;
import net.blumonium.frequencylens.multiblock.StructureReport;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * GregTech CEu Modern multiblocks. Only loaded when GregTech is installed (see {@code Multiblocks}).
 *
 * <p>Everything here reads the machine and simulates; nothing changes it. In particular GregTech's recipe
 * modifiers are never run, because some of them spend energy (fusion start-up, "EU to start" recipes).
 */
public final class GtceuMultiblockInspector implements MultiblockInspector {
    private final StructureCheck structures;
    private final RecipeCheck recipes;

    private GtceuMultiblockInspector(StructureCheck structures, RecipeCheck recipes) {
        this.structures = structures;
        this.recipes = recipes;
    }

    /** Null when there is no adapter for the installed GregTech. */
    @Nullable
    public static MultiblockInspector create() throws ReflectiveOperationException {
        return !GregTech.isSupported() ? null : new GtceuMultiblockInspector(new StructureCheck(), new RecipeCheck());
    }

    @Nullable
    private static MetaMachine machine(Level level, BlockPos pos) {
        return level.isLoaded(pos) && level.getBlockEntity(pos) instanceof IMachineBlockEntity blockEntity
                ? blockEntity.getMetaMachine() : null;
    }

    @Nullable
    private static IMultiController controller(Level level, BlockPos pos) {
        return machine(level, pos) instanceof IMultiController controller ? controller : null;
    }

    @Override
    public boolean isMachine(Level level, BlockPos pos) {
        return machine(level, pos) != null;
    }

    @Override
    @Nullable
    public BlockPos controllerAt(Level level, BlockPos pos) {
        MetaMachine machine = machine(level, pos);
        if (machine instanceof IMultiController) {
            return pos;
        }
        if (machine instanceof IMultiPart part) {
            for (IMultiController controller : part.getControllers()) {
                return controller.self().getPos();
            }
        }
        return null;
    }

    @Override
    public boolean isFormed(Level level, BlockPos pos) {
        IMultiController controller = controller(level, pos);
        return controller != null && controller.isFormed();
    }

    @Override
    public Component name(Level level, BlockPos pos) {
        return level.getBlockState(pos).getBlock().getName();
    }

    @Override
    @Nullable
    public StructureReport inspectStructure(ServerLevel level, BlockPos pos, ServerPlayer player) {
        IMultiController controller = controller(level, pos);
        return controller == null || controller.isFormed() ? null
                : structures.check(controller, level, name(level, pos), player.blockPosition());
    }

    @Override
    public MachineResult inspectMachine(ServerLevel level, BlockPos pos, ServerPlayer player) {
        IMultiController controller = controller(level, pos);
        if (controller == null) {
            return MachineResult.message(Component.translatable("message.frequencylens.multiblock.not_controller")
                    .withStyle(ChatFormatting.GRAY));
        }
        // The report lists what is in the hatches, so follow GregTech's rule on who may open the machine.
        if (!MachineOwner.canOpenOwnerMachine(player, controller.self())) {
            return MachineResult.message(Component.translatable("message.frequencylens.multiblock.not_owner")
                    .withStyle(ChatFormatting.RED));
        }
        return recipes.check(controller, name(level, pos));
    }
}
