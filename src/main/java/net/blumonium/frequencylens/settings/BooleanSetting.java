package net.blumonium.frequencylens.settings;

import net.blumonium.frequencylens.item.LensData;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * A yes/no lens setting (1 = on, 0 = off), stored under the lens's {@code Flags} tag. The settings
 * screen shows any of these as an on/off switch, so a new one needs no screen code: create it, add it
 * to {@link LensSettings#ALL}, and add its lang keys.
 */
public class BooleanSetting implements LensSetting {
    private final String id;
    private final boolean defaultValue;

    public BooleanSetting(String id, boolean defaultValue) {
        this.id = id;
        this.defaultValue = defaultValue;
    }

    @Override
    public String id() {
        return id;
    }

    public boolean defaultValue() {
        return defaultValue;
    }

    public boolean isOn(ItemStack lens) {
        return LensData.getFlag(lens, id, defaultValue);
    }

    /** Whether a lens held in either hand has this setting on. */
    public boolean isOnForHeldLens(Player player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (LensData.isLens(stack) && isOn(stack)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public int read(ItemStack lens) {
        return isOn(lens) ? 1 : 0;
    }

    @Override
    public int sanitize(int value) {
        return value != 0 ? 1 : 0;
    }

    @Override
    public void write(ItemStack lens, int value) {
        LensData.setFlag(lens, id, value != 0, defaultValue);
    }
}
