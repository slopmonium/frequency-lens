package net.blumonium.frequencylens.client.multiblock;

import net.blumonium.frequencylens.FrequencyLens;
import net.blumonium.frequencylens.item.LensData;
import net.blumonium.frequencylens.multiblock.StructureReport;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Words to go with the highlighted blocks of an incomplete multiblock: a list of what is needed in the
 * corner, and what belongs in the highlighted block being looked at.
 */
@Mod.EventBusSubscriber(modid = FrequencyLens.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class StructureHud {
    private static final int MARGIN = 6;
    private static final int PADDING = 6;
    private static final int TEXT_WIDTH = 180;
    private static final int ROW_HEIGHT = 18;
    private static final int LINE_HEIGHT = 10;
    private static final int MAX_ROWS = 8;
    private static final double LOOK_DISTANCE = 64;

    private static final int BACKGROUND = 0xD0180C26;
    private static final int BORDER = 0xFF9E6818;
    private static final int TITLE = 0xEAD9FF;
    private static final int COUNT = 0xFFD45A;
    private static final int NOTE = 0xB49AD6;

    private StructureHud() {
    }

    /** A row of the list: blocks that need the same fix. */
    private record Row(ItemStack icon, int colour, Component text, int count) {
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        StructureReport report = StructureState.visible();
        if (report == null || minecraft.options.hideGui || minecraft.options.renderDebug || minecraft.screen != null) {
            return;
        }
        renderList(event.getGuiGraphics(), minecraft.font, report);
        renderLookedAt(event.getGuiGraphics(), minecraft, report, event.getPartialTick());
    }

    // ---- the list --------------------------------------------------------------------------------

    private static void renderList(GuiGraphics graphics, Font font, StructureReport report) {
        List<Row> rows = rows(report);
        int hidden = rows.size() > MAX_ROWS ? rows.size() - (MAX_ROWS - 1) : 0;
        if (hidden > 0) {
            rows = rows.subList(0, MAX_ROWS - 1);
        }
        List<FormattedCharSequence> notes = new ArrayList<>();
        for (Component note : report.notes()) {
            notes.addAll(font.split(note, TEXT_WIDTH));
        }

        Component summary = summary(report);
        int width = Math.max(font.width(report.name()), summary == null ? 0 : font.width(summary));
        for (Row row : rows) {
            for (FormattedCharSequence line : rowLines(font, row)) {
                width = Math.max(width, 20 + font.width(line));
            }
        }
        for (FormattedCharSequence line : notes) {
            width = Math.max(width, font.width(line));
        }
        int height = LINE_HEIGHT + (summary == null ? 0 : LINE_HEIGHT) + (rows.isEmpty() ? 0 : 4 + rows.size() * ROW_HEIGHT)
                + (hidden > 0 ? LINE_HEIGHT : 0) + (notes.isEmpty() ? 0 : 4 + notes.size() * LINE_HEIGHT);
        int x = MARGIN + PADDING;
        int y = MARGIN + PADDING;
        graphics.fill(MARGIN, MARGIN, MARGIN + width + 2 * PADDING, MARGIN + height + 2 * PADDING - 2, BACKGROUND);
        graphics.renderOutline(MARGIN, MARGIN, width + 2 * PADDING, height + 2 * PADDING - 2, BORDER);

        graphics.drawString(font, report.name(), x, y, TITLE, false);
        y += LINE_HEIGHT;
        if (summary != null) {
            graphics.drawString(font, summary, x, y, COUNT, false);
            y += LINE_HEIGHT;
        }
        if (!rows.isEmpty()) {
            y += 4;
            for (Row row : rows) {
                graphics.renderOutline(x - 1, y - 1, 18, 18, 0xFF000000 | row.colour);
                if (!row.icon.isEmpty()) {
                    graphics.renderFakeItem(row.icon, x, y);
                }
                List<FormattedCharSequence> lines = rowLines(font, row);
                int lineY = y + 8 - lines.size() * 9 / 2;
                for (FormattedCharSequence line : lines) {
                    graphics.drawString(font, line, x + 20, lineY, 0xFFFFFF, false);
                    lineY += 9;
                }
                y += ROW_HEIGHT;
            }
        }
        if (hidden > 0) {
            graphics.drawString(font, Component.translatable("frequencylens.multiblock.more", hidden), x, y, NOTE, false);
            y += LINE_HEIGHT;
        }
        if (!notes.isEmpty()) {
            y += 4;
            for (FormattedCharSequence line : notes) {
                graphics.drawString(font, line, x, y, NOTE, false);
                y += LINE_HEIGHT;
            }
        }
    }

    @Nullable
    private static Component summary(StructureReport report) {
        if (report.total() > 0) {
            return LensData.count("blocks", report.total());
        }
        return report.optionLabel() == null ? null
                : Component.translatable("frequencylens.multiblock.options", report.optionLabel());
    }

    /** At most two lines, which is what fits next to an icon. */
    private static List<FormattedCharSequence> rowLines(Font font, Row row) {
        List<FormattedCharSequence> lines = font.split(row.text, TEXT_WIDTH - 20);
        return lines.size() > 2 ? lines.subList(0, 2) : lines;
    }

    private static List<Row> rows(StructureReport report) {
        // Missing and wrong blocks of one kind are counted together: that is how many to go and get.
        // Places with different rules can want the same block, so go by its name.
        record Key(String expected, int reason) {
        }
        Map<Key, List<StructureReport.Fix>> groups = new LinkedHashMap<>();
        for (StructureReport.Fix fix : report.fixes()) {
            StructureReport.Expected expected = report.expected(fix);
            groups.computeIfAbsent(new Key(expected == null ? "" : expected.label().getString(), fix.reason()),
                    key -> new ArrayList<>()).add(fix);
        }
        List<Row> rows = new ArrayList<>();
        for (List<StructureReport.Fix> fixes : groups.values()) {
            StructureReport.Fix first = fixes.get(0);
            StructureReport.Expected expected = report.expected(first);
            boolean missing = fixes.stream().anyMatch(fix -> fix.kind() == StructureReport.Kind.MISSING);
            int colour = StructureState.COLOURS[missing ? StructureState.MISSING : StructureState.WRONG];
            int count = fixes.size();
            if (expected != null) {
                rows.add(new Row(expected.icon(), colour,
                        Component.translatable("frequencylens.multiblock.row", count, expected.label()), count));
                continue;
            }
            Component reason = report.reason(first) != null ? report.reason(first)
                    : Component.translatable("frequencylens.multiblock.should_be_empty");
            ItemStack now = new ItemStack(Minecraft.getInstance().level.getBlockState(first.pos()).getBlock());
            rows.add(new Row(now, colour, count == 1 ? reason
                    : Component.translatable("frequencylens.multiblock.row", count, reason), count));
        }
        rows.sort((a, b) -> Integer.compare(b.count, a.count));
        return rows;
    }

    // ---- the highlighted block under the crosshair -------------------------------------------------

    private static void renderLookedAt(GuiGraphics graphics, Minecraft minecraft, StructureReport report, float partialTick) {
        List<Component> lines = describeLookedAt(minecraft, report, partialTick);
        if (lines.isEmpty()) {
            return;
        }
        int width = 0;
        for (Component line : lines) {
            width = Math.max(width, minecraft.font.width(line));
        }
        int centre = graphics.guiWidth() / 2;
        int y = graphics.guiHeight() / 2 + 14;
        graphics.fill(centre - width / 2 - 4, y - 3, centre + (width + 1) / 2 + 4, y + lines.size() * LINE_HEIGHT + 1,
                BACKGROUND);
        for (Component line : lines) {
            graphics.drawString(minecraft.font, line, centre - minecraft.font.width(line) / 2, y, 0xFFFFFF, false);
            y += LINE_HEIGHT;
        }
    }

    /** What belongs in the nearest highlighted block along the player's view; empty when there is none. */
    public static List<Component> describeLookedAt(Minecraft minecraft, StructureReport report, float partialTick) {
        Vec3 eye = minecraft.player.getEyePosition(partialTick);
        Vec3 end = eye.add(minecraft.player.getViewVector(partialTick).scale(LOOK_DISTANCE));
        double nearest = Double.MAX_VALUE;
        StructureReport.Fix found = null;
        for (StructureReport.Fix fix : report.fixes()) {
            double distance = distance(eye, end, fix.pos());
            if (distance < nearest) {
                nearest = distance;
                found = fix;
            }
        }
        if (found == null) {
            for (BlockPos pos : report.options()) {
                if (distance(eye, end, pos) < Double.MAX_VALUE) {
                    return List.of(Component.translatable("frequencylens.multiblock.option_here", report.optionLabel()));
                }
            }
            return List.of();
        }
        List<Component> lines = new ArrayList<>();
        StructureReport.Expected expected = report.expected(found);
        Component reason = report.reason(found);
        if (found.kind() == StructureReport.Kind.NOT_EMPTY) {
            lines.add(Component.translatable("frequencylens.multiblock.should_be_empty"));
        } else if (reason != null) {
            lines.add(reason);
        } else if (expected != null) {
            lines.add(Component.translatable("frequencylens.multiblock.should_be", expected.label()));
            if (expected.part()) {
                lines.add(Component.translatable("frequencylens.multiblock.or_part").withStyle(ChatFormatting.GRAY));
            }
        }
        if (found.kind() == StructureReport.Kind.WRONG || found.kind() == StructureReport.Kind.NOT_EMPTY) {
            lines.add(Component.translatable("frequencylens.multiblock.is_now",
                    minecraft.level.getBlockState(found.pos()).getBlock().getName()).withStyle(ChatFormatting.GRAY));
        }
        return lines;
    }

    private static double distance(Vec3 eye, Vec3 end, BlockPos pos) {
        AABB box = new AABB(pos);
        return box.contains(eye) ? Double.MAX_VALUE
                : box.clip(eye, end).map(eye::distanceToSqr).orElse(Double.MAX_VALUE);
    }
}
