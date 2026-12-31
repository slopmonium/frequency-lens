package net.blumonium.frequencylens.line;

import net.blumonium.frequencylens.line.LineMachine.Lack;
import net.blumonium.frequencylens.line.LineMachine.Times;
import net.blumonium.frequencylens.line.LineNode.Kind;
import net.blumonium.frequencylens.line.LineReport.Row;
import net.blumonium.frequencylens.line.LineReport.Section;
import net.blumonium.frequencylens.multiblock.MachineReport.SlotState;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static net.blumonium.frequencylens.line.LineTexts.amount;
import static net.blumonium.frequencylens.line.LineTexts.icon;
import static net.blumonium.frequencylens.line.LineTexts.perSecond;
import static net.blumonium.frequencylens.line.LineTexts.percent;
import static net.blumonium.frequencylens.line.LineTexts.text;
import static net.blumonium.frequencylens.line.LineTexts.time;
import static net.blumonium.frequencylens.line.LineTexts.times;

/** Lists every machine, storage and end of a line. */
final class LineRows {
    private final LineFacts facts;

    LineRows(LineFacts facts) {
        this.facts = facts;
    }

    /** @param culprits what holds the line back, to stand out */
    List<Section> sections(Set<LineNode> culprits) {
        List<Section> sections = new ArrayList<>();
        for (Kind kind : List.of(Kind.MACHINE, Kind.BUFFER, Kind.END, Kind.OTHER)) {
            List<Row> rows = new ArrayList<>();
            switch (kind) {
                case MACHINE -> machines(culprits, rows);
                case BUFFER -> buffers(culprits, rows);
                default -> facts.line.nodes.values().stream().filter(node -> node.kind == kind && !node.junction && !node.gone)
                        .forEach(node -> passage(node, culprits, rows));
            }
            // What holds the line back is on top; the rest stays where it is, so it can be read while it changes.
            rows.sort(Comparator.comparing(row -> row.state() != SlotState.MISSING));
            if (!rows.isEmpty()) {
                sections.add(new Section(text(kind == Kind.MACHINE ? "section.machines" : "section."
                        + kind.name().toLowerCase(Locale.ROOT)), rows));
            }
        }
        return sections;
    }

    /** Machines of a kind that do the same are one row, or a big line would never end. One that does something else stands out. */
    private void machines(Set<LineNode> culprits, List<Row> rows) {
        Map<List<Object>, List<LineNode>> alike = new LinkedHashMap<>();
        for (LineNode node : facts.machines()) {
            Times times = node.machine.times();
            alike.computeIfAbsent(List.of(facts.name(node).getString(), culprits.contains(node), times.lost() < LineFacts.NEGLIGIBLE ? 0 : cause(node)),
                    key -> new ArrayList<>()).add(node);
        }
        alike.values().forEach(nodes -> rows.add(machine(nodes, culprits)));
    }

    /** What it loses the most time to, to tell whether others lose it to the same. */
    private static String cause(LineNode node) {
        Times times = node.machine.times();
        int most = LineFacts.most(times);
        List<Lack> lacks = node.machine.lacks();
        return most == times.starved() ? "starved " + (lacks.isEmpty() ? "" : lacks.get(0).want().name().getString())
                : most == times.blocked() ? "blocked" : most == times.powerless() ? "powerless" : most == times.off() ? "off"
                : most == times.unformed() ? "unformed" : "other";
    }

    private Row machine(List<LineNode> nodes, Set<LineNode> culprits) {
        LineNode node = nodes.get(0);
        Times times = nodes.stream().map(other -> other.machine.times()).reduce(Times::plus).orElseThrow();
        double lost = times.lost();
        Component detail = Component.empty();
        if (lost >= LineFacts.NEGLIGIBLE) {
            int most = LineFacts.most(node.machine.times());
            Times its = node.machine.times();
            List<Lack> lacks = node.machine.lacks();
            Stuff stuck = node.machine.stuck();
            Component reason = node.machine.otherReason();
            detail = most == its.starved() && !lacks.isEmpty() ? text("row.waits", lacks.get(0).want().name(),
                            percent(nodes.stream().mapToDouble(other -> LineFacts.waiting(other.machine)).average().orElse(0)))
                    : most == its.starved() ? text("row.nothing") : most == its.blocked()
                    ? stuck == null ? text("row.stands") : text("row.stuck", stuck.name(), percent(times.share(times.blocked())))
                    : most == its.powerless() ? text("row.powerless", percent(times.share(times.powerless())))
                    : most == its.off() ? text("row.off")
                    : most == its.unformed() ? text("row.unformed")
                    : reason == null ? text("row.stands") : reason;
        }
        SlotState state = culprits.contains(node) ? SlotState.MISSING : lost >= LineFacts.NEGLIGIBLE ? SlotState.SHORT : SlotState.OK;
        return new Row(icon(node), times(nodes.size(), facts.name(node)),
                text(nodes.size() == 1 ? "row.runs" : "row.run", percent(1 - lost)), detail, state, node.pos());
    }

