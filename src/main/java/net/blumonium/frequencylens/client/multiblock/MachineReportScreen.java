package net.blumonium.frequencylens.client.multiblock;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.blumonium.frequencylens.client.LensScreen;
import net.blumonium.frequencylens.multiblock.MachineReport.Limit;
import net.blumonium.frequencylens.multiblock.MachineReport.RecipeMatch;
import net.blumonium.frequencylens.multiblock.MachineReport.SlotState;
import net.blumonium.frequencylens.multiblock.MachineReport;
import net.blumonium.frequencylens.multiblock.MultiblockInspector;
import net.blumonium.frequencylens.network.MachineReportPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.blumonium.frequencylens.multiblock.MachineReport.Slot;
import org.jetbrains.annotations.Nullable;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.Locale;

/**
 * Why a formed multiblock isn't running: what is wrong with the machine, then the recipes closest to what
 * its hatches hold (one at a time, best first) with everything each one lacks. For a machine that was watched
 * while it ran: what holds it back, and what each of its parts allows. That one is updated every second until the
 * screen is closed; any other is a snapshot.
 */
public class MachineReportScreen extends ReportScreen {
    private static final int SLOT = 20;
    private static final int SLOTS_PER_ROW = 4;
    private static final int BUTTON = 20;

    private static final DecimalFormat CHANCE = new DecimalFormat("0.##", DecimalFormatSymbols.getInstance(Locale.ROOT));

    private MachineReport report;
    private int shown;
    /** Where the recipe part starts, below the top of the content. */
    private int recipeY;

    public MachineReportScreen(MachineReportPacket packet) {
        super(packet.report().name(), packet.watch(), packet.seconds(), packet.over());
        this.report = packet.report();
    }

    /** Opens the screen, or updates it. An update for a screen that was just closed is too late. */
    public static void show(MachineReportPacket packet) {
        Minecraft minecraft = Minecraft.getInstance();
        if (packet.watch() == 0 || packet.seconds() == 0 && !packet.over()) {
            minecraft.setScreen(new MachineReportScreen(packet));
        } else if (minecraft.screen instanceof MachineReportScreen screen && screen.shows(packet.watch())) {
            screen.report = packet.report();
            screen.shown = Mth.clamp(screen.shown, 0, Math.max(0, screen.report.recipes().size() - 1));
            screen.update(packet.seconds(), packet.over());
        }
    }

    public MachineReport report() {
        return report;
    }

    @Override
    void drawIcon(GuiGraphics graphics, int x, int y) {
        graphics.renderFakeItem(report.icon(), x, y);
    }

    @Override
    Component name() {
        return report.name();
    }

    @Override
    Component status() {
        return report.status();
    }

    @Override
    Component clockTooltip(boolean live) {
        return Component.translatable(live ? "frequencylens.machine.live" : "frequencylens.machine.live_over");
    }

    /** The recipe being shown, counted from 0. */
    public int shownRecipe() {
        return shown;
    }

    // ---- rendering -------------------------------------------------------------------------------

    @Override
    int content(@Nullable GuiGraphics graphics, int x, int y, int mouseX, int mouseY) {
        int start = y;
        y += 4;
        y = early(graphics, MultiblockInspector.Observation.SETTLED_SECONDS, x, y);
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

    private int limits(GuiGraphics graphics, List<Limit> limits, int x, int y, int mouseX, int mouseY) {
        for (Limit limit : limits) {
            if (graphics != null) {
                int colour = STATE_COLORS[limit.state().ordinal()];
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
            graphics.fill(slotX, slotY, slotX + 18, slotY + 18, STATE_COLORS[slot.state().ordinal()]);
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

    private void centred(GuiGraphics graphics, FormattedCharSequence text, int x, int y, int width, int colour) {
        graphics.drawString(font, text, x + (width - font.width(text)) / 2, y, colour, false);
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
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == InputConstants.KEY_LEFT
                || keyCode == InputConstants.KEY_RIGHT) {
            page(keyCode == InputConstants.KEY_RIGHT ? 1 : -1);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }


}
