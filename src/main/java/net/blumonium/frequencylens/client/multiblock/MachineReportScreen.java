package net.blumonium.frequencylens.client.multiblock;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.blumonium.frequencylens.FrequencyLens;
import net.blumonium.frequencylens.client.FluidIcons;
import net.blumonium.frequencylens.client.LensScreen;
import net.blumonium.frequencylens.multiblock.MachineReport;
import net.blumonium.frequencylens.multiblock.MachineReport.Icon;
import net.blumonium.frequencylens.multiblock.MachineReport.Limit;
import net.blumonium.frequencylens.multiblock.MachineReport.Problem;
import net.blumonium.frequencylens.multiblock.MachineReport.RecipeMatch;
import net.blumonium.frequencylens.multiblock.MachineReport.Slot;
import net.blumonium.frequencylens.multiblock.MachineReport.SlotState;
import net.blumonium.frequencylens.multiblock.MultiblockInspector;
import net.blumonium.frequencylens.network.LensNetwork;
import net.blumonium.frequencylens.network.MachineReportPacket;
import net.blumonium.frequencylens.network.StopWatchPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Why a formed multiblock isn't running: what is wrong with the machine, then the recipes closest to what
 * its hatches hold (one at a time, best first) with everything each one lacks. For a machine that was watched
 * while it ran: what holds it back, and what each of its parts allows. That one is updated every second until the
 * screen is closed; any other is a snapshot.
 */
public class MachineReportScreen extends Screen {
    private static final ResourceLocation BACKGROUND = FrequencyLens.id("textures/gui/multiblock_report.png");
    private static final int WIDTH = 232;
    /** Full height of the panel texture; longer reports scroll. */
    private static final int MAX_HEIGHT = 220;
    private static final int BOTTOM_EDGE = 8;
    private static final int HEADER_HEIGHT = 33;
    private static final int CONTENT_X = 10;
    private static final int CONTENT_WIDTH = WIDTH - 2 * CONTENT_X;
    private static final int PADDING_BOTTOM = 9;
    private static final int LINE_HEIGHT = 10;
    private static final int SLOT = 20;
    private static final int SLOTS_PER_ROW = 4;
    private static final int BUTTON = 20;

    private static final int TITLE_COLOR = 0xEAD9FF;
    private static final int STATUS_COLOR = 0xFFD45A;
    private static final int DIM_COLOR = 0xB49AD6;
    private static final int GOOD_COLOR = 0x78EBD7;
    private static final int SEPARATOR_COLOR = 0x60B49AD6;
    private static final int[] SLOT_COLORS = {0xFF3FA66B, 0xFFE8A13E, 0xFFE05252};

    private static final DecimalFormat CHANCE = new DecimalFormat("0.##", DecimalFormatSymbols.getInstance(Locale.ROOT));

    private MachineReportPacket packet;
    private MachineReport report;
    private int shown;
    /** Where the recipe part starts, below the top of the content. */
    private int recipeY;
    private int left;
    private int top;
    private int panelHeight;
    private int contentHeight;
    private double scroll;
    /** Tooltip of whatever the mouse is over, found while drawing. */
    private List<Component> tooltip = List.of();

    public MachineReportScreen(MachineReportPacket packet) {
        super(packet.report().name());
        this.packet = packet;
        this.report = packet.report();
    }

    /** Opens the screen, or updates it. An update for a screen that was just closed is too late. */
    public static void show(MachineReportPacket packet) {
        Minecraft minecraft = Minecraft.getInstance();
        if (packet.watch() == 0 || packet.seconds() == 0 && !packet.over()) {
            minecraft.setScreen(new MachineReportScreen(packet));
        } else if (minecraft.screen instanceof MachineReportScreen screen && screen.packet.watch() == packet.watch()) {
            screen.update(packet);
        }
    }

    public MachineReport report() {
        return report;
    }

    /** How long the machine has been watched, or -1 if this is a snapshot. */
    public int watchedSeconds() {
        return packet.watch() == 0 ? -1 : packet.seconds();
    }

    /** Whether more updates will come. */
    public boolean isLive() {
        return !packet.over();
    }

    private void update(MachineReportPacket packet) {
        this.packet = packet;
        this.report = packet.report();
        shown = Mth.clamp(shown, 0, Math.max(0, report.recipes().size() - 1));
        layout();
    }

