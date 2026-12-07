package net.blumonium.frequencylens.item;

import net.blumonium.frequencylens.FrequencyLens;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Reads and writes the lens's stored state (linked frequency and filter item) in its NBT. */
public final class LensData {
    public static final String TAG_FREQUENCY = "Frequency";
    public static final String TAG_FILTER = "Filter";

    private LensData() {
    }

    public static boolean isLens(ItemStack stack) {
        return stack.is(FrequencyLens.FREQUENCY_LENS.get());
    }

    @Nullable
    public static String getFrequency(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(TAG_FREQUENCY, Tag.TAG_STRING)) {
            return null;
        }
        String frequency = tag.getString(TAG_FREQUENCY);
        return frequency.isEmpty() ? null : frequency;
    }

    public static void setFrequency(ItemStack stack, @Nullable String frequency) {
        if (frequency == null || frequency.isEmpty()) {
            stack.removeTagKey(TAG_FREQUENCY);
        } else {
            stack.getOrCreateTag().putString(TAG_FREQUENCY, frequency);
        }
    }

    public static ItemStack getFilter(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(TAG_FILTER, Tag.TAG_COMPOUND)) {
            return ItemStack.EMPTY;
        }
        return ItemStack.of(tag.getCompound(TAG_FILTER));
    }

    public static void setFilter(ItemStack stack, ItemStack filter) {
        if (filter.isEmpty()) {
            stack.removeTagKey(TAG_FILTER);
        } else {
            stack.getOrCreateTag().put(TAG_FILTER, filterOf(filter).save(new CompoundTag()));
        }
    }

    /**
     * The filter matches by item type, so only the type is kept: a 1-count stack with no NBT. This also
     * stops a client from storing an arbitrary NBT payload on the lens through the filter packet.
     */
    public static ItemStack filterOf(ItemStack source) {
        return source.isEmpty() ? ItemStack.EMPTY : new ItemStack(source.getItem());
    }

    /** The frequency of a linked lens held in either hand (main hand first), or null. */
    @Nullable
    public static String heldFrequency(Player player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (isLens(stack)) {
                String frequency = getFrequency(stack);
                if (frequency != null) {
                    return frequency;
                }
            }
        }
        return null;
    }

    /** The filter of a lens with a filter set, held in either hand (main hand first), or empty. */
    public static ItemStack heldFilter(Player player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (isLens(stack)) {
                ItemStack filter = getFilter(stack);
                if (!filter.isEmpty()) {
                    return filter;
                }
            }
        }
        return ItemStack.EMPTY;
    }

    /** "1 drawer" / "3 drawers" style count, using the lang keys {@code frequencylens.count.<noun>.one/many}. */
    public static net.minecraft.network.chat.MutableComponent count(String noun, int count) {
        return net.minecraft.network.chat.Component.translatable(
                "frequencylens.count." + noun + (count == 1 ? ".one" : ".many"), count);
    }

    /** Short, human-readable form of a frequency id (Functional Storage uses UUID strings). */
    public static String shortFrequency(String frequency) {
        return frequency.length() <= 8 ? frequency : frequency.substring(0, 8);
    }
}
