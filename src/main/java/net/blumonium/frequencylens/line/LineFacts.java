package net.blumonium.frequencylens.line;

import net.blumonium.frequencylens.line.LineMachine.Lack;
import net.blumonium.frequencylens.line.LineMachine.Times;
import net.blumonium.frequencylens.line.LineNode.Kind;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** What was counted in a line so far, and what follows from that directly. */
final class LineFacts {
    /** A machine that loses less than this share of its time keeps up. */
    static final double NEGLIGIBLE = 0.02;
    /** A storage that will last longer than this isn't worth a warning. */
    static final double SOON_SECONDS = 1800;
    private static final int STUFF_PER_NODE = 4;

    final Line line;
    final double seconds;
    final LineGraph graph;
    private final Map<LineNode, Component> names;

    LineFacts(Line line, int ticks) {
        this.line = line;
        this.seconds = Math.max(1, ticks) / 20.0;
        this.graph = new LineGraph(line);
        this.names = LineNames.of(machines());
    }

    Component name(LineNode node) {
        return names.getOrDefault(node, node.name);
    }

    List<LineNode> machines() {
        return line.nodes.values().stream().filter(node -> node.machine != null && !node.gone).toList();
    }

    /** What {@code amount} since the watch began comes to. */
    Component rate(long amount, boolean fluid) {
        return LineTexts.rate(amount, seconds, fluid);
    }

    /** How long a storage lasts if it goes on like this; 0 when it doesn't drain. */
    double secondsLeft(LineNode node, Stuff stuff) {
        long change = node.buffer.change(stuff::equals);
        return change >= 0 ? 0 : node.buffer.amount(stuff::equals) / (-change / seconds);
    }

    /**
     * What piles up in the storages before a machine, though it could use it. A storage that nothing in the line fills
     * doesn't count: it was simply filled beforehand.
     */
    @Nullable
    Stuff backlog(LineNode machine) {
        Map<Stuff, Long> growth = new HashMap<>();
        for (LineNode storage : graph.neighbours(machine, false, null)) {
            if (storage.kind != Kind.BUFFER || graph.neighbours(storage, false, null).isEmpty()) {
                continue;
            }
            for (Stuff stuff : storage.buffer.kinds()) {
                if (storage.buffer.isStocked(stuff::equals) && machine.machine.couldUse(stuff)) {
                    growth.merge(stuff, storage.buffer.hasRoom(stuff) ? storage.buffer.change(stuff::equals) : Long.MAX_VALUE, Math::max);
                }
            }
        }
        return growth.entrySet().stream().filter(entry -> entry.getValue() > 0).max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey).orElse(null);
    }

    /** The few things there is most of, so a big storage doesn't fill the whole list. */
    List<Stuff> interesting(LineNode node) {
        List<Stuff> kinds = new ArrayList<>();
        for (Tally tally : List.of(node.in, node.out)) {
            mostOf(tally).stream().filter(stuff -> !kinds.contains(stuff)).forEach(kinds::add);
        }
        if (kinds.isEmpty()) {
            node.buffer.kinds().forEach(kinds::add);
            kinds.sort(Comparator.comparingLong((Stuff stuff) -> node.buffer.amount(stuff::equals)).reversed());
        }
        return kinds.stream().limit(STUFF_PER_NODE).toList();
    }

    /** The few things that moved the most. */
    static List<Stuff> mostOf(Tally tally) {
        return tally.amounts().entrySet().stream().sorted(Map.Entry.<Stuff, Long>comparingByValue().reversed())
                .map(Map.Entry::getKey).limit(STUFF_PER_NODE).toList();
    }

    /** The share of the time a machine waits for what it lacks most. When that is all it lacks, it's all of its waiting. */
    static double waiting(LineMachine machine) {
        Times times = machine.times();
        List<Lack> lacks = machine.lacks();
        return times.share(lacks.size() > 1 ? lacks.get(0).ticks() : times.starved());
    }

    /** The ticks lost to what a machine loses the most to. */
    static int most(Times times) {
        return Math.max(Math.max(Math.max(times.starved(), times.blocked()), Math.max(times.powerless(), times.off())),
                Math.max(times.unformed(), times.other()));
    }
}
