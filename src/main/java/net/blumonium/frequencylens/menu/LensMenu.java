package net.blumonium.frequencylens.menu;

import net.blumonium.frequencylens.FrequencyLens;
import net.blumonium.frequencylens.item.LensData;
import net.blumonium.frequencylens.scan.ScanManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * The lens's filter menu: one phantom slot plus the player's inventory.
 * The filter is stored on the lens item itself.
 */
public class LensMenu extends AbstractContainerMenu {
    public static final int FILTER_SLOT = 0;
    /** Height of the themed top panel; the vanilla inventory section is drawn below it. */
    public static final int PANEL_HEIGHT = 90;
    public static final int FILTER_X = 80;
    public static final int FILTER_Y = 32;
    private static final int OFFHAND_SWAP_BUTTON = 40;

    private final Player player;
    private final InteractionHand hand;
    private final SimpleContainer filter = new SimpleContainer(1);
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

        filter.setItem(0, LensData.getFilter(player.getItemInHand(hand)));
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

    public ItemStack getFilter() {
        return filter.getItem(0);
    }

    public InteractionHand getHand() {
        return hand;
    }

    /** Intercepts every interaction with the phantom slot so real items never move into it. */
    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (slotId == FILTER_SLOT) {
            switch (clickType) {
                case PICKUP -> applyFilter(getCarried());
                case QUICK_MOVE, THROW -> applyFilter(ItemStack.EMPTY);
                case SWAP -> {
                    if (button >= 0 && button < 9) {
                        applyFilter(player.getInventory().getItem(button));
                    } else if (button == OFFHAND_SWAP_BUTTON) {
                        applyFilter(player.getOffhandItem());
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
            applyFilter(ItemStack.EMPTY);
        } else if (index > FILTER_SLOT && index < slots.size()) {
            Slot slot = slots.get(index);
            if (slot.hasItem()) {
                applyFilter(slot.getItem());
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
     * Sets the phantom slot to the type of {@code source} (or clears it when empty). On the server this
     * also stores the filter on the lens and restarts the item search. Used by slot clicks and by the
     * recipe-viewer drag-and-drop packet.
     */
    public void applyFilter(ItemStack source) {
        ItemStack copy = LensData.filterOf(source);
        filter.setItem(0, copy);
        if (player instanceof ServerPlayer serverPlayer) {
            ItemStack lens = serverPlayer.getItemInHand(hand);
            if (LensData.isLens(lens)) {
                LensData.setFilter(lens, copy);
            }
            if (copy.isEmpty()) {
                ScanManager.clearItemSearch(serverPlayer);
            } else {
                ScanManager.startItemSearch(serverPlayer, copy);
            }
        }
    }
}
