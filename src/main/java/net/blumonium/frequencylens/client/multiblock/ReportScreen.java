package net.blumonium.frequencylens.client.multiblock;

import net.blumonium.frequencylens.FrequencyLens;
import net.blumonium.frequencylens.client.FluidIcons;
import net.blumonium.frequencylens.multiblock.MachineReport.Icon;
import net.blumonium.frequencylens.multiblock.MachineReport.Problem;
import net.blumonium.frequencylens.multiblock.MachineReport;
import net.blumonium.frequencylens.network.LensNetwork;
import net.blumonium.frequencylens.network.StopWatchPacket;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A panel with a header and a list that scrolls, for something that was looked at with a lens or is being watched. */
abstract class ReportScreen extends Screen {
    private static final ResourceLocation BACKGROUND = FrequencyLens.id("textures/gui/multiblock_report.png");
    static final int WIDTH = 232;
    /** Full height of the panel texture; longer reports scroll. */
    private static final int MAX_HEIGHT = 220;
    private static final int BOTTOM_EDGE = 8;
    static final int HEADER_HEIGHT = 33;
    static final int CONTENT_X = 10;
    static final int CONTENT_WIDTH = WIDTH - 2 * CONTENT_X;
    private static final int PADDING_BOTTOM = 9;
    static final int LINE_HEIGHT = 10;

    private static final int TITLE_COLOR = 0xEAD9FF;
    static final int STATUS_COLOR = 0xFFD45A;
    static final int DIM_COLOR = 0xB49AD6;
    static final int GOOD_COLOR = 0x78EBD7;
    private static final int SEPARATOR_COLOR = 0x60B49AD6;
    /** By {@link MachineReport.SlotState}. */
    static final int[] STATE_COLORS = {0xFF3FA66B, 0xFFE8A13E, 0xFFE05252};

    /** Which watch this shows, or 0 for none. */
    private int watch;
    private int seconds;
    private boolean over;
    int left;
    int top;
    private int panelHeight;
    private int contentHeight;
    double scroll;
    /** Tooltip of whatever the mouse is over, found while drawing. */
    List<Component> tooltip = List.of();

    /** @param watch which watch this shows, or 0 for none */
    ReportScreen(Component title, int watch, int seconds, boolean over) {
        super(title);
        this.watch = watch;
        this.seconds = seconds;
        this.over = over;
    }

    /** What to draw in the header; its size is that of an item. */
    abstract void drawIcon(GuiGraphics graphics, int x, int y);

    abstract Component name();

    abstract Component status();

    /** What the clock says when the mouse is over it, while updates come in or after that. */
    abstract Component clockTooltip(boolean live);

    /**
     * Draws everything below the header from {@code y} down and returns its height. With null graphics it
     * only measures, so the layout can't differ from what is drawn.
     */
    abstract int content(@Nullable GuiGraphics graphics, int x, int y, int mouseX, int mouseY);

    // ---- watching --------------------------------------------------------------------------------

    boolean shows(int watch) {
        return this.watch == watch;
    }

    /** Called after the subclass has taken over what is new. */
    void update(int seconds, boolean over) {
        this.seconds = seconds;
        this.over = over;
        layout();
    }

    /** How long it has been watched, or -1 if this is a snapshot. */
    public int watchedSeconds() {
        return watch == 0 ? -1 : seconds;
    }

    /** Whether more updates will come. */
    public boolean isLive() {
        return !over;
    }

    /** Also called when another screen takes this one's place. */
    @Override
    public void removed() {
        // There is no connection left when this closes because the player leaves the world.
        if (isLive() && minecraft.getConnection() != null) {
            over = true;
            LensNetwork.sendToServer(new StopWatchPacket(watch));
        }
    }

    /** Says how long it takes until what is shown can be relied on. Returns where that ends. */
    final int early(GuiGraphics graphics, int settledSeconds, int x, int y) {
        int early = settledSeconds - seconds;
        return watch == 0 || early <= 0 ? y
                : lines(graphics, isLive() ? Component.translatable("frequencylens.machine.early", early)
                : Component.translatable("frequencylens.machine.early_over", seconds), x, y, STATUS_COLOR) + 4;
    }

    // ---- layout ----------------------------------------------------------------------------------

    @Override
    protected void init() {
        layout();
    }

    final void layout() {
        contentHeight = content(null, 0, 0, 0, 0);
        panelHeight = Math.min(Math.min(MAX_HEIGHT, height - 8), HEADER_HEIGHT + contentHeight + PADDING_BOTTOM);
        left = (width - WIDTH) / 2;
        // Placed as if at full height, so everything stays put when the content changes.
        top = Math.max(4, (height - Math.min(MAX_HEIGHT, height - 8)) / 2);
        scroll = Mth.clamp(scroll, 0, maxScroll());
    }

