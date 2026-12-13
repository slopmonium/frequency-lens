package net.blumonium.frequencylens.settings;

import net.blumonium.frequencylens.menu.LensMenu;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * One option on the lens settings screen. A setting is a small int stored on the lens item: the open
 * {@link LensMenu} keeps a synced copy of it for the screen, and the screen sends a new value to the
 * server with {@code ChangeSettingPacket}.
 *
 * <p>To add an option: implement this (or, for a yes/no option, just create a {@link BooleanSetting}),
 * add it to {@link LensSettings#ALL}, and add its {@code gui.frequencylens.setting.<id>} and
 * {@code gui.frequencylens.setting.<id>.description} lang keys. Anything but a {@link BooleanSetting}
 * also needs a row in {@code client.settings.SettingRows}.
 */
public interface LensSetting {

    /** Stable id: names the setting in packets and lang keys. Lowercase letters and underscores. */
    String id();

    default Component displayName() {
        return Component.translatable("gui.frequencylens.setting." + id());
    }

    /** Whether the setting applies with the installed mods. Unavailable settings are hidden and ignored. */
    default boolean isAvailable() {
        return true;
    }

    /** The value stored on {@code lens}. Must fit in 15 bits (0-32767): menu data slots sync shorts. */
    int read(ItemStack lens);

    /** Turns any received value into a valid one; the server never trusts what a client sends. */
    int sanitize(int value);

    /** Stores {@code value} (already sanitized) on {@code lens}. Server only. */
    void write(ItemStack lens, int value);

    /** Called on the server after a new value was stored, e.g. to restart a search it affects. */
    default void onChanged(ServerPlayer player, LensMenu menu) {
    }
}
