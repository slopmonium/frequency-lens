package net.blumonium.frequencylens.scan;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/** Finds the frequency-linked storages of one mod in block entities. Server thread only. */
public interface SourceProvider {

    /** Reports every frequency-linked storage in or on {@code blockEntity}. */
    void collect(BlockEntity blockEntity, Consumer<Candidate> out);

    /**
     * Whether right-clicking this block entity with the lens is handled by this provider (linking, or
     * explaining why it can't), instead of the block's own click handling. Called on both sides, so it
     * must only rely on client-synced state.
     */
    boolean isLinkable(BlockEntity blockEntity, BlockHitResult hit);

    /** What the lens links to when this block entity is clicked at {@code hit}. Server only. */
    LinkAttempt link(BlockEntity blockEntity, BlockHitResult hit);

    /** Either the frequency key to link to, or the reason there is none. */
    record LinkAttempt(@Nullable String frequency, @Nullable Component error) {
        public static LinkAttempt linked(String frequency) {
            return new LinkAttempt(frequency, null);
        }

        public static LinkAttempt failed(String translationKey, Object... args) {
            return new LinkAttempt(null, Component.translatable(translationKey, args).withStyle(ChatFormatting.RED));
        }
    }
}
