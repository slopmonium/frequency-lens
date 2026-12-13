package net.blumonium.frequencylens.item;

import net.blumonium.frequencylens.menu.LensMenu;
import net.blumonium.frequencylens.scan.Frequencies;
import net.blumonium.frequencylens.scan.LensFilter;
import net.blumonium.frequencylens.scan.SourceProvider;
import net.blumonium.frequencylens.scan.Sources;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class FrequencyLensItem extends Item {

    public FrequencyLensItem(Properties properties) {
        super(properties);
    }

    /**
     * Right-clicking an ender storage links the lens to its frequency: an Ender Drawer from any face, the
     * Ender Item/Fluid Link cover on the GregTech grid face that was clicked (as with a wrench, the centre
     * of a face is that face, its edges the neighbouring faces and its corners the back face), or the AE2
     * P2P tunnel under the cursor. This runs before the block's own click handling, which would otherwise
     * try to insert the lens into the drawer, open the machine or configure the tunnel.
     */
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        BlockEntity blockEntity = level.getBlockEntity(pos);
        BlockHitResult hit = new BlockHitResult(context.getClickLocation(), context.getClickedFace(), pos,
                context.isInside());
        SourceProvider provider = blockEntity == null ? null : Sources.linkable(blockEntity, hit);
        if (provider == null) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (!(context.getPlayer() instanceof ServerPlayer player)) {
            return InteractionResult.PASS;
        }

        SourceProvider.LinkAttempt attempt = provider.link(blockEntity, hit);
        String frequency = attempt.frequency();
        if (frequency == null) {
            // Consume the click either way, so a miss never opens the block's own GUI instead.
            if (attempt.error() != null) {
                player.displayClientMessage(attempt.error(), true);
            }
            return InteractionResult.CONSUME;
        }

        LensData.setFrequency(stack, frequency);
        player.displayClientMessage(Component.translatable("message.frequencylens.linked",
                        Frequencies.describe(frequency).withStyle(ChatFormatting.LIGHT_PURPLE))
                .withStyle(ChatFormatting.AQUA), true);
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 1.4F);
        return InteractionResult.CONSUME;
    }

    /** Right-click opens the filter menu; sneak + right-click unlinks the frequency. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown()) {
            if (!level.isClientSide && LensData.getFrequency(stack) != null) {
                LensData.setFrequency(stack, null);
                player.displayClientMessage(
                        Component.translatable("message.frequencylens.unlinked").withStyle(ChatFormatting.GRAY), true);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        if (player instanceof ServerPlayer serverPlayer) {
            NetworkHooks.openScreen(serverPlayer,
                    new SimpleMenuProvider((id, inventory, p) -> new LensMenu(id, inventory, hand),
                            stack.getHoverName()),
                    buf -> buf.writeEnum(hand));
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        String frequency = LensData.getFrequency(stack);
        if (frequency != null) {
            tooltip.add(Component.translatable("item.frequencylens.frequency_lens.tooltip.linked",
                    Frequencies.describe(frequency).withStyle(ChatFormatting.LIGHT_PURPLE))
                    .withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(Component.translatable("item.frequencylens.frequency_lens.tooltip.unlinked")
                    .withStyle(ChatFormatting.GRAY));
        }
        LensFilter filter = LensData.getFilter(stack);
        if (filter != null) {
            tooltip.add(Component.translatable("item.frequencylens.frequency_lens.tooltip.filter",
                    filter.displayName().copy().withStyle(ChatFormatting.GOLD)).withStyle(ChatFormatting.GRAY));
        }
        int searched = LensData.enabledSources(stack);
        List<Component> skipped = new java.util.ArrayList<>();
        for (net.blumonium.frequencylens.scan.SourceType type : net.blumonium.frequencylens.scan.SourceType.searchable()) {
            if ((searched & type.bit()) == 0) {
                skipped.add(type.displayName());
            }
        }
        if (!skipped.isEmpty()) {
            tooltip.add(Component.translatable("item.frequencylens.frequency_lens.tooltip.skipping",
                    net.minecraft.network.chat.ComponentUtils.formatList(skipped, Component.literal(", "))
                            .copy().withStyle(ChatFormatting.RED)).withStyle(ChatFormatting.GRAY));
        }
        tooltip.add(Component.translatable("item.frequencylens.frequency_lens.tooltip.open")
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("item.frequencylens.frequency_lens.tooltip.unlink")
                .withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return LensData.getFrequency(stack) != null;
    }
}
