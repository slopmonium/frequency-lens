package net.blumonium.frequencylens.line;

import net.blumonium.frequencylens.multiblock.MachineReport.Icon;
import net.blumonium.frequencylens.multiblock.MachineReport.Problem;
import net.blumonium.frequencylens.multiblock.MachineReport.SlotState;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * What is known about a line.
 *
 * @param icon     the block that was clicked
 * @param size     one line on how much belongs to it
 * @param findings what holds it back, worst first
 * @param sections every machine, storage and end
 * @param notes    what isn't watched
 * @param culprits the blocks the first finding ends at
 */
public record LineReport(Icon icon, Component size, List<Finding> findings, List<Section> sections, List<Component> notes,
                         List<BlockPos> culprits) {

    /** The way from a machine that loses time to the reason for it. */
    public record Finding(List<Problem> steps) {
    }

    public record Section(Component title, List<Row> rows) {
    }

    /**
     * @param value  shown at the right
     * @param detail the rest, on a line of its own; may be empty
     * @param state  MISSING for what holds the line back, SHORT for what may be next
     */
    public record Row(Icon icon, Component name, Component value, Component detail, SlotState state, BlockPos pos) {
        void write(FriendlyByteBuf buf) {
            icon.write(buf);
            buf.writeComponent(name);
            buf.writeComponent(value);
            buf.writeComponent(detail);
            buf.writeEnum(state);
            buf.writeBlockPos(pos);
        }

        static Row read(FriendlyByteBuf buf) {
            return new Row(Icon.read(buf), buf.readComponent(), buf.readComponent(), buf.readComponent(),
                    buf.readEnum(SlotState.class), buf.readBlockPos());
        }
    }

    /** GregTech's names have formatting and spaces at the end, which get in the way in the middle of a sentence. */
    public LineReport tidy() {
        return new LineReport(icon, tidy(size), findings.stream().map(finding -> new Finding(finding.steps.stream()
                .map(step -> new Problem(step.icon(), tidy(step.text()))).toList())).toList(),
                sections.stream().map(section -> new Section(section.title, section.rows.stream().map(row -> new Row(row.icon,
                        tidy(row.name), tidy(row.value), tidy(row.detail), row.state, row.pos)).toList())).toList(),
                notes.stream().map(LineReport::tidy).toList(), culprits);
    }

    private static Component tidy(Component text) {
        return Component.literal(ChatFormatting.stripFormatting(text.getString()).replaceAll(" +([:,.] | |$)", "$1"));
    }

    public void write(FriendlyByteBuf buf) {
        icon.write(buf);
        buf.writeComponent(size);
        buf.writeCollection(findings, (b, finding) -> b.writeCollection(finding.steps, (c, step) -> step.write(c)));
        buf.writeCollection(sections, (b, section) -> {
            b.writeComponent(section.title);
            b.writeCollection(section.rows, (c, row) -> row.write(c));
        });
        buf.writeCollection(notes, FriendlyByteBuf::writeComponent);
        buf.writeCollection(culprits, FriendlyByteBuf::writeBlockPos);
    }

    public static LineReport read(FriendlyByteBuf buf) {
        return new LineReport(Icon.read(buf), buf.readComponent(),
                buf.readList(b -> new Finding(b.readList(Problem::read))),
                buf.readList(b -> new Section(b.readComponent(), b.readList(Row::read))),
                buf.readList(FriendlyByteBuf::readComponent), buf.readList(FriendlyByteBuf::readBlockPos));
    }
}
