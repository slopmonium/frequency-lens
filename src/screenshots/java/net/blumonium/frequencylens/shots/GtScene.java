package net.blumonium.frequencylens.shots;

import com.gregtechceu.gtceu.api.capability.ICoverable;
import com.gregtechceu.gtceu.api.capability.forge.GTCapability;
import com.gregtechceu.gtceu.api.cover.CoverBehavior;
import com.gregtechceu.gtceu.api.cover.CoverDefinition;
import com.gregtechceu.gtceu.api.misc.virtualregistry.EntryTypes;
import com.gregtechceu.gtceu.api.misc.virtualregistry.VirtualEnderRegistry;
import com.gregtechceu.gtceu.common.cover.ender.AbstractEnderLinkCover;
import com.gregtechceu.gtceu.common.data.GTCovers;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;
import org.slf4j.Logger;

import java.lang.reflect.Method;

/**
 * Harness helper for GregTech CEu Modern (StarT fork): places machine hulls and tanks carrying Ender Item / Ender
 * Fluid Link covers on chosen channels, and fills the shared virtual storage. Server thread only.
 */
final class GtScene {
    private static final Logger LOG = LogUtils.getLogger();
    static final String WHITE = "FFFFFFFF";
    static final String BLUE = "5555FFFF";
    static final String GREEN = "55FF55FF";

    private GtScene() {
    }

    /** An LV machine hull: takes item link covers. */
    static void hull(ServerLevel level, BlockPos pos) {
        place(level, pos, GTMachines.HULL[1].defaultBlockState());
    }

    /** An LV super tank: fluid link covers need a block with a tank. */
    static void tank(ServerLevel level, BlockPos pos) {
        // Machines take no cover on their front, so face the tank away from the camera (north faces it).
        net.minecraft.world.level.block.state.BlockState state = GTMachines.SUPER_TANK[1].defaultBlockState();
        for (var property : state.getProperties()) {
            if (property instanceof net.minecraft.world.level.block.state.properties.DirectionProperty dir
                    && dir.getPossibleValues().contains(Direction.SOUTH)) {
                state = state.setValue(dir, Direction.SOUTH);
            }
        }
        place(level, pos, state);
    }

