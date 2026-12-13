package net.blumonium.frequencylens.client.settings;

import net.blumonium.frequencylens.settings.LensSetting;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * How one {@link LensSetting} is shown and edited on the settings screen. A row is laid out at a given
 * screen position each frame and works only with the setting's current value; the screen applies and
 * sends any new value a click returns.
 */
public abstract class SettingRow {
    /** Unchanged: what {@link #clicked} returns when the click didn't change the value. */
    public static final int NO_CHANGE = Integer.MIN_VALUE;
    protected static final int LABEL_COLOR = 0xEAD9FF;
    protected static final int DIM_COLOR = 0xB49AD6;

    protected final LensSetting setting;

    protected SettingRow(LensSetting setting) {
        this.setting = setting;
    }

    public LensSetting setting() {
        return setting;
    }

    /** Height in GUI pixels, including padding. */
    public int height() {
        return 26;
    }

    public abstract void render(GuiGraphics graphics, Font font, int x, int y, int width, int mouseX, int mouseY,
                                int value);

    /** The new value after a left click at the mouse position, or {@link #NO_CHANGE}. */
    public abstract int clicked(double mouseX, double mouseY, int x, int y, int width, int value);

    /** Tooltip lines for the mouse position, or null for none. */
    @Nullable
    public abstract List<Component> tooltip(double mouseX, double mouseY, int x, int y, int width, int value);

    /** Draws the setting's name, vertically centred in the row. */
    protected void renderLabel(GuiGraphics graphics, Font font, int x, int y) {
        graphics.drawString(font, setting.displayName(), x, y + (height() - font.lineHeight) / 2 + 1, LABEL_COLOR,
                false);
    }

    /** Whether the mouse is over the label (whose tooltip explains the setting). */
    protected boolean isOverLabel(Font font, double mouseX, double mouseY, int x, int y) {
        return mouseX >= x && mouseX < x + font.width(setting.displayName()) && mouseY >= y && mouseY < y + height();
    }

    /** The setting's description while the mouse is over its label, else null. */
    @Nullable
    protected List<Component> labelTooltip(double mouseX, double mouseY, int x, int y) {
        Font font = Minecraft.getInstance().font;
        return isOverLabel(font, mouseX, mouseY, x, y) ? List.of(setting.displayName(),
                description().copy().withStyle(ChatFormatting.GRAY)) : null;
    }

    /** The setting's one-line explanation, from {@code gui.frequencylens.setting.<id>.description}. */
    protected Component description() {
        return Component.translatable("gui.frequencylens.setting." + setting.id() + ".description");
    }
}
