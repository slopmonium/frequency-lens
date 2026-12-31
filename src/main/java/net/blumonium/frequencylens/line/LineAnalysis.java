package net.blumonium.frequencylens.line;

import net.blumonium.frequencylens.line.LineNode.Kind;
import net.blumonium.frequencylens.line.LineReport.Finding;
import net.blumonium.frequencylens.multiblock.MachineReport.Icon;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Puts everything that is known about a line by now into a report. */
final class LineAnalysis {
    private LineAnalysis() {
    }

    static LineReport report(Line line, Icon icon, int ticks) {
        LineFacts facts = new LineFacts(line, ticks);
        List<Chain> chains = ticks == 0 ? List.of() : new LineCauses(facts).find();
        Set<LineNode> culprits = chains.isEmpty() ? Set.of() : chains.get(0).culprits;
        List<BlockPos> places = chains.isEmpty() ? List.of() : List.copyOf(chains.get(0).places);
        List<Finding> findings = chains.stream().map(chain -> new Finding(chain.shortened())).toList();
        return new LineReport(icon, size(line), findings, new LineRows(facts).sections(culprits), notes(line), places);
    }

    private static List<Component> notes(Line line) {
        List<Component> notes = new ArrayList<>();
        if (line.isCut()) {
            notes.add(LineTexts.text("note.cut", LineSurvey.MAX_NODES));
        }
        if (count(line, Kind.GAP) > 0) {
            notes.add(LineTexts.text("note.gap"));
        }
        return notes;
    }

    private static Component size(Line line) {
        return LineTexts.text("size", count(line, Kind.MACHINE), count(line, Kind.BUFFER), count(line, Kind.END));
    }

    private static long count(Line line, Kind kind) {
        return line.nodes.values().stream().filter(node -> node.kind == kind).count();
    }
}
