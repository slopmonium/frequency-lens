package net.blumonium.frequencylens.menu;

import net.blumonium.frequencylens.FrequencyLens;
import net.blumonium.frequencylens.item.LensData;
import net.blumonium.frequencylens.scan.LensFilter;
import net.blumonium.frequencylens.scan.ScanManager;
import net.blumonium.frequencylens.scan.SourceType;
import net.blumonium.frequencylens.settings.LensSetting;
import net.blumonium.frequencylens.settings.LensSettings;
import net.blumonium.frequencylens.settings.SearchSourcesSetting;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.ForgeRegistry;
import org.jetbrains.annotations.Nullable;

/**
 * The lens's search menu: one phantom filter slot (an item, or a fluid) and the player's inventory. It
 * also holds a synced copy of every {@link LensSetting}, which the settings screen (opened on top of this
 * menu) shows and changes. Everything is stored on the lens item itself.
 */
public class LensMenu extends AbstractContainerMenu {
    public static final int FILTER_SLOT = 0;
    /** Height of the themed top panel; the vanilla inventory section is drawn below it. */
    public static final int PANEL_HEIGHT = 114;
    public static final int FILTER_X = 80;
    public static final int FILTER_Y = 32;
    private static final int OFFHAND_SWAP_BUTTON = 40;
    private static final int NO_FLUID = -1;

    private final Player player;
    private final InteractionHand hand;
    /** Shows an item filter. A fluid filter is shown by the screen from {@link #fluidId}. */
    private final SimpleContainer filter = new SimpleContainer(1);
    /** Forge registry id of the fluid filter, or {@link #NO_FLUID}. Synced to the client like any data slot. */
    private final DataSlot fluidId = DataSlot.standalone();
    /** Each setting's value (indexed like {@link LensSettings#ALL}); synced to the client. */
    private final DataSlot[] settings = new DataSlot[LensSettings.ALL.size()];
    /** Inventory index of the lens (hotbar 0-8), or 40 for the offhand. */
    private final int lockedSlot;

    public LensMenu(int id, Inventory inventory, FriendlyByteBuf buf) {
        this(id, inventory, buf.readEnum(InteractionHand.class));
    }