    /** One kind of thing in a storage, or nothing in it. */
    private record Held(LineNode node, @Nullable Stuff stuff, Component amount, Component trend, SlotState state) {
        /** What has to be the same for two of them to share a row. */
        List<Object> looks() {
            return List.of(node.name.getString(), stuff == null ? "" : stuff, amount.getString(), trend.getString(), state);
        }
    }

    /** Storages that hold the same and do the same are one row, as with the machines. */
    private void buffers(Set<LineNode> culprits, List<Row> rows) {
        Map<List<Object>, List<Held>> alike = new LinkedHashMap<>();
        for (LineNode node : facts.line.nodes.values()) {
            if (node.kind == Kind.BUFFER && !node.gone) {
                held(node, culprits).forEach(held -> alike.computeIfAbsent(held.looks(), key -> new ArrayList<>()).add(held));
            }
        }
        for (List<Held> same : alike.values()) {
            Held held = same.get(0);
            LineNode node = held.node;
            Component name = times(same.size(), node.name);
            rows.add(held.stuff == null ? new Row(icon(node), name, held.trend, Component.empty(), held.state, node.pos())
                    : new Row(held.stuff.icon(), held.stuff.name(), held.amount, text("row.in", name, held.trend), held.state, node.pos()));
        }
    }

    private List<Held> held(LineNode node, Set<LineNode> culprits) {
        List<Held> all = new ArrayList<>();
        List<Stuff> kinds = facts.interesting(node);
        if (kinds.isEmpty()) {
            all.add(new Held(node, null, Component.empty(), text(node.buffer.isEmpty() ? "row.empty" : "row.unused"), SlotState.OK));
        }
        boolean fed = !facts.graph.neighbours(node, false, null).isEmpty();
        for (Stuff stuff : kinds) {
            long amount = node.buffer.amount(stuff::equals);
            long change = node.buffer.change(stuff::equals);
            boolean room = node.buffer.hasRoom(stuff);
            double left = facts.secondsLeft(node, stuff);
            Component trend = amount == 0 ? text("row.empty") : !room ? text("row.full")
                    : left > 0 ? text("row.drains", perSecond(-change / facts.seconds, stuff.isFluid()), time(left))
                    : change > 0 ? text("row.fills", perSecond(change / facts.seconds, stuff.isFluid())) : text("row.steady");
            SlotState state = culprits.contains(node) ? SlotState.MISSING
                    // Full is only bad for something that wants to put more in, and empty when it isn't meant to pass everything on.
                    : !room && fed || left > 0 && left < LineFacts.SOON_SECONDS ? SlotState.SHORT : SlotState.OK;
            all.add(new Held(node, stuff, Component.literal(amount(amount, stuff.isFluid())), trend, state));
        }
        return all;
    }

    /** An end or an unknown block: what comes out of it, and what goes in. */
    private void passage(LineNode node, Set<LineNode> culprits, List<Row> rows) {
        SlotState state = culprits.contains(node) ? SlotState.MISSING : SlotState.OK;
        if (!node.measured) {
            rows.add(new Row(icon(node), node.name, text("row.unmeasured"), Component.empty(), state, node.pos()));
            return;
        }
        boolean end = node.kind == Kind.END;
        int before = rows.size();
        passage(node, node.out, end ? "row.comes_from" : "row.out_of", state, rows);
        passage(node, node.in, end ? "row.goes_to" : "row.into", state, rows);
        if (rows.size() == before) {
            rows.add(new Row(icon(node), node.name, text("row.unused"), Component.empty(), state, node.pos()));
        }
    }

    private void passage(LineNode node, Tally tally, String way, SlotState state, List<Row> rows) {
        LineFacts.mostOf(tally).forEach(stuff -> rows.add(new Row(stuff.icon(), stuff.name(),
                facts.rate(tally.of(stuff::equals), stuff.isFluid()), text(way, node.name), state, node.pos())));
    }
}
