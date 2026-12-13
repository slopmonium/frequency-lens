package net.blumonium.frequencylens.client.settings;

import net.blumonium.frequencylens.client.LensScreen;
import net.blumonium.frequencylens.scan.SourceType;
import net.blumonium.frequencylens.settings.SearchSourcesSetting;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** "Search in": one toggle button per installed storage kind. A crossed-out kind is skipped. */
final class SourceTogglesRow extends SettingRow {
    static final int TOGGLE_SIZE = 20;
    private static final int TOGGLE_GAP = 2;
    private static final int TOGGLE_ON_U = 0;
    private static final int TOGGLE_OFF_U = 20;
    private static final int TOGGLE_HOVER_U = 40;
    private static final int CROSS_U = 60;
    private static final int CROSS_SIZE = 9;

    private final List<SourceType> toggles = SourceType.searchable();

    SourceTogglesRow() {
        super(SearchSourcesSetting.INSTANCE);
    }

    @Override
    public void render(GuiGraphics graphics, Font font, int x, int y, int width, int mouseX, int mouseY, int value) {
        renderLabel(graphics, font, x, y);
        SourceType hovered = toggleAt(mouseX, mouseY, x, y, width);
        for (int i = 0; i < toggles.size(); i++) {
            SourceType type = toggles.get(i);
            boolean on = SearchSourcesSetting.isSearched(value, type);
            int tx = toggleX(i, x, width);
            int ty = toggleY(y);
            graphics.blit(LensScreen.PANEL, tx, ty, on ? TOGGLE_ON_U : TOGGLE_OFF_U, LensScreen.BUTTONS_V,
                    TOGGLE_SIZE, TOGGLE_SIZE);
            graphics.renderItem(type.icon(), tx + 2, ty + 2);
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 200); // above the item
            if (!on) {
                graphics.fill(tx + 2, ty + 2, tx + 18, ty + 18, 0xA0140A22);
                graphics.blit(LensScreen.PANEL, tx + TOGGLE_SIZE - CROSS_SIZE - 1, ty + TOGGLE_SIZE - CROSS_SIZE - 1,
                        CROSS_U, LensScreen.BUTTONS_V, CROSS_SIZE, CROSS_SIZE);
            }
            if (type == hovered) {
                graphics.blit(LensScreen.PANEL, tx, ty, TOGGLE_HOVER_U, LensScreen.BUTTONS_V, TOGGLE_SIZE,
                        TOGGLE_SIZE);
            }
            graphics.pose().popPose();
        }
    }

    @Override
    public int clicked(double mouseX, double mouseY, int x, int y, int width, int value) {
        SourceType type = toggleAt(mouseX, mouseY, x, y, width);
        return type == null ? NO_CHANGE : SearchSourcesSetting.toggled(value, type);
    }

    @Override
    @Nullable
    public List<Component> tooltip(double mouseX, double mouseY, int x, int y, int width, int value) {
        SourceType type = toggleAt(mouseX, mouseY, x, y, width);
        if (type == null) {
            return labelTooltip(mouseX, mouseY, x, y);
        }
        List<Component> lines = new ArrayList<>();
        lines.add(type.displayName());
        lines.add(Component.translatable(type.holdsFluids() ? "gui.frequencylens.source.fluids"
                : "gui.frequencylens.source.items").withStyle(ChatFormatting.GRAY));
        lines.add(SearchSourcesSetting.isSearched(value, type)
                ? Component.translatable("gui.frequencylens.source.on").withStyle(ChatFormatting.GREEN)
                : Component.translatable("gui.frequencylens.source.off").withStyle(ChatFormatting.RED));
        return lines;
    }

    /** Screen position of the middle of {@code type}'s toggle, for a row laid out at (x, y). */
    int[] toggleCenter(SourceType type, int x, int y, int width) {
        return new int[] {toggleX(toggles.indexOf(type), x, width) + TOGGLE_SIZE / 2, toggleY(y) + TOGGLE_SIZE / 2};
    }

    private int toggleX(int index, int x, int width) {
        int total = toggles.size() * (TOGGLE_SIZE + TOGGLE_GAP) - TOGGLE_GAP;
        return x + width - total + index * (TOGGLE_SIZE + TOGGLE_GAP);
    }

    private int toggleY(int y) {
        return y + (height() - TOGGLE_SIZE) / 2;
    }

    @Nullable
    private SourceType toggleAt(double mouseX, double mouseY, int x, int y, int width) {
        double dy = mouseY - toggleY(y);
        if (dy < 0 || dy >= TOGGLE_SIZE) {
            return null;
        }
        for (int i = 0; i < toggles.size(); i++) {
            double dx = mouseX - toggleX(i, x, width);
            if (dx >= 0 && dx < TOGGLE_SIZE) {
                return toggles.get(i);
            }
        }
        return null;
    }
}
