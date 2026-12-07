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
