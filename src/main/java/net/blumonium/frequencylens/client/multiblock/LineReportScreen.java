package net.blumonium.frequencylens.client.multiblock;

import net.blumonium.frequencylens.line.LineReport.Row;
import net.blumonium.frequencylens.line.LineReport;
import net.blumonium.frequencylens.line.LineWatcher;
import net.blumonium.frequencylens.multiblock.MachineReport.SlotState;
import net.blumonium.frequencylens.network.LineReportPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** What holds a line back, and everything that belongs to it. Updated every second until it is closed. */
public class LineReportScreen extends ReportScreen {
    private static final int ROW_HEIGHT = 20;
    private static final int TEXT_X = 22;

    private LineReport report;

    private LineReportScreen(LineReportPacket packet) {
        super(Component.translatable("frequencylens.line.title"), packet.watch(), packet.seconds(), packet.over());
        // Only here is it known what language the texts are in.
        this.report = packet.report().tidy();
    }

    /** Opens the screen, or updates it. An update for a screen that was just closed is too late. */
    public static void show(LineReportPacket packet) {
        Minecraft minecraft = Minecraft.getInstance();
        if (packet.seconds() == 0 && !packet.over()) {
            LineState.clear();
            minecraft.setScreen(new LineReportScreen(packet));
        } else if (minecraft.screen instanceof LineReportScreen screen && screen.shows(packet.watch())) {
            screen.report = packet.report().tidy();
            screen.update(packet.seconds(), packet.over());
            LineState.set(minecraft.level.dimension(), screen.report.culprits());
        }
    }

    public LineReport report() {
        return report;
    }

    /** How long the line has been watched. */
    public int seconds() {
        return watchedSeconds();
    }

    @Override
    void drawIcon(GuiGraphics graphics, int x, int y) {
        icon(graphics, report.icon(), x, y);
    }

    @Override
    Component name() {
        return title;
    }

    @Override
    Component status() {
        return report.size();
    }

    @Override
    Component clockTooltip(boolean live) {
        return Component.translatable(live ? "frequencylens.machine.live" : "frequencylens.line.live_over");
    }

    @Override
    int content(@Nullable GuiGraphics graphics, int x, int y, int mouseX, int mouseY) {
        int start = y;
        y = early(graphics, LineWatcher.SETTLED_SECONDS, x, y + 4);
        for (Component note : report.notes()) {
            y = lines(graphics, note, x, y, DIM_COLOR) + 4;
        }
        for (int i = 0; i < report.findings().size(); i++) {
            y = heading(graphics, Component.translatable("frequencylens.line.heading." + (i == 0 ? "limit" : "also")), x, y);
            y = problems(graphics, report.findings().get(i).steps(), x, y, mouseX, mouseY);
        }
        for (LineReport.Section section : report.sections()) {
            y = heading(graphics, section.title(), x, y);
            for (Row row : section.rows()) {
                if (graphics != null) {
                    row(graphics, row, x, y, mouseX, mouseY);
                }
                y += ROW_HEIGHT;
            }
            y += 4;
        }
        return y - start;
    }

    private void row(GuiGraphics graphics, Row row, int x, int y, int mouseX, int mouseY) {
        int colour = STATE_COLORS[row.state().ordinal()];
        if (row.state() == SlotState.MISSING) {
            graphics.fill(x - 2, y - 1, x + CONTENT_WIDTH + 2, y + ROW_HEIGHT - 2, 0x40E05252);
        }
        icon(graphics, row.icon(), x, y);
        boolean detailed = !row.detail().getString().isEmpty();
        int textY = detailed ? y : y + 4;
        int width = CONTENT_WIDTH - TEXT_X;
        int valueWidth = font.width(row.value());
        graphics.drawString(font, clip(row.name(), width - valueWidth - 6), x + TEXT_X, textY, 0xFFFFFF, false);
        graphics.drawString(font, row.value(), x + CONTENT_WIDTH - valueWidth, textY, colour, false);
        if (detailed) {
            graphics.drawString(font, clip(row.detail(), width), x + TEXT_X, y + 9, DIM_COLOR, false);
        }
        if (over(mouseX, mouseY, x, y, CONTENT_WIDTH, ROW_HEIGHT - 2)) {
            tooltip = tooltip(row, detailed);
        }
    }

    private static List<Component> tooltip(Row row, boolean detailed) {
        List<Component> lines = new ArrayList<>();
        lines.add(row.name());
        lines.add(row.value().copy().withStyle(ChatFormatting.GRAY));
        if (detailed) {
            lines.add(row.detail().copy().withStyle(ChatFormatting.GRAY));
        }
        lines.add(Component.translatable("frequencylens.line.at", row.pos().getX(), row.pos().getY(), row.pos().getZ())
                .withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }
}
