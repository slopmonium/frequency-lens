package net.blumonium.frequencylens.menu;

import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * A phantom ("ghost") filter slot: it displays an item type but never holds a real item.
 * All interaction is routed through {@link LensMenu#clicked}, which stores a 1-count copy of the
 * cursor stack instead of moving it.
 */
public class GhostSlot extends Slot {
    public GhostSlot(Container container, int index, int x, int y) {
        super(container, index, x, y);
    }

    @Override
    public boolean mayPlace(ItemStack stack) {
        return false;
    }

    @Override
    public boolean mayPickup(Player player) {
        return false;
    }

    @Override
    public int getMaxStackSize() {
        return 1;
    }
}
