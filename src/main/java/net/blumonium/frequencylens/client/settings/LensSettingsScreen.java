package net.blumonium.frequencylens.client.settings;

import net.blumonium.frequencylens.FrequencyLens;
import net.blumonium.frequencylens.client.LensScreen;
import net.blumonium.frequencylens.menu.LensMenu;
import net.blumonium.frequencylens.network.ChangeSettingPacket;
import net.blumonium.frequencylens.network.LensNetwork;
import net.blumonium.frequencylens.scan.SourceType;
import net.blumonium.frequencylens.settings.LensSetting;
import net.blumonium.frequencylens.settings.SearchSourcesSetting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The lens settings, opened from the gear button in the lens menu. It is drawn over that menu, which stays
 * open underneath: the menu keeps each setting's synced value, and the back button (or Escape) returns to
 * it. Settings are rows in a list: the panel grows with them up to {@link #MAX_HEIGHT}, and the list
 * scrolls past that.
 */
public class LensSettingsScreen extends Screen {
    private static final ResourceLocation BACKGROUND = FrequencyLens.id("textures/gui/frequency_lens_settings.png");
    private static final int WIDTH = 176;
    /** Full height of the panel texture; taller lists scroll. */
    private static final int MAX_HEIGHT = 166;
    /** Rows of the texture's bottom edge (frame and trim), drawn at whatever height the panel has. */
    private static final int BOTTOM_EDGE = 8;
    private static final int TITLE_COLOR = 0xEAD9FF;
    private static final int BACK_X = 7;
    private static final int BACK_Y = 5;
    private static final int BACK_SIZE = 20;
    private static final int LIST_X = 10;
    private static final int LIST_TOP = 31;
    private static final int LIST_PADDING_BOTTOM = 8;
    private static final int LIST_WIDTH = WIDTH - 2 * LIST_X;
    private static final int SEPARATOR_COLOR = 0x60B49AD6;

    private final LensScreen parent;
    private final LensMenu menu;
    private final List<SettingRow> rows;
    private int left;
    private int top;
    private int panelHeight;
    private int listBottom;
    private double scroll;

    public LensSettingsScreen(LensScreen parent) {
        super(Component.translatable("gui.frequencylens.settings"));
        this.parent = parent;
        this.menu = parent.getMenu();
        this.rows = SettingRows.create();
    }

    @Override
    protected void init() {
        panelHeight = Math.min(MAX_HEIGHT, LIST_TOP + rowsHeight() + LIST_PADDING_BOTTOM);
        listBottom = panelHeight - LIST_PADDING_BOTTOM;
        // Line up with the lens menu's panel, so opening settings reads as turning a page.
        left = (width - WIDTH) / 2;
        top = Mth.clamp((height - parent.getYSize()) / 2, 0, Math.max(0, height - panelHeight));
        scroll = Mth.clamp(scroll, 0, maxScroll());
    }

    /** Keep the world running: the lens menu underneath is still open on the server. */
    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        // The server closed the lens menu (e.g. the lens left the player's hand): close this as well.
        if (minecraft.player == null || minecraft.player.containerMenu != menu) {
            minecraft.setScreen(null);
        }
    }

    // ---- rendering -------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        graphics.blit(BACKGROUND, left, top, 0, 0, WIDTH, panelHeight - BOTTOM_EDGE);
        graphics.blit(BACKGROUND, left, top + panelHeight - BOTTOM_EDGE, 0, MAX_HEIGHT - BOTTOM_EDGE, WIDTH,
                BOTTOM_EDGE);
        boolean backHovered = isOverBack(mouseX, mouseY);
        graphics.blit(LensScreen.PANEL, left + BACK_X, top + BACK_Y, LensScreen.BACK_U, LensScreen.BUTTONS_V,
                BACK_SIZE, BACK_SIZE);
        if (backHovered) {
            graphics.blit(LensScreen.PANEL, left + BACK_X, top + BACK_Y, LensScreen.HOVER_U, LensScreen.BUTTONS_V,
                    BACK_SIZE, BACK_SIZE);
        }
        graphics.drawString(font, title, left + (WIDTH - font.width(title)) / 2, top + 11, TITLE_COLOR, false);

        graphics.enableScissor(left + 5, top + LIST_TOP - 1, left + WIDTH - 5, top + listBottom);
        boolean inList = isInList(mouseX, mouseY);
        int y = top + LIST_TOP - (int) scroll;
        for (SettingRow row : rows) {
            int rowMouseX = inList ? mouseX : Integer.MIN_VALUE;
            row.render(graphics, font, left + LIST_X, y, LIST_WIDTH, rowMouseX, mouseY, menu.getSetting(row.setting()));
            y += row.height();
            graphics.fill(left + LIST_X, y - 1, left + LIST_X + LIST_WIDTH, y, SEPARATOR_COLOR);
        }
        graphics.disableScissor();

        if (maxScroll() > 0) {
            int track = listBottom - LIST_TOP;
            int thumb = Math.max(12, track * track / (track + maxScroll()));
            int thumbY = top + LIST_TOP + (int) ((track - thumb) * scroll / maxScroll());
            graphics.fill(left + WIDTH - 8, thumbY, left + WIDTH - 6, thumbY + thumb, 0xC0E8BA3E);
        }

        super.render(graphics, mouseX, mouseY, partialTick);

        List<Component> tooltip = backHovered ? List.of(Component.translatable("gui.frequencylens.back")) : null;
        if (tooltip == null && inList) {
            SettingRow row = rowAt(mouseY);
            if (row != null) {
                tooltip = row.tooltip(mouseX, mouseY, left + LIST_X, rowY(row), LIST_WIDTH, menu.getSetting(row.setting()));
            }
        }
        if (tooltip != null) {
            graphics.renderComponentTooltip(font, tooltip, mouseX, mouseY);
        }
    }

    // ---- input -----------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && isOverBack(mouseX, mouseY)) {
            playClick();
            onClose();
            return true;
        }
        if (button == 0 && isInList(mouseX, mouseY)) {
            SettingRow row = rowAt(mouseY);
            if (row != null) {
                int value = row.clicked(mouseX, mouseY, left + LIST_X, rowY(row), LIST_WIDTH,
                        menu.getSetting(row.setting()));
                if (value != SettingRow.NO_CHANGE) {
                    playClick();
                    change(row.setting(), value);
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (maxScroll() > 0) {
            scroll = Mth.clamp(scroll - delta * 12, 0, maxScroll());
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // The inventory key goes back too, as it would close the menu it was opened from.
        if (minecraft.options.keyInventory.matches(keyCode, scanCode)) {
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    /** Back to the lens menu, which is still open. */
    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    /** Shows the new value at once and asks the server to store it on the lens. */
    public void change(LensSetting setting, int value) {
        menu.changeSetting(setting, value);
        LensNetwork.sendToServer(new ChangeSettingPacket(menu.containerId, setting.id(), value));
    }

    /** Switches a storage kind on or off for this lens's searches. */
    public void toggleSource(SourceType type) {
        change(SearchSourcesSetting.INSTANCE, SearchSourcesSetting.toggled(menu.getSources(), type));
    }

    /** Screen position of the middle of a storage kind's toggle, for tests and tooling. */
    public int[] toggleCenter(SourceType type) {
        for (SettingRow row : rows) {
            if (row instanceof SourceTogglesRow toggles) {
                return toggles.toggleCenter(type, left + LIST_X, rowY(row), LIST_WIDTH);
            }
        }
        return new int[] {0, 0};
    }

    /** Screen position of the middle of a yes/no setting's switch, for tests and tooling. */
    public int[] switchCenter(LensSetting setting) {
        for (SettingRow row : rows) {
            if (row instanceof SwitchRow toggle && row.setting() == setting) {
                return toggle.switchCenter(left + LIST_X, rowY(row), LIST_WIDTH);
            }
        }
        return new int[] {0, 0};
    }

    /** Screen position of the middle of the back button, for tests and tooling. */
    public int[] backButtonCenter() {
        return new int[] {left + BACK_X + BACK_SIZE / 2, top + BACK_Y + BACK_SIZE / 2};
    }

    // ---- layout ----------------------------------------------------------------------------------

    private int rowY(SettingRow target) {
        int y = top + LIST_TOP - (int) scroll;
        for (SettingRow row : rows) {
            if (row == target) {
                return y;
            }
            y += row.height();
        }
        return y;
    }

    @Nullable
    private SettingRow rowAt(double mouseY) {
        int y = top + LIST_TOP - (int) scroll;
        for (SettingRow row : rows) {
            if (mouseY >= y && mouseY < y + row.height()) {
                return row;
            }
            y += row.height();
        }
        return null;
    }

    private int rowsHeight() {
        int total = 0;
        for (SettingRow row : rows) {
            total += row.height();
        }
        return total;
    }

    private int maxScroll() {
        return Math.max(0, rowsHeight() - (listBottom - LIST_TOP));
    }

    private boolean isInList(double mouseX, double mouseY) {
        return mouseX >= left + 5 && mouseX < left + WIDTH - 5 && mouseY >= top + LIST_TOP && mouseY < top + listBottom;
    }

    private boolean isOverBack(double mouseX, double mouseY) {
        return mouseX >= left + BACK_X && mouseX < left + BACK_X + BACK_SIZE
                && mouseY >= top + BACK_Y && mouseY < top + BACK_Y + BACK_SIZE;
    }

    private void playClick() {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }
}