    private int maxScroll() {
        return Math.max(0, HEADER_HEIGHT + contentHeight + PADDING_BOTTOM - panelHeight);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---- rendering -------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        tooltip = List.of();
        graphics.blit(BACKGROUND, left, top, 0, 0, WIDTH, panelHeight - BOTTOM_EDGE);
        graphics.blit(BACKGROUND, left, top + panelHeight - BOTTOM_EDGE, 0, MAX_HEIGHT - BOTTOM_EDGE, WIDTH, BOTTOM_EDGE);

        drawIcon(graphics, left + CONTENT_X, top + 9);
        int textWidth = CONTENT_WIDTH - 22;
        graphics.drawString(font, clip(name(), textWidth - clock(graphics, mouseX, mouseY)), left + CONTENT_X + 22, top + 9, TITLE_COLOR, false);
        graphics.drawString(font, clip(status(), textWidth), left + CONTENT_X + 22, top + 20, STATUS_COLOR, false);
        if (font.width(status()) > textWidth && mouseY >= top + 18 && mouseY < top + 30
                && mouseX >= left && mouseX < left + WIDTH) {
            tooltip = List.of(status());
        }

        int viewTop = top + HEADER_HEIGHT;
        int viewBottom = top + panelHeight - PADDING_BOTTOM + 2;
        boolean inView = mouseX >= left && mouseX < left + WIDTH && mouseY >= viewTop && mouseY < viewBottom;
        graphics.enableScissor(left + 5, viewTop, left + WIDTH - 5, viewBottom);
        content(graphics, left + CONTENT_X, viewTop - (int) scroll, inView ? mouseX : Integer.MIN_VALUE, mouseY);
        graphics.disableScissor();

        if (maxScroll() > 0) {
            int track = viewBottom - viewTop;
            int thumb = Math.max(12, track * track / (track + maxScroll()));
            int thumbY = viewTop + (int) ((track - thumb) * scroll / maxScroll());
            graphics.fill(left + WIDTH - 8, thumbY, left + WIDTH - 6, thumbY + thumb, 0xC0E8BA3E);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        if (!tooltip.isEmpty()) {
            graphics.renderComponentTooltip(font, tooltip, mouseX, mouseY);
        }
    }

    /** How long it has been watched, in the top right corner. Returns the width it takes. */
    private int clock(GuiGraphics graphics, int mouseX, int mouseY) {
        if (watch == 0) {
            return 0;
        }
        String time = String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
        int width = font.width(time) + 8;
        int x = left + CONTENT_X + CONTENT_WIDTH - width;
        int colour = isLive() ? GOOD_COLOR : DIM_COLOR;
        // The dot blinks for as long as updates come in.
        if (!isLive() || Util.getMillis() % 1000 < 600) {
            graphics.fill(x, top + 11, x + 5, top + 16, 0xFF000000 | colour);
        }
        graphics.drawString(font, time, x + 8, top + 9, colour, false);
        if (over(mouseX, mouseY, x, top + 8, width, 10)) {
            tooltip = List.of(clockTooltip(isLive()));
        }
        return width + 6;
    }

    /** Wrapped text over the full width. Returns where it ends. */
    final int lines(GuiGraphics graphics, Component text, int x, int y, int colour) {
        for (FormattedCharSequence line : font.split(text, CONTENT_WIDTH)) {
            if (graphics != null) {
                graphics.drawString(font, line, x, y, colour, false);
            }
            y += LINE_HEIGHT;
        }
        return y;
    }

    final int heading(GuiGraphics graphics, Component text, int x, int y) {
        if (graphics != null) {
            graphics.drawString(font, text, x, y, DIM_COLOR, false);
            graphics.fill(x + font.width(text) + 4, y + 4, x + CONTENT_WIDTH, y + 5, SEPARATOR_COLOR);
        }
        return y + LINE_HEIGHT + 2;
    }

    final int problems(GuiGraphics graphics, List<Problem> problems, int x, int y, int mouseX, int mouseY) {
        for (Problem problem : problems) {
            List<FormattedCharSequence> lines = font.split(problem.text(), CONTENT_WIDTH - 22);
            int rowHeight = Math.max(18, lines.size() * LINE_HEIGHT + 2);
            if (graphics != null) {
                if (problem.icon().isEmpty()) {
                    graphics.drawString(font, "!", x + 7, y + 4, STATE_COLORS[2], false);
                } else {
                    icon(graphics, problem.icon(), x, y);
                    if (over(mouseX, mouseY, x, y, 16)) {
                        tooltip = iconTooltip(problem.icon());
                    }
                }
                int textY = y + (rowHeight - 2 - lines.size() * LINE_HEIGHT) / 2 + 1;
                for (FormattedCharSequence line : lines) {
                    graphics.drawString(font, line, x + 22, textY, 0xFFFFFF, false);
                    textY += LINE_HEIGHT;
                }
            }
            y += rowHeight;
        }
        return y + 4;
    }

    final void icon(GuiGraphics graphics, Icon icon, int x, int y) {
        if (!icon.fluid().isEmpty()) {
            FluidIcons.draw(graphics, icon.fluid(), x, y);
        } else if (!icon.items().isEmpty()) {
            ItemStack stack = current(icon);
            graphics.renderFakeItem(stack, x, y);
            graphics.renderItemDecorations(font, stack, x, y);
        }
    }

    /** Any-of ingredients take turns, one a second. */
    static ItemStack current(Icon icon) {
        return icon.items().get((int) (Util.getMillis() / 1000 % icon.items().size()));
    }

    final List<Component> iconTooltip(Icon icon) {
        if (!icon.fluid().isEmpty()) {
            return new ArrayList<>(List.of(icon.fluid().getDisplayName()));
        }
        return icon.items().isEmpty() ? new ArrayList<>()
                : new ArrayList<>(current(icon).getTooltipLines(minecraft.player, TooltipFlag.NORMAL));
    }

    final FormattedCharSequence clip(Component text, int maxWidth) {
        if (font.width(text) <= maxWidth) {
            return text.getVisualOrderText();
        }
        return Language.getInstance().getVisualOrder(
                FormattedText.composite(font.substrByWidth(text, maxWidth - font.width("...")),
                        FormattedText.of("...")));
    }

    static boolean over(int mouseX, int mouseY, int x, int y, int size) {
        return over(mouseX, mouseY, x, y, size, size);
    }

    static boolean over(int mouseX, int mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    // ---- input -----------------------------------------------------------------------------------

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
        if (minecraft.options.keyInventory.matches(keyCode, scanCode)) {
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
