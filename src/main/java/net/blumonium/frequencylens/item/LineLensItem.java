package net.blumonium.frequencylens.item;

import net.blumonium.frequencylens.FrequencyLens;
import net.blumonium.frequencylens.client.multiblock.LineState;
import net.blumonium.frequencylens.line.LineWatcher;
import net.blumonium.frequencylens.line.Lines;
import net.blumonium.frequencylens.multiblock.Multiblocks;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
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
 * Watches a whole line of machines: it follows the pipes from the block that was clicked, and finds out what keeps the
 * line from making more.
 */
public class LineLensItem extends Item {
    /** Following a long line takes a few milliseconds, so a held-down button only does it twice a second. */
    private static final int COOLDOWN_TICKS = 10;

    public LineLensItem(Properties properties) {
        super(properties);
    }

    public static boolean isHeldBy(Player player) {
        return player.getMainHandItem().getItem() instanceof LineLensItem
                || player.getOffhandItem().getItem() instanceof LineLensItem;
    }

    /** Runs before the machine's own click handling, which would open its screen. */
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        Level level = context.getLevel();
        if (!Lines.isStart(level, context.getClickedPos())) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (!(context.getPlayer() instanceof ServerPlayer player) || player.getCooldowns().isOnCooldown(this)) {
            return InteractionResult.CONSUME;
        }
        player.getCooldowns().addCooldown(this, COOLDOWN_TICKS);
        try {
            if (!LineWatcher.start(player, context.getClickedPos())) {
                tell(player, "message.frequencylens.line.alone", ChatFormatting.GRAY);
            }
        } catch (RuntimeException | LinkageError e) {
            // A machine from an add-on can do unusual things: say so instead of taking the server down.
            FrequencyLens.LOGGER.error("Could not watch the line at {}", context.getClickedPos(), e);
            LineWatcher.stop(player);
            tell(player, "message.frequencylens.line.failed", ChatFormatting.RED);
        }
        return InteractionResult.CONSUME;
    }

    /** Sneak + right-click clears the highlights. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer serverPlayer && !Lines.isAvailable()) {
            serverPlayer.displayClientMessage(Multiblocks.unavailable(), true);
        } else if (level.isClientSide && player.isShiftKeyDown()) {
            LineState.clear();
        }
        return InteractionResultHolder.pass(player.getItemInHand(hand));
    }

    private static void tell(ServerPlayer player, String message, ChatFormatting colour) {
        player.displayClientMessage(Component.translatable(message).withStyle(colour), true);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        if (!Lines.isAvailable()) {
            tooltip.add(Multiblocks.unavailable());
            return;
        }
        tooltip.add(Component.translatable("item.frequencylens.line_lens.tooltip.watch").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.frequencylens.line_lens.tooltip.limit").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.frequencylens.line_lens.tooltip.clear").withStyle(ChatFormatting.DARK_GRAY));
    }
}