    public LensMenu(int id, Inventory inventory, InteractionHand hand) {
        super(FrequencyLens.LENS_MENU.get(), id);
        this.player = inventory.player;
        this.hand = hand;
        this.lockedSlot = hand == InteractionHand.MAIN_HAND ? inventory.selected : OFFHAND_SWAP_BUTTON;

        ItemStack lens = player.getItemInHand(hand);
        showFilter(LensData.getFilter(lens));
        addDataSlot(fluidId);
        for (int i = 0; i < settings.length; i++) {
            settings[i] = addDataSlot(DataSlot.standalone());
            settings[i].set(LensSettings.ALL.get(i).read(lens));
        }
        addSlot(new GhostSlot(filter, 0, FILTER_X, FILTER_Y));

        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + row * 9 + 9, 8 + col * 18, PANEL_HEIGHT + 14 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            int x = 8 + col * 18;
            int y = PANEL_HEIGHT + 72;
            addSlot(col == lockedSlot ? new LockedSlot(inventory, col, x, y) : new Slot(inventory, col, x, y));
        }
    }

    /** The current filter, or null. */
    @Nullable
    public LensFilter getFilter() {
        int fluid = fluidId.get();
        if (fluid != NO_FLUID) {
            Fluid value = fluidRegistry().getValue(fluid);
            return value == null ? null : LensFilter.fluid(value);
        }
        return LensFilter.item(filter.getItem(0));
    }

    /** The current value of {@code setting}, as last synced (or predicted on the client). */
    public int getSetting(LensSetting setting) {
        int index = LensSettings.indexOf(setting);
        return index < 0 ? 0 : settings[index].get();
    }

    /**
     * Sets {@code setting} to {@code value}. On the client this only shows the new value straight away
     * (the screen sends a {@code ChangeSettingPacket} too); on the server it stores the value on the
     * lens and re-syncs what was actually stored.
     */
    public void changeSetting(LensSetting setting, int value) {
        int index = LensSettings.indexOf(setting);
        if (index < 0 || !setting.isAvailable()) {
            return;
        }
        int sanitized = setting.sanitize(value);
        settings[index].set(sanitized);
        if (player instanceof ServerPlayer serverPlayer) {
            ItemStack lens = serverPlayer.getItemInHand(hand);
            if (LensData.isLens(lens)) {
                setting.write(lens, sanitized);
                settings[index].set(setting.read(lens));
            }
            setting.onChanged(serverPlayer, this);
        }
    }

    /** The storage kinds searched, as a {@link SourceType} bit mask. */
    public int getSources() {
        return getSetting(SearchSourcesSetting.INSTANCE);
    }

    public boolean isSearched(SourceType type) {
        return SearchSourcesSetting.isSearched(getSources(), type);
    }

    public InteractionHand getHand() {
        return hand;
    }

    /**
     * Intercepts every interaction with the phantom slot so real items never move into it. Left-click
     * copies the item type; right-click with a fluid container (bucket, tank, cell...) copies its fluid.
     */
    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (slotId == FILTER_SLOT) {
            switch (clickType) {
                case PICKUP -> {
                    ItemStack carried = getCarried();
                    LensFilter fluid = button == 1 ? LensFilter.fluidIn(carried) : null;
                    applyFilter(fluid != null ? fluid : LensFilter.item(carried));
                }
                case QUICK_MOVE, THROW -> applyFilter(null);
                case SWAP -> {
                    if (button >= 0 && button < 9) {
                        applyFilter(LensFilter.item(player.getInventory().getItem(button)));
                    } else if (button == OFFHAND_SWAP_BUTTON) {
                        applyFilter(LensFilter.item(player.getOffhandItem()));
                    }
                }
                default -> {
                }
            }
            return;
        }
        // Block number-key / offhand swaps that would move the open lens.
        if (clickType == ClickType.SWAP && button == lockedSlot) {
            return;
        }
        super.clicked(slotId, button, clickType, player);
    }

    /** Shift-clicking an inventory item copies it into the filter instead of moving it. */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index == FILTER_SLOT) {
            applyFilter(null);
        } else if (index > FILTER_SLOT && index < slots.size()) {
            Slot slot = slots.get(index);
            if (slot.hasItem()) {
                applyFilter(LensFilter.item(slot.getItem()));
            }
        }
        return ItemStack.EMPTY;
    }

    @Override
    public boolean canDragTo(Slot slot) {
        return slot.index != FILTER_SLOT;
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return slot.index != FILTER_SLOT && super.canTakeItemForPickAll(stack, slot);
    }

    @Override
    public boolean stillValid(Player player) {
        return LensData.isLens(player.getItemInHand(hand));
    }

    /**
     * Sets the phantom slot to {@code newFilter} (or clears it when null). On the server this also stores
     * the filter on the lens and restarts the search. Used by slot clicks and by the recipe-viewer
     * drag-and-drop packet.
     */
    public void applyFilter(@Nullable LensFilter newFilter) {
        LensFilter valid = newFilter != null && newFilter.isValid() ? newFilter : null;
        showFilter(valid);
        if (player instanceof ServerPlayer serverPlayer) {
            ItemStack lens = serverPlayer.getItemInHand(hand);
            if (LensData.isLens(lens)) {
                LensData.setFilter(lens, valid);
            }
            ScanManager.restartSearch(serverPlayer, valid != null);
        }
    }

    private void showFilter(@Nullable LensFilter value) {
        filter.setItem(0, value == null ? ItemStack.EMPTY : value.displayItem());
        Fluid fluid = value == null ? null : value.asFluid();
        fluidId.set(fluid == null ? NO_FLUID : fluidRegistry().getID(fluid));
    }

    /** Fluid ids are network-synced by Forge, so the same id means the same fluid on both sides. */
    private static ForgeRegistry<Fluid> fluidRegistry() {
        return (ForgeRegistry<Fluid>) ForgeRegistries.FLUIDS;
    }
}
