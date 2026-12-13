package net.blumonium.frequencylens.item;

import net.blumonium.frequencylens.FrequencyLens;
import net.blumonium.frequencylens.scan.Frequencies;
import net.blumonium.frequencylens.scan.LensFilter;
import net.blumonium.frequencylens.scan.SourceType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Reads and writes the lens's stored state in its NBT: the linked frequency, the search filter (an item
 * or a fluid), and which storage kinds the search skips.
 */
public final class LensData {
    public static final String TAG_FREQUENCY = "Frequency";
    /** Item filter, stored as an item stack (the format used before fluid filters existed). */
    public static final String TAG_FILTER = "Filter";
    public static final String TAG_FLUID_FILTER = "FluidFilter";
    /** Ids of the {@link SourceType}s switched off; anything not listed (including new kinds) is searched. */
    public static final String TAG_DISABLED_SOURCES = "DisabledSources";
    /** Yes/no lens settings, by setting id; a setting at its default is left out. */
    public static final String TAG_FLAGS = "Flags";

    private LensData() {
    }

    public static boolean isLens(ItemStack stack) {
        return stack.is(FrequencyLens.FREQUENCY_LENS.get());
    }

    // ---- frequency -------------------------------------------------------------------------------

    /** The linked frequency key (see {@link Frequencies}), or null. */
    @Nullable
    public static String getFrequency(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(TAG_FREQUENCY, Tag.TAG_STRING)) {
            return null;
        }
        return Frequencies.normalize(tag.getString(TAG_FREQUENCY));
    }

    public static void setFrequency(ItemStack stack, @Nullable String frequency) {
        if (frequency == null || frequency.isEmpty()) {
            stack.removeTagKey(TAG_FREQUENCY);
        } else {
            stack.getOrCreateTag().putString(TAG_FREQUENCY, frequency);
        }
    }

    // ---- filter ----------------------------------------------------------------------------------

    @Nullable
    public static LensFilter getFilter(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null) {
            return null;
        }
        if (tag.contains(TAG_FLUID_FILTER, Tag.TAG_STRING)) {
            ResourceLocation id = ResourceLocation.tryParse(tag.getString(TAG_FLUID_FILTER));
            LensFilter filter = id == null ? null : new LensFilter(LensFilter.Kind.FLUID, id);
            return filter != null && filter.isValid() ? filter : null;
        }
        if (tag.contains(TAG_FILTER, Tag.TAG_COMPOUND)) {
            return LensFilter.item(ItemStack.of(tag.getCompound(TAG_FILTER)));
        }
        return null;
    }

    /** Stores a filter (by type only, never NBT), or clears it when null. */
    public static void setFilter(ItemStack stack, @Nullable LensFilter filter) {
        stack.removeTagKey(TAG_FILTER);
        stack.removeTagKey(TAG_FLUID_FILTER);
        if (filter == null || !filter.isValid()) {
            return;
        }
        if (filter.kind() == LensFilter.Kind.ITEM) {
            stack.getOrCreateTag().put(TAG_FILTER, filter.displayItem().save(new CompoundTag()));
        } else {
            stack.getOrCreateTag().putString(TAG_FLUID_FILTER, filter.id().toString());
        }
    }

    // ---- searched storage kinds ------------------------------------------------------------------

    /** Bit mask ({@link SourceType#bit()}) of the installed kinds this lens searches. */
    public static int enabledSources(ItemStack stack) {
        int mask = SourceType.searchableMask();
        CompoundTag tag = stack.getTag();
        if (tag != null && tag.contains(TAG_DISABLED_SOURCES, Tag.TAG_LIST)) {
            ListTag disabled = tag.getList(TAG_DISABLED_SOURCES, Tag.TAG_STRING);
            for (int i = 0; i < disabled.size(); i++) {
                SourceType type = SourceType.byId(disabled.getString(i));
                if (type != null) {
                    mask &= ~type.bit();
                }
            }
        }
        return mask;
    }

    public static void setSourceEnabled(ItemStack stack, SourceType type, boolean enabled) {
        CompoundTag tag = stack.getOrCreateTag();
        ListTag disabled = tag.getList(TAG_DISABLED_SOURCES, Tag.TAG_STRING);
        for (int i = disabled.size() - 1; i >= 0; i--) {
            if (disabled.getString(i).equals(type.id())) {
                disabled.remove(i);
            }
        }
        if (!enabled) {
            disabled.add(StringTag.valueOf(type.id()));
        }
        if (disabled.isEmpty()) {
            tag.remove(TAG_DISABLED_SOURCES);
            if (tag.isEmpty()) {
                stack.setTag(null);
            }
        } else {
            tag.put(TAG_DISABLED_SOURCES, disabled);
        }
    }

    /**
     * Identifies one search: the filter plus the kinds searched. Server results are tagged with it, and
     * the client only draws a result whose key matches the lens in hand, so changing either the filter or
     * the selection hides stale results straight away.
     */
    public static String searchKey(LensFilter filter, int enabledSources) {
        return filter.key() + "@" + Integer.toHexString(enabledSources);
    }

    // ---- yes/no settings ------------------------------------------------------------------------

    public static boolean getFlag(ItemStack stack, String id, boolean defaultValue) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(TAG_FLAGS, Tag.TAG_COMPOUND)) {
            return defaultValue;
        }
        CompoundTag flags = tag.getCompound(TAG_FLAGS);
        return flags.contains(id, Tag.TAG_BYTE) ? flags.getBoolean(id) : defaultValue;
    }

    public static void setFlag(ItemStack stack, String id, boolean value, boolean defaultValue) {
        CompoundTag tag = stack.getOrCreateTag();
        CompoundTag flags = tag.getCompound(TAG_FLAGS);
        if (value == defaultValue) {
            flags.remove(id);
        } else {
            flags.putBoolean(id, value);
        }
        if (flags.isEmpty()) {
            tag.remove(TAG_FLAGS);
            if (tag.isEmpty()) {
                stack.setTag(null);
            }
        } else {
            tag.put(TAG_FLAGS, flags);
        }
    }

    // ---- held lens -------------------------------------------------------------------------------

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

    /** A lens with a filter set, held in either hand (main hand first), or empty. */
    public static ItemStack heldSearchLens(Player player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (isLens(stack) && getFilter(stack) != null) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    /** {@link #searchKey} of the held search lens, or null. */
    @Nullable
    public static String heldSearchKey(Player player) {
        ItemStack lens = heldSearchLens(player);
        LensFilter filter = lens.isEmpty() ? null : getFilter(lens);
        return filter == null ? null : searchKey(filter, enabledSources(lens));
    }

    // ---- text ------------------------------------------------------------------------------------

    /** "1 place" / "3 places" style count, using the lang keys {@code frequencylens.count.<noun>.one/many}. */
    public static MutableComponent count(String noun, int count) {
        return Component.translatable("frequencylens.count." + noun + (count == 1 ? ".one" : ".many"), count);
    }
}
