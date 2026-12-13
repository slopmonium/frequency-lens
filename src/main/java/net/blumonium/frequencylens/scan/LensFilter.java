package net.blumonium.frequencylens.scan;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidUtil;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * What the lens searches for: an item type or a fluid type, by registry id. Like other mods' filter
 * slots it matches by type only, ignoring NBT and amounts.
 */
public record LensFilter(Kind kind, ResourceLocation id) {

    public enum Kind {
        ITEM,
        FLUID
    }

    @Nullable
    public static LensFilter item(ItemStack stack) {
        return stack.isEmpty() ? null : item(stack.getItem());
    }

    @Nullable
    public static LensFilter item(Item item) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
        return id == null || item == Items.AIR ? null : new LensFilter(Kind.ITEM, id);
    }

    @Nullable
    public static LensFilter fluid(Fluid fluid) {
        ResourceLocation id = ForgeRegistries.FLUIDS.getKey(fluid);
        return id == null || fluid == Fluids.EMPTY ? null : new LensFilter(Kind.FLUID, id);
    }

    /** The fluid inside a container item (bucket, tank, cell...), if it holds one. */
    @Nullable
    public static LensFilter fluidIn(ItemStack container) {
        if (container.isEmpty()) {
            return null;
        }
        return FluidUtil.getFluidContained(container)
                .filter(stack -> !stack.isEmpty())
                .map(stack -> fluid(stack.getFluid()))
                .orElse(null);
    }

    /** Parses {@link #key()}; null when malformed. */
    @Nullable
    public static LensFilter parse(String key) {
        int split = key.indexOf('|');
        if (split <= 0) {
            return null;
        }
        Kind kind;
        try {
            kind = Kind.valueOf(key.substring(0, split).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
        ResourceLocation id = ResourceLocation.tryParse(key.substring(split + 1));
        return id == null ? null : new LensFilter(kind, id);
    }

    /** A stable string form, e.g. {@code item|minecraft:diamond} or {@code fluid|minecraft:lava}. */
    public String key() {
        return kind.name().toLowerCase(Locale.ROOT) + "|" + id;
    }

    @Nullable
    public Item asItem() {
        if (kind != Kind.ITEM) {
            return null;
        }
        Item item = ForgeRegistries.ITEMS.getValue(id);
        return item == null || item == Items.AIR ? null : item;
    }

    @Nullable
    public Fluid asFluid() {
        if (kind != Kind.FLUID) {
            return null;
        }
        Fluid fluid = ForgeRegistries.FLUIDS.getValue(id);
        return fluid == null || fluid == Fluids.EMPTY ? null : fluid;
    }

    /** True when the id names a real, non-empty registry entry of the right kind. */
    public boolean isValid() {
        return kind == Kind.ITEM ? asItem() != null : asFluid() != null;
    }

    public boolean matches(ItemStack stack) {
        Item item = asItem();
        return item != null && !stack.isEmpty() && stack.is(item);
    }

    /** Whether {@code stack} is this item, whatever its count (so a 0-count "type" stack still matches). */
    public boolean matchesType(ItemStack stack) {
        Item item = asItem();
        return item != null && item != Items.AIR && stack.getItem() == item;
    }

    public boolean matches(FluidStack stack) {
        Fluid fluid = asFluid();
        return fluid != null && !stack.isEmpty() && stack.getFluid().isSame(fluid);
    }

    /** For showing the filter in the phantom slot: the item itself, or empty for a fluid. */
    public ItemStack displayItem() {
        Item item = asItem();
        return item == null ? ItemStack.EMPTY : new ItemStack(item);
    }

    public Component displayName() {
        Item item = asItem();
        if (item != null) {
            return new ItemStack(item).getHoverName();
        }
        Fluid fluid = asFluid();
        if (fluid != null) {
            return fluid.getFluidType().getDescription();
        }
        return Component.literal(id.toString());
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeEnum(kind);
        buf.writeResourceLocation(id);
    }

    public static LensFilter read(FriendlyByteBuf buf) {
        return new LensFilter(buf.readEnum(Kind.class), buf.readResourceLocation());
    }
}