    private static void place(ServerLevel level, BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
        level.setBlock(pos.above(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(pos, state, Block.UPDATE_ALL);
    }

    static void itemLink(ServerLevel level, ServerPlayer player, BlockPos pos, Direction side, String channel) {
        cover(level, player, pos, side, GTCovers.ENDER_ITEM_LINK, GTItems.COVER_ENDER_ITEM_LINK.asStack(), channel);
    }

    static void fluidLink(ServerLevel level, ServerPlayer player, BlockPos pos, Direction side, String channel) {
        cover(level, player, pos, side, GTCovers.ENDER_FLUID_LINK, GTItems.COVER_ENDER_FLUID_LINK.asStack(), channel);
    }

    /** An Ender Fluid Link, stopped until {@link #setLinkWorking}: {@code push} moves the tank's fluid into the channel, else out. */
    static void activeFluidLink(ServerLevel level, ServerPlayer player, BlockPos pos, Direction side, String channel,
                                boolean push) {
        fluidLink(level, player, pos, side, channel);
        BlockEntity blockEntity = level.getBlockEntity(pos);
        ICoverable coverable = blockEntity == null ? null
                : blockEntity.getCapability(GTCapability.CAPABILITY_COVERABLE).orElse(null);
        if (coverable != null && coverable.getCoverAtSide(side) instanceof AbstractEnderLinkCover<?> link) {
            link.setIo(push ? com.gregtechceu.gtceu.api.capability.recipe.IO.IN
                    : com.gregtechceu.gtceu.api.capability.recipe.IO.OUT);
        } else {
            LOG.warn("[shots] no fluid link on {} {}", pos, side);
        }
        // A super tank's output side faces away from its front, which is where the link sits: let the
        // link pulling from the channel fill the tank through it.
        if (blockEntity instanceof com.gregtechceu.gtceu.api.machine.IMachineBlockEntity machine
                && machine.getMetaMachine() instanceof com.gregtechceu.gtceu.common.machine.storage.QuantumTankMachine tank) {
            tank.setAllowInputFromOutputSideFluids(true);
        }
    }

    /** An Ender Item Link that works; IN takes from the block into the channel. */
    static void activeItemLink(ServerLevel level, ServerPlayer player, BlockPos pos, Direction side, String channel,
                               com.gregtechceu.gtceu.api.capability.recipe.IO io) {
        itemLink(level, player, pos, side, channel);
        ICoverable coverable = level.getBlockEntity(pos).getCapability(GTCapability.CAPABILITY_COVERABLE).resolve().orElseThrow();
        ((AbstractEnderLinkCover<?>) coverable.getCoverAtSide(side)).setIo(io);
        setLinkWorking(level, pos, side, true);
    }

    /** Puts more into a channel. */
    static void addItems(String channel, ItemStack stack) {
        VirtualEnderRegistry.getInstance().getOrCreateEntry(null, EntryTypes.ENDER_ITEM, "EILink#" + channel)
                .getHandler().insertItem(0, stack, false);
    }

    /** Starts (or stops) the Ender Link on a machine's face. */
    static void setLinkWorking(ServerLevel level, BlockPos pos, Direction side, boolean working) {
        BlockEntity blockEntity = level.getBlockEntity(pos);
        ICoverable coverable = blockEntity == null ? null
                : blockEntity.getCapability(GTCapability.CAPABILITY_COVERABLE).orElse(null);
        if (coverable != null && coverable.getCoverAtSide(side) instanceof AbstractEnderLinkCover<?> link) {
            link.setWorkingEnabled(working);
        }
    }

    /** Fills a machine's tank. */
    static void fill(ServerLevel level, BlockPos pos, Fluid fluid, int amount) {
        BlockEntity blockEntity = level.getBlockEntity(pos);
        int filled = blockEntity == null ? 0 : blockEntity.getCapability(
                        net.minecraftforge.common.capabilities.ForgeCapabilities.FLUID_HANDLER)
                .map(tank -> tank.fill(new FluidStack(fluid, amount),
                        net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE))
                .orElse(0);
        LOG.info("[shots] filled {} with {} mB", pos, filled);
    }

    /** Logs the tanks, their links and the green channel, to see what the Ender Fluid Links are doing. */
    static void logActivityTanks(ServerLevel level, String when, BlockPos in, BlockPos out) {
        int channel = VirtualEnderRegistry.getInstance().getOrCreateEntry(null, EntryTypes.ENDER_FLUID, "EFLink#" + GREEN)
                .getFluidTank().getFluidAmount();
        boolean hooked;
        try {
            com.gregtechceu.gtceu.common.cover.ender.EnderFluidLinkCover.class.getDeclaredField("frequencylens$before");
            hooked = true;
        } catch (NoSuchFieldException e) {
            hooked = false;
        }
        LOG.info("[shots] tanks {}: hook applied {}, channel {} mB, in {} ({}), out {} ({})", when, hooked, channel,
                tankAmount(level, in), linkState(level, in), tankAmount(level, out), linkState(level, out));
    }

    private static int tankAmount(ServerLevel level, BlockPos pos) {
        BlockEntity blockEntity = level.getBlockEntity(pos);
        return blockEntity == null ? -1 : blockEntity.getCapability(
                        net.minecraftforge.common.capabilities.ForgeCapabilities.FLUID_HANDLER)
                .map(tank -> tank.getFluidInTank(0).getAmount()).orElse(-1);
    }

    private static String linkState(ServerLevel level, BlockPos pos) {
        BlockEntity blockEntity = level.getBlockEntity(pos);
        ICoverable coverable = blockEntity == null ? null
                : blockEntity.getCapability(GTCapability.CAPABILITY_COVERABLE).orElse(null);
        if (coverable != null && coverable.getCoverAtSide(Direction.NORTH) instanceof AbstractEnderLinkCover<?> link) {
            return link.getIo() + (link.isWorkingEnabled() ? " working" : " stopped");
        }
        return "no link";
    }

    static void fillItems(String channel, ItemStack stack) {
        VirtualEnderRegistry.getInstance().getOrCreateEntry(null, EntryTypes.ENDER_ITEM, "EILink#" + channel)
                .getHandler().setStackInSlot(0, stack);
    }

    static void fillFluid(String channel, Fluid fluid, int amount) {
        VirtualEnderRegistry.getInstance().getOrCreateEntry(null, EntryTypes.ENDER_FLUID, "EFLink#" + channel)
                .setFluid(new FluidStack(fluid, amount));
    }

    private static void cover(ServerLevel level, ServerPlayer player, BlockPos pos, Direction side,
                              CoverDefinition definition, ItemStack item, String channel) {
        BlockEntity blockEntity = level.getBlockEntity(pos);
        ICoverable coverable = blockEntity == null ? null
                : blockEntity.getCapability(GTCapability.CAPABILITY_COVERABLE).orElse(null);
        if (coverable == null || !coverable.placeCoverOnSide(side, item, definition, player)) {
            LOG.warn("[shots] could not place {} on {} {}", definition, pos, side);
            return;
        }
        CoverBehavior cover = coverable.getCoverAtSide(side);
        if (cover instanceof AbstractEnderLinkCover<?> link) {
            // Stop the cover moving the shared contents into the hull, so the scene stays as built.
            link.setWorkingEnabled(false);
            if (!WHITE.equals(channel)) {
                try {
                    Method setChannel = AbstractEnderLinkCover.class.getDeclaredMethod("setChannelName", String.class);
                    setChannel.setAccessible(true);
                    setChannel.invoke(link, channel);
                } catch (ReflectiveOperationException e) {
                    LOG.warn("[shots] could not set channel", e);
                }
            }
        }
    }
}
