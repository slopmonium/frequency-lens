package net.blumonium.frequencylens.item;

import net.blumonium.frequencylens.FrequencyLens;
import net.blumonium.frequencylens.multiblock.MachineWatcher;
import net.blumonium.frequencylens.multiblock.MultiblockInspector;
import net.blumonium.frequencylens.multiblock.Multiblocks;
import net.blumonium.frequencylens.multiblock.StructureWatcher;
import net.blumonium.frequencylens.network.LensNetwork;
import net.blumonium.frequencylens.network.MachineReportPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Finds out what is wrong with a GregTech multiblock: outlines the blocks that keep it from forming, or
 * shows what a formed one lacks to run the recipe closest to what its hatches hold. A machine that is running
 * is watched for a while, to find what keeps it from doing more.
 */
public class MultiblockLensItem extends Item {
    /** Looking through every recipe takes a few milliseconds, so a held-down button only does it twice a second. */
    private static final int COOLDOWN_TICKS = 10;

    public MultiblockLensItem(Properties properties) {
        super(properties);
    }

    public static boolean isHeldBy(Player player) {
        return player.getMainHandItem().getItem() instanceof MultiblockLensItem
                || player.getOffhandItem().getItem() instanceof MultiblockLensItem;
    }

    /** Runs before the machine's own click handling, which would open its screen. */
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        MultiblockInspector inspector = Multiblocks.inspector();
        if (inspector == null || !inspector.isMachine(level, pos)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (!(context.getPlayer() instanceof ServerPlayer player) || player.getCooldowns().isOnCooldown(this)) {
            return InteractionResult.CONSUME;
        }
        player.getCooldowns().addCooldown(this, COOLDOWN_TICKS);
        BlockPos controller = inspector.controllerAt(level, pos);
        if (controller == null) {
            tell(player, Component.translatable("message.frequencylens.multiblock.not_controller")
                    .withStyle(ChatFormatting.GRAY));
            return InteractionResult.CONSUME;
        }
        try {
            inspect(player, inspector, controller);
        } catch (RuntimeException | LinkageError e) {
            // A machine from an add-on can do unusual things: say so instead of taking the server down.
            FrequencyLens.LOGGER.error("Could not inspect the multiblock at {}", controller, e);
            tell(player, Component.translatable("message.frequencylens.multiblock.failed")
                    .withStyle(ChatFormatting.RED));
        }
        return InteractionResult.CONSUME;
    }

    private static void inspect(ServerPlayer player, MultiblockInspector inspector, BlockPos controller) {
        if (StructureWatcher.start(player, inspector, controller)) {
            MachineWatcher.stop(player);
            player.level().playSound(null, controller, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS,
                    1.0F, 0.8F);
            return;
        }
        MultiblockInspector.MachineResult result = inspector.inspectMachine(player.serverLevel(), controller, player);
        if (result.observation() != null) {
            if (!MachineWatcher.isWatching(player, controller)) {
                MachineWatcher.start(player, controller, inspector.name(player.level(), controller), result.observation());
            }
            return;
        }
        MachineWatcher.stop(player);
        if (result.report() != null) {
            LensNetwork.sendTo(player, new MachineReportPacket(result.report()));
        } else if (result.message() != null) {
            tell(player, result.message());
        }
    }

    /** Sneak + right-click clears the highlights. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer serverPlayer) {
            if (Multiblocks.inspector() == null) {
                tell(serverPlayer, Component.translatable("message.frequencylens.multiblock.no_gregtech")
                        .withStyle(ChatFormatting.RED));
            } else if (player.isShiftKeyDown() && (StructureWatcher.stop(serverPlayer) | MachineWatcher.stop(serverPlayer))) {
                tell(serverPlayer, Component.translatable("message.frequencylens.multiblock.cleared")
                        .withStyle(ChatFormatting.GRAY));
            }
        }
        return InteractionResultHolder.pass(stack);
    }

    private static void tell(ServerPlayer player, Component message) {
        player.displayClientMessage(message, true);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        if (!Multiblocks.isAvailable()) {
            tooltip.add(Component.translatable("message.frequencylens.multiblock.no_gregtech")
                    .withStyle(ChatFormatting.RED));
            return;
        }
        tooltip.add(Component.translatable("item.frequencylens.multiblock_lens.tooltip.structure")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.frequencylens.multiblock_lens.tooltip.recipe")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.frequencylens.multiblock_lens.tooltip.watch")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.frequencylens.multiblock_lens.tooltip.clear")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