    /** Also called when another screen takes this one's place. */
    @Override
    public void removed() {
        // There is no connection left when this closes because the player leaves the world.
        if (isLive() && minecraft.getConnection() != null) {
            packet = new MachineReportPacket(report, packet.watch(), packet.seconds(), true);
            LensNetwork.sendToServer(new StopWatchPacket(packet.watch()));
        }
    }

    /** The recipe being shown, counted from 0. */
    public int shownRecipe() {
        return shown;
    }

    @Override
    protected void init() {
        layout();
    }

    private void layout() {
        contentHeight = content(null, 0, 0, 0, 0);
        panelHeight = Math.min(Math.min(MAX_HEIGHT, height - 8), HEADER_HEIGHT + contentHeight + PADDING_BOTTOM);
        left = (width - WIDTH) / 2;
        // Placed as if at full height, so the buttons stay put when paging between recipes.
        top = Math.max(4, (height - Math.min(MAX_HEIGHT, height - 8)) / 2);
        scroll = Mth.clamp(scroll, 0, maxScroll());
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

        graphics.renderFakeItem(report.icon(), left + CONTENT_X, top + 9);
        int textWidth = CONTENT_WIDTH - 22;
        graphics.drawString(font, clip(report.name(), textWidth - clock(graphics, mouseX, mouseY)), left + CONTENT_X + 22, top + 9, TITLE_COLOR, false);
        graphics.drawString(font, clip(report.status(), textWidth), left + CONTENT_X + 22, top + 20, STATUS_COLOR, false);
        if (font.width(report.status()) > textWidth && mouseY >= top + 18 && mouseY < top + 30
                && mouseX >= left && mouseX < left + WIDTH) {
            tooltip = List.of(report.status());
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

    /**
     * Draws everything below the header from {@code y} down and returns its height. With null graphics it
     * only measures, so the layout can't differ from what is drawn.
     */
    private int content(GuiGraphics graphics, int x, int y, int mouseX, int mouseY) {
        int start = y;
        y += 4;
        int early = MultiblockInspector.Observation.SETTLED_SECONDS - packet.seconds();
        if (packet.watch() != 0 && early > 0) {
            y = lines(graphics, isLive() ? Component.translatable("frequencylens.machine.early", early)
                    : Component.translatable("frequencylens.machine.early_over", packet.seconds()), x, y, STATUS_COLOR) + 4;
        }
        if (!report.problems().isEmpty()) {
            y = heading(graphics, Component.translatable(report.limits().isEmpty()
                    ? "frequencylens.machine.heading.machine" : "frequencylens.machine.heading.limit"), x, y);
            y = problems(graphics, report.problems(), x, y, mouseX, mouseY);
        }
        if (!report.limits().isEmpty()) {
            y = heading(graphics, Component.translatable("frequencylens.machine.heading.parts"), x, y);
            y = limits(graphics, report.limits(), x, y, mouseX, mouseY);
        }
        if (report.recipes().isEmpty()) {
            return lines(graphics, report.hint(), x, y, DIM_COLOR) - start + 2;
        }
        recipeY = y - start;
        RecipeMatch recipe = report.recipes().get(shown);
        y = recipeHeader(graphics, recipe, x, y, mouseX, mouseY);
        y = slots(graphics, recipe, x, y + 4, mouseX, mouseY) + 4;
        if (recipe.problems().isEmpty()) {
            Component text = Component.translatable(report.problems().isEmpty()
                    ? "frequencylens.machine.recipe_ready" : "frequencylens.machine.recipe_fine");
            y = lines(graphics, text, x, y, GOOD_COLOR);
        } else {
            y = heading(graphics, Component.translatable("frequencylens.machine.heading.recipe"), x, y);
            y = problems(graphics, recipe.problems(), x, y, mouseX, mouseY);
        }
        return y - start;
    }

    /** How long the machine has been watched, in the top right corner. Returns the width it takes. */
    private int clock(GuiGraphics graphics, int mouseX, int mouseY) {
        if (packet.watch() == 0) {
            return 0;
        }
        String time = String.format(Locale.ROOT, "%d:%02d", packet.seconds() / 60, packet.seconds() % 60);
        int width = font.width(time) + 8;
        int x = left + CONTENT_X + CONTENT_WIDTH - width;
        int colour = isLive() ? GOOD_COLOR : DIM_COLOR;
        // The dot blinks for as long as updates come in.
        if (!isLive() || Util.getMillis() % 1000 < 600) {
            graphics.fill(x, top + 11, x + 5, top + 16, 0xFF000000 | colour);
        }
        graphics.drawString(font, time, x + 8, top + 9, colour, false);
        if (over(mouseX, mouseY, x, top + 8, width, 10)) {
            tooltip = List.of(Component.translatable(isLive() ? "frequencylens.machine.live" : "frequencylens.machine.live_over"));
        }
        return width + 6;
    }

    /** Wrapped text over the full width. Returns where it ends. */
    private int lines(GuiGraphics graphics, Component text, int x, int y, int colour) {
        for (FormattedCharSequence line : font.split(text, CONTENT_WIDTH)) {
            if (graphics != null) {
                graphics.drawString(font, line, x, y, colour, false);
            }
            y += LINE_HEIGHT;
        }
        return y;
    }

    private int heading(GuiGraphics graphics, Component text, int x, int y) {
        if (graphics != null) {
            graphics.drawString(font, text, x, y, DIM_COLOR, false);
            graphics.fill(x + font.width(text) + 4, y + 4, x + CONTENT_WIDTH, y + 5, SEPARATOR_COLOR);
        }
        return y + LINE_HEIGHT + 2;
    }

    private int problems(GuiGraphics graphics, List<Problem> problems, int x, int y, int mouseX, int mouseY) {
        for (Problem problem : problems) {
            List<FormattedCharSequence> lines = font.split(problem.text(), CONTENT_WIDTH - 22);
            int rowHeight = Math.max(18, lines.size() * LINE_HEIGHT + 2);
            if (graphics != null) {
                if (problem.icon().isEmpty()) {
                    graphics.drawString(font, "!", x + 7, y + 4, SLOT_COLORS[2], false);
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

    private int limits(GuiGraphics graphics, List<Limit> limits, int x, int y, int mouseX, int mouseY) {
        for (Limit limit : limits) {
            if (graphics != null) {
                int colour = SLOT_COLORS[limit.state().ordinal()];
                if (limit.state() == SlotState.MISSING) {
                    graphics.fill(x - 2, y - 1, x + CONTENT_WIDTH + 2, y + 17, 0x40E05252);
                }
                icon(graphics, limit.icon(), x, y);
                if (over(mouseX, mouseY, x, y, 16)) {
                    tooltip = iconTooltip(limit.icon());
                }
                int valueWidth = font.width(limit.value());
                graphics.drawString(font, clip(limit.label(), CONTENT_WIDTH - 28 - valueWidth), x + 22, y + 4, 0xFFFFFF, false);
                graphics.drawString(font, limit.value(), x + CONTENT_WIDTH - valueWidth, y + 4, colour, false);
            }
            y += 18;
        }
        return y + 4;
    }

    private int recipeHeader(GuiGraphics graphics, RecipeMatch recipe, int x, int y, int mouseX, int mouseY) {
        int count = report.recipes().size();
        if (graphics != null) {
            int textX = x;
            int textWidth = CONTENT_WIDTH;
            if (count > 1) {
                button(graphics, x, y, false, over(mouseX, mouseY, x, y, BUTTON));
                button(graphics, x + CONTENT_WIDTH - BUTTON, y, true, over(mouseX, mouseY, x + CONTENT_WIDTH - BUTTON, y, BUTTON));
                textX += BUTTON + 4;
                textWidth -= 2 * (BUTTON + 4);
            }
            centred(graphics, clip(recipe.title(), textWidth), textX, y, textWidth, 0xFFFFFF);
            Component details = count == 1 ? recipe.details()
                    : Component.translatable("frequencylens.machine.page", shown + 1, count, recipe.details());
            centred(graphics, clip(details, textWidth), textX, y + 11, textWidth, DIM_COLOR);
            if (font.width(recipe.title()) > textWidth && over(mouseX, mouseY, textX, y, textWidth, BUTTON)) {
                tooltip = List.of(recipe.title(), recipe.details().copy().withStyle(ChatFormatting.GRAY));
            }
        }
        return y + BUTTON + 2;
    }

    /** Paging buttons reuse the settings screen's back arrow, mirrored for "next". */
    private void button(GuiGraphics graphics, int x, int y, boolean next, boolean hovered) {
        if (next) {
            graphics.pose().pushPose();
            graphics.pose().translate(x + BUTTON, y, 0);
            graphics.pose().mulPose(Axis.YP.rotationDegrees(180));
            RenderSystem.disableCull();
            graphics.blit(LensScreen.PANEL, 0, 0, LensScreen.BACK_U, LensScreen.BUTTONS_V, BUTTON, BUTTON);
            RenderSystem.enableCull();
            graphics.pose().popPose();
        } else {
            graphics.blit(LensScreen.PANEL, x, y, LensScreen.BACK_U, LensScreen.BUTTONS_V, BUTTON, BUTTON);
        }
        if (hovered) {
            graphics.blit(LensScreen.PANEL, x, y, LensScreen.HOVER_U, LensScreen.BUTTONS_V, BUTTON, BUTTON);
        }
    }

    /** Ingredients on the left, products on the right, each framed by whether it is there or fits. */
    private int slots(GuiGraphics graphics, RecipeMatch recipe, int x, int y, int mouseX, int mouseY) {
        int inputRows = rows(recipe.inputs());
        int outputRows = rows(recipe.outputs());
        int height = Math.max(1, Math.max(inputRows, outputRows)) * SLOT;
        if (graphics != null) {
            grid(graphics, recipe.inputs(), true, x, y, mouseX, mouseY);
            int outputX = x + CONTENT_WIDTH - SLOTS_PER_ROW * SLOT;
            grid(graphics, recipe.outputs(), false, outputX, y, mouseX, mouseY);
            int arrowX = x + CONTENT_WIDTH / 2;
            int arrowY = y + height / 2;
            graphics.fill(arrowX - 9, arrowY - 1, arrowX + 5, arrowY + 1, 0xFFE8BA3E);
            for (int i = 0; i < 5; i++) {
                graphics.fill(arrowX + 4 + i, arrowY - 5 + i, arrowX + 5 + i, arrowY + 5 - i, 0xFFE8BA3E);
            }
        }
        return y + height;
    }

    private static int rows(List<Slot> slots) {
        return (slots.size() + SLOTS_PER_ROW - 1) / SLOTS_PER_ROW;
    }

    private void grid(GuiGraphics graphics, List<Slot> slots, boolean input, int x, int y, int mouseX, int mouseY) {
        for (int i = 0; i < slots.size(); i++) {
            Slot slot = slots.get(i);
            int slotX = x + i % SLOTS_PER_ROW * SLOT;
            int slotY = y + i / SLOTS_PER_ROW * SLOT;
            graphics.fill(slotX, slotY, slotX + 18, slotY + 18, SLOT_COLORS[slot.state().ordinal()]);
            graphics.fill(slotX + 1, slotY + 1, slotX + 17, slotY + 17, 0xFF160A24);
            icon(graphics, slot.icon(), slotX + 1, slotY + 1);
            if (slot.need() > 1 || !slot.icon().fluid().isEmpty()) {
                amount(graphics, shorten(slot.need()), slotX + 18, slotY + 18);
            }
            if (over(mouseX, mouseY, slotX, slotY, 18)) {
                tooltip = slotTooltip(slot, input);
            }
        }
    }

    /** A stack count in the slot's bottom right corner, at half size when it wouldn't fit. */
    private void amount(GuiGraphics graphics, String text, int right, int bottom) {
        float scale = font.width(text) > 16 ? 0.5F : 1F;
        graphics.pose().pushPose();
        graphics.pose().translate(right - 1 - font.width(text) * scale, bottom - 1 - 8 * scale, 200);
        graphics.pose().scale(scale, scale, 1);
        graphics.drawString(font, text, 0, 0, 0xFFFFFF, true);
        graphics.pose().popPose();
    }

    private static String shorten(long amount) {
        if (amount < 10_000) {
            return Long.toString(amount);
        }
        String[] units = {"k", "M", "G", "T", "P", "E"};
        double value = amount;
        int unit = -1;
        while (value >= 1000 && unit < units.length - 1) {
            value /= 1000;
            unit++;
        }
        return (value >= 100 || value == Math.floor(value) ? String.format(Locale.ROOT, "%.0f", value)
                : String.format(Locale.ROOT, "%.1f", value)) + units[unit];
    }

    private void icon(GuiGraphics graphics, Icon icon, int x, int y) {
        if (!icon.fluid().isEmpty()) {
            FluidIcons.draw(graphics, icon.fluid(), x, y);
        } else if (!icon.items().isEmpty()) {
            ItemStack stack = current(icon);
            graphics.renderFakeItem(stack, x, y);
            graphics.renderItemDecorations(font, stack, x, y);
        }
    }

    /** Any-of ingredients take turns, one a second. */
    private static ItemStack current(Icon icon) {
        return icon.items().get((int) (Util.getMillis() / 1000 % icon.items().size()));
    }

    private List<Component> iconTooltip(Icon icon) {
        if (!icon.fluid().isEmpty()) {
            return new ArrayList<>(List.of(icon.fluid().getDisplayName()));
        }
        return icon.items().isEmpty() ? new ArrayList<>()
                : new ArrayList<>(current(icon).getTooltipLines(minecraft.player, TooltipFlag.NORMAL));
    }

    private List<Component> slotTooltip(Slot slot, boolean input) {
        List<Component> lines = iconTooltip(slot.icon());
        String unit = slot.icon().fluid().isEmpty() ? "" : " mB";
        ChatFormatting colour = slot.state() == SlotState.OK ? ChatFormatting.GREEN
                : slot.state() == SlotState.SHORT ? ChatFormatting.GOLD : ChatFormatting.RED;
        if (input) {
            lines.add(Component.translatable(slot.perTick() ? "frequencylens.machine.slot.input_tick"
                    : "frequencylens.machine.slot.input", format(slot.need()) + unit, format(slot.have()) + unit)
                    .withStyle(colour));
            if (!slot.consumed()) {
                lines.add(Component.translatable("frequencylens.machine.slot.kept").withStyle(ChatFormatting.GRAY));
            }
        } else {
            lines.add(Component.translatable("frequencylens.machine.slot.output", format(slot.need()) + unit)
                    .withStyle(ChatFormatting.GRAY));
            if (slot.chance() < 100) {
                lines.add(Component.translatable("frequencylens.machine.slot.chance",
                        CHANCE.format(slot.chance())).withStyle(ChatFormatting.GRAY));
            }
            if (slot.state() != SlotState.OK) {
                lines.add(Component.translatable("frequencylens.machine.slot.no_room").withStyle(colour));
            }
        }
        return lines;
    }

    private static String format(long amount) {
        return String.format(Locale.ROOT, "%,d", amount);
    }

    private FormattedCharSequence clip(Component text, int maxWidth) {
        if (font.width(text) <= maxWidth) {
            return text.getVisualOrderText();
        }
        return Language.getInstance().getVisualOrder(
                FormattedText.composite(font.substrByWidth(text, maxWidth - font.width("...")),
                        FormattedText.of("...")));
    }

    private void centred(GuiGraphics graphics, FormattedCharSequence text, int x, int y, int width, int colour) {
        graphics.drawString(font, text, x + (width - font.width(text)) / 2, y, colour, false);
    }

    private static boolean over(int mouseX, int mouseY, int x, int y, int size) {
        return over(mouseX, mouseY, x, y, size, size);
    }

    private static boolean over(int mouseX, int mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    // ---- input -----------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && report.recipes().size() > 1 && mouseY >= top + HEADER_HEIGHT) {
            for (boolean next : new boolean[] {false, true}) {
                int[] centre = pageButtonCenter(next);
                if (Math.abs(mouseX - centre[0]) <= BUTTON / 2.0 && Math.abs(mouseY - centre[1]) <= BUTTON / 2.0) {
                    page(next ? 1 : -1);
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    /** Screen position of the middle of a paging button (also used by the dev screenshot harness). */
    public int[] pageButtonCenter(boolean next) {
        return new int[] {left + CONTENT_X + (next ? CONTENT_WIDTH - BUTTON / 2 : BUTTON / 2),
                top + HEADER_HEIGHT - (int) scroll + recipeY + BUTTON / 2};
    }

    private void page(int step) {
        int count = report.recipes().size();
        if (count > 1) {
            shown = Math.floorMod(shown + step, count);
            layout();
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }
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
        if (minecraft.options.keyInventory.matches(keyCode, scanCode)) {
            onClose();
            return true;
        }
        if (keyCode == InputConstants.KEY_LEFT
                || keyCode == InputConstants.KEY_RIGHT) {
            page(keyCode == InputConstants.KEY_RIGHT ? 1 : -1);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private int maxScroll() {
        return Math.max(0, HEADER_HEIGHT + contentHeight + PADDING_BOTTOM - panelHeight);
    }
}
