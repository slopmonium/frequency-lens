package net.blumonium.frequencylens.scan;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The kinds of frequency-linked storage the lens knows about. Each one belongs to a mod, and only the
 * kinds whose mod is installed are scanned or shown in the lens menu. The player can switch kinds off
 * for item/fluid searches; the choice is stored on the lens.
 */
public enum SourceType {
    /** Functional Storage's Ender Drawer: item storage shared by frequency. */
    ENDER_DRAWER("functionalstorage", "functionalstorage:ender_drawer", true, false),
    /** GregTech CEu Modern (StarT fork) Ender Item Link cover: item storage shared by channel. */
    ENDER_ITEM_LINK("gtceu", "gtceu:ender_item_link_cover", true, false),
    /** GregTech CEu Modern (StarT fork) Ender Fluid Link cover: a tank shared by channel. */
    ENDER_FLUID_LINK("gtceu", "gtceu:ender_fluid_link_cover", false, true);

    private static final SourceType[] VALUES = values();

    private final String modId;
    private final String iconId;
    private final boolean holdsItems;
    private final boolean holdsFluids;

    SourceType(String modId, String iconId, boolean holdsItems, boolean holdsFluids) {
        this.modId = modId;
        this.iconId = iconId;
        this.holdsItems = holdsItems;
        this.holdsFluids = holdsFluids;
    }

    /** Stable id, used in lens NBT and lang keys. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public int bit() {
        return 1 << ordinal();
    }

    public boolean isAvailable() {
        return ModList.get().isLoaded(modId);
    }

    public boolean holdsItems() {
        return holdsItems;
    }

    public boolean holdsFluids() {
        return holdsFluids;
    }

    public boolean canHold(LensFilter.Kind kind) {
        return kind == LensFilter.Kind.ITEM ? holdsItems : holdsFluids;
    }

    public Component displayName() {
        return Component.translatable("frequencylens.source." + id());
    }

    public ItemStack icon() {
        ResourceLocation id = ResourceLocation.tryParse(iconId);
        Item item = id == null ? null : ForgeRegistries.ITEMS.getValue(id);
        return item == null ? ItemStack.EMPTY : new ItemStack(item);
    }

    /** All kinds whose mod is installed, in a fixed order. */
    public static List<SourceType> available() {
        List<SourceType> list = new ArrayList<>();
        for (SourceType type : VALUES) {
            if (type.isAvailable()) {
                list.add(type);
            }
        }
        return list;
    }

    /** Bit mask of every installed kind. */
    public static int availableMask() {
        int mask = 0;
        for (SourceType type : available()) {
            mask |= type.bit();
        }
        return mask;
    }

    @org.jetbrains.annotations.Nullable
    public static SourceType byOrdinal(int ordinal) {
        return ordinal >= 0 && ordinal < VALUES.length ? VALUES[ordinal] : null;
    }

    @org.jetbrains.annotations.Nullable
    public static SourceType byId(String id) {
        for (SourceType type : VALUES) {
            if (type.id().equals(id)) {
                return type;
            }
        }
        return null;
    }

    /** Whether any kind enabled in {@code mask} can hold things of this kind. */
    public static boolean anyCanHold(int mask, LensFilter.Kind kind) {
        for (SourceType type : VALUES) {
            if ((mask & type.bit()) != 0 && type.canHold(kind)) {
                return true;
            }
        }
        return false;
    }
}
