package net.blumonium.frequencylens.client.settings;

import net.blumonium.frequencylens.client.LensScreen;
import net.blumonium.frequencylens.settings.BooleanSetting;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Any {@link BooleanSetting}: its name, then an on/off switch. Clicking anywhere on the row flips it. */
final class SwitchRow extends SettingRow {
    static final int SWITCH_W = 28;
    static final int SWITCH_H = 14;
    private static final int SWITCH_V = LensScreen.BUTTONS_V + 22;
    private static final int SWITCH_ON_U = 0;
    private static final int SWITCH_OFF_U = 30;
    private static final int SWITCH_HOVER_U = 60;
    private static final int ON_COLOR = 0x6FE6D2;

    SwitchRow(BooleanSetting setting) {
        super(setting);
    }

    @Override
    public void render(GuiGraphics graphics, Font font, int x, int y, int width, int mouseX, int mouseY, int value) {
        renderLabel(graphics, font, x, y);
        boolean on = value != 0;
        int sx = switchX(x, width);
        int sy = switchY(y);
        Component state = stateText(on);
        graphics.drawString(font, state, sx - 4 - font.width(state), y + (height() - font.lineHeight) / 2 + 1,
                on ? ON_COLOR : DIM_COLOR, false);
        graphics.blit(LensScreen.PANEL, sx, sy, on ? SWITCH_ON_U : SWITCH_OFF_U, SWITCH_V, SWITCH_W, SWITCH_H);
        if (isOverRow(mouseX, mouseY, x, y, width)) {
            graphics.blit(LensScreen.PANEL, sx, sy, SWITCH_HOVER_U, SWITCH_V, SWITCH_W, SWITCH_H);
        }
    }

    @Override
    public int clicked(double mouseX, double mouseY, int x, int y, int width, int value) {
        return isOverRow(mouseX, mouseY, x, y, width) ? (value != 0 ? 0 : 1) : NO_CHANGE;
    }

    @Override
    @Nullable
    public List<Component> tooltip(double mouseX, double mouseY, int x, int y, int width, int value) {
        if (!isOverRow(mouseX, mouseY, x, y, width)) {
            return null;
        }
        return List.of(setting.displayName(), description().copy().withStyle(ChatFormatting.GRAY),
                stateText(value != 0).copy().withStyle(value != 0 ? ChatFormatting.GREEN : ChatFormatting.RED));
    }

    /** Screen position of the middle of the switch, for a row laid out at (x, y). */
    int[] switchCenter(int x, int y, int width) {
        return new int[] {switchX(x, width) + SWITCH_W / 2, switchY(y) + SWITCH_H / 2};
    }

    private static Component stateText(boolean on) {
        return Component.translatable(on ? "gui.frequencylens.setting.on" : "gui.frequencylens.setting.off");
    }

    private boolean isOverRow(double mouseX, double mouseY, int x, int y, int width) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height();
    }

    private static int switchX(int x, int width) {
        return x + width - SWITCH_W;
    }

    private int switchY(int y) {
        return y + (height() - SWITCH_H) / 2;
    }
}
