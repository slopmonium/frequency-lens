package net.blumonium.frequencylens.line;

import com.google.common.collect.Iterables;
import net.blumonium.frequencylens.line.LineLink.Ending;
import net.blumonium.frequencylens.line.LineMachine.Lack;
import net.blumonium.frequencylens.line.LineMachine.Times;
import net.blumonium.frequencylens.line.LineNode.Kind;
import net.blumonium.frequencylens.line.LineReport.Finding;
import net.blumonium.frequencylens.line.LineReport.Row;
import net.blumonium.frequencylens.line.LineReport.Section;
import net.blumonium.frequencylens.multiblock.MachineReport.Icon;
import net.blumonium.frequencylens.multiblock.MachineReport.Problem;
import net.blumonium.frequencylens.multiblock.MachineReport.SlotState;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Works out what holds a line back from everything counted so far.
 *
 * <p>Only the machines at the end of the line decide how much comes out of it; one further up that waits now and then
 * may simply be faster than it has to be. So this starts at the end. A machine there that waits for an ingredient
 * leads back to where that comes from, and so on, until something doesn't wait for anything else: that is the cause.
 * One that has no room for its products leads the other way, to whatever should take them.
 */
final class LineAnalysis {
    /** A machine that loses less than this share of its time keeps up. */
    private static final double NEGLIGIBLE = 0.02;
    /** A pipe that moves this share of the most it can is full. */
    private static final double FULL = 0.9;
    private static final int MAX_FINDINGS = 3;
    private static final int MAX_STEPS = 10;
    private static final int FIRST_STEPS = 3;
    private static final int STUFF_PER_NODE = 4;
    /** A storage that will last longer than this isn't worth a warning. */
    private static final double SOON_SECONDS = 1800;

    private final Line line;
    private final double seconds;
    private final LineGraph graph;
    private final Map<LineNode, Component> names;

    private LineAnalysis(Line line, int ticks) {
        this.line = line;
        this.seconds = Math.max(1, ticks) / 20.0;
        this.graph = new LineGraph(line);
        this.names = LineNames.of(machines());
    }

    private Component name(LineNode node) {
        return names.getOrDefault(node, node.name);
    }

    static LineReport report(Line line, Icon icon, int ticks) {
        return new LineAnalysis(line, ticks).report(icon, ticks);
    }

    private List<LineNode> machines() {
        return line.nodes.values().stream().filter(node -> node.machine != null && !node.gone).toList();
    }

    private LineReport report(Icon icon, int ticks) {
        List<Chain> chains = ticks == 0 ? List.of() : chains();
        List<Component> notes = new ArrayList<>();
        if (line.isCut()) {
            notes.add(text("note.cut", LineSurvey.MAX_NODES));
        }
        long gaps = line.nodes.values().stream().filter(node -> node.kind == Kind.GAP).count();
        if (gaps > 0) {
            notes.add(text("note.gap"));
        }
        Set<LineNode> culprits = new HashSet<>();
        List<BlockPos> places = new ArrayList<>();
        if (!chains.isEmpty()) {
            culprits.addAll(chains.get(0).culprits);
            places.addAll(chains.get(0).places);
        }
        List<Finding> findings = chains.stream().map(chain -> new Finding(chain.shortened())).toList();
        return new LineReport(icon, size(), findings, sections(culprits), notes, places);
    }

    private Component size() {
        long machines = line.nodes.values().stream().filter(node -> node.kind == Kind.MACHINE).count();
        long buffers = line.nodes.values().stream().filter(node -> node.kind == Kind.BUFFER).count();
        long ends = line.nodes.values().stream().filter(node -> node.kind == Kind.END).count();
        return text("size", machines, buffers, ends);
    }

    // ---- finding the cause -----------------------------------------------------------------------

    /** The way from a machine that loses time to the reason for it. */
    private static final class Chain {
        final List<Problem> steps = new ArrayList<>();
        final Set<LineNode> culprits = new LinkedHashSet<>();
        final List<BlockPos> places = new ArrayList<>();
        /** Storages without room that it came past. */
        final List<LineNode> full = new ArrayList<>();

        void step(Icon icon, Component text) {
            steps.add(new Problem(icon, text));
        }

        /** Where it starts and where it ends matter most, so a long one loses its middle. */
        List<Problem> shortened() {
            int left = steps.size() - MAX_STEPS + 1;
            if (left <= 1) {
                return List.copyOf(steps);
            }
            List<Problem> shown = new ArrayList<>(steps.subList(0, FIRST_STEPS));
            shown.add(new Problem(Icon.NONE, text("steps_left_out", left)));
            shown.addAll(steps.subList(FIRST_STEPS + left, steps.size()));
            return shown;
        }

        void blame(LineNode node) {
            if (culprits.add(node) && node.kind != Kind.GAP) {
                places.add(node.pos());
            }
        }
    }

    private List<Chain> chains() {
        List<LineNode> last = new ArrayList<>(last());
        last.sort(Comparator.comparingDouble((LineNode node) -> node.machine.times().lost()).reversed());
        List<Chain> chains = new ArrayList<>();
        List<LineNode> busy = new ArrayList<>();
        for (LineNode node : last) {
            if (node.machine.times().lost() < NEGLIGIBLE) {
                busy.add(node);
                continue;
            }
            Chain chain = new Chain();
            boolean alone = last.stream().noneMatch(other -> other != node && name(other).getString().equals(name(node).getString()));
            explain(node, chain, new HashSet<>(), alone ? Lead.FIRST : Lead.ONE);
            // Machines side by side often share a cause; it is told once.
            if (chains.size() < MAX_FINDINGS && chains.stream().noneMatch(other -> other.culprits.equals(chain.culprits))) {
                chains.add(chain);
            }
        }
        if (chains.isEmpty() && !busy.isEmpty()) {
            Chain chain = new Chain();
            LineNode first = busy.get(0);
            chain.step(icon(first), text("busy", count(busy.stream().filter(node -> sameKind(node, first)).toList())));
            busy.stream().filter(node -> sameKind(node, first)).forEach(chain::blame);
            advice(first, chain);
            chains.add(chain);
        }
        if (!chains.isEmpty()) {
            shortages(chains.get(0));
        }
        return chains;
    }

    /**
     * The machines that make something no other machine of the line uses. By-products don't count: what a line makes on
     * the side may go back to its start, or be of no use. In a loop there are none, so it's all of them.
     */
    private Collection<LineNode> last() {
        List<LineNode> machines = machines();
        List<LineNode> last = machines.stream().filter(node -> {
            Set<LineNode> next = graph.nextMachines(node);
            return node.machine.mainProducts().isEmpty() ? next.isEmpty()
                    : node.machine.mainProducts().stream().anyMatch(product -> next.stream().noneMatch(other ->
                    other.machine.needs().stream().anyMatch(want -> want.accepts(product))));
        }).toList();
        return last.isEmpty() ? machines : last;
    }

    /** How a machine came up, which begins the sentence about it. */
    private enum Lead {
        FIRST, ONE, MAKER, USER, BEFORE;

        Component say(Component machine, Component what) {
            return text("step", text("step." + name().toLowerCase(Locale.ROOT), machine), what);
        }
    }

    /** Says why a machine loses time, and goes on to where that comes from. */
    private void explain(LineNode node, Chain chain, Set<LineNode> seen, Lead lead) {
        LineMachine machine = node.machine;
        Times times = machine.times();
        if (!seen.add(node)) {
            loop(node, chain, seen);
            return;
        }
        int most = most(times);
        List<Lack> lacks = machine.lacks();
        if (times.starved() == most && lacks.isEmpty()) {
            // It has been empty all along, so there is no telling what it is for.
            chain.step(icon(node), lead.say(name(node), text("empty")));
            upstream(node, null, chain, seen);
        } else if (times.starved() == most) {
            Lack lack = lacks.get(0);
            chain.step(lack.want().icon(), lead.say(name(node), text("waits", lack.want().name(), percent(times.share(lack.ticks())))));
            upstream(node, lack.want(), chain, seen);
        } else if (times.blocked() == most && machine.stuck() != null) {
            Stuff stuck = machine.stuck();
            chain.step(stuck.icon(), lead.say(name(node), text("stuck", stuck.name(), percent(times.share(times.blocked())))));
            downstream(node, stuck, chain, seen);
        } else {
            chain.blame(node);
            Component reason = machine.otherReason();
            chain.step(icon(node), lead.say(name(node), times.powerless() == most ? text("powerless", percent(times.share(times.powerless())))
                    : times.off() == most ? text("off")
                    : times.unformed() == most ? text("unformed")
                    : reason == null ? text("stands", percent(times.lost()))
                    : text("stands_for", percent(times.lost()), reason)));
        }
    }

    /** It came back to where it has been. */
    private void loop(LineNode node, Chain chain, Set<LineNode> seen) {
        if (chain.full.isEmpty()) {
            chain.step(icon(node), text("loop", name(node)));
            seen.stream().filter(other -> other.kind == Kind.MACHINE).forEach(chain::blame);
            return;
        }
        // What can't be put away stops the very machines that would use it up. Only making room gets it going again.
        LineNode full = chain.full.get(chain.full.size() - 1);
        chain.step(icon(full), text("loop_full", name(node), full.name));
        chain.blame(full);
    }

    // ---- towards where an ingredient comes from

    /** @param want null for anything at all */
    private boolean supplies(LineNode node, @Nullable Want want) {
        Predicate<Stuff> fits = fits(want);
        return switch (node.kind) {
            case MACHINE -> want == null || node.machine.products().stream().anyMatch(fits);
            case BUFFER -> want == null || node.buffer.hasHeld(want) || node.in.of(fits) > 0 || node.out.of(fits) > 0
                    || graph.neighbours(node, false, want.fluid()).stream().anyMatch(other -> other.kind == Kind.MACHINE
                    && other.machine.products().stream().anyMatch(fits));
            case END, OTHER -> node.out.of(fits) > 0;
            case GAP -> false;
        };
    }

    private static Predicate<Stuff> fits(@Nullable Want want) {
        return want == null ? stuff -> true : want::accepts;
    }

    private void upstream(LineNode node, @Nullable Want want, Chain chain, Set<LineNode> seen) {
        Predicate<Stuff> fits = fits(want);
        Set<LineNode> all = graph.neighbours(node, false, want == null ? null : want.fluid());
        List<LineNode> known = all.stream().filter(other -> supplies(other, want)).toList();
        if (known.isEmpty()) {
            unknownSource(node, all, want, chain, seen);
            return;
        }
        LineNode stocked = known.stream().filter(other -> other.buffer != null ? other.buffer.isStocked(fits)
                : want != null && other.machine != null && other.machine.backsUp(want)).findFirst().orElse(null);
        if (stocked != null) {
            slowLink(stocked, node, want, node.in, chain);
            return;
        }
        List<LineNode> makers = known.stream().filter(other -> other.kind == Kind.MACHINE).toList();
        if (!makers.isEmpty()) {
            LineNode worst = makers.stream().max(Comparator.comparingDouble(maker -> maker.machine.times().lost())).get();
            if (worst.machine.times().lost() >= NEGLIGIBLE) {
                if (makers.size() > 1) {
                    chain.step(icon(worst), text("makers", count(makers)));
                }
                explain(worst, chain, seen, makers.size() > 1 ? Lead.ONE : want == null ? Lead.BEFORE : Lead.MAKER);
            } else {
                chain.step(icon(worst), text(makers.size() == 1 ? "maker_busy" : "makers_busy", count(makers)));
                makers.forEach(chain::blame);
                advice(worst, chain);
            }
            return;
        }
        // Between storages and seams, most of it comes from whichever gave the most.
        LineNode main = known.stream().max(Comparator.comparingInt((LineNode other) -> other.kind == Kind.BUFFER ? 1 : 0)
                .thenComparingLong(other -> other.out.of(fits))).get();
        if (main.kind == Kind.BUFFER) {
            throughBuffer(main, want, chain, seen);
            return;
        }
        chain.step(icon(main), text(main.kind == Kind.END ? "source_end" : "source_other", main.name,
                rate(main.out.of(fits), want != null && want.fluid())));
        chain.blame(main);
    }

    /** It runs dry, so on to what fills it. */
    private void throughBuffer(LineNode buffer, @Nullable Want want, Chain chain, Set<LineNode> seen) {
        if (!seen.add(buffer)) {
            chain.step(icon(buffer), text("loop", buffer.name));
            chain.blame(buffer);
        } else if (want != null && buffer.buffer.isShared(want)) {
            chain.step(icon(buffer), text("source_shared", buffer.name, rate(buffer.out.of(fits(want)), want.fluid())));
            chain.blame(buffer);
        } else if (graph.neighbours(buffer, false, want == null ? null : want.fluid()).stream().anyMatch(other -> supplies(other, want))) {
            // Things just pass through it.
            upstream(buffer, want, chain, seen);
        } else {
            boolean had = want == null ? !Iterables.isEmpty(buffer.buffer.kinds()) : buffer.buffer.hasHeld(want);
            chain.step(icon(buffer), text(had ? "source_empty" : "source_none_in", buffer.name));
            if (graph.neighbours(buffer, false, want == null ? null : want.fluid()).isEmpty()) {
                chain.step(want == null ? Icon.NONE : want.icon(), text("source_refill"));
                chain.blame(buffer);
            } else {
                upstream(buffer, want, chain, seen);
            }
        }
    }

    /** Nothing that leads here is known to have any, so say what it could be. */
    private void unknownSource(LineNode node, Set<LineNode> all, @Nullable Want want, Chain chain, Set<LineNode> seen) {
        LineNode gap = all.stream().filter(other -> other.kind == Kind.GAP).findFirst().orElse(null);
        LineNode network = all.stream().filter(other -> !other.measured).findFirst().orElse(null);
        // Most likely one that has run out altogether.
        LineNode buffer = all.stream().filter(other -> other.kind == Kind.BUFFER && other.buffer.isEmpty()).findFirst().orElse(null);
        LineNode idle = all.stream().filter(other -> other.kind == Kind.MACHINE && other.machine.products().isEmpty())
                .findFirst().orElse(null);
        List<LineNode> ends = all.stream().filter(other -> other.kind == Kind.END || other.kind == Kind.OTHER).toList();
        if (network != null) {
            chain.step(icon(network), text("source_network", network.name));
            chain.blame(network);
        } else if (idle != null) {
            explain(idle, chain, seen, Lead.BEFORE);
        } else if (buffer != null) {
            throughBuffer(buffer, want, chain, seen);
        } else if (gap != null) {
            chain.step(Icon.NONE, text("source_gap"));
            chain.blame(gap);
        } else if (ends.size() == 1) {
            chain.step(icon(ends.get(0)), text("source_none_from", ends.get(0).name));
            chain.blame(ends.get(0));
        } else {
            chain.step(want == null ? Icon.NONE : want.icon(), text("source_none", name(node)));
            chain.blame(node);
        }
    }

    /** @param counted what of it moved, counted at the machine this is about: others may use the same storage */
    private void slowLink(LineNode from, LineNode to, @Nullable Want want, Tally counted, Chain chain) {
        boolean fluid = want == null ? from.buffer != null && !from.buffer.isStocked(stuff -> !stuff.isFluid()) : want.fluid();
        long moved = counted.of(fits(want));
        for (LineLink link : graph.links(from)) {
            if (!graph.meets(link, from, true, fluid) || !graph.meets(link, to, false, fluid)) {
                continue;
            }
            double limit = 0;
            for (Ending ending : link.endings) {
                if (ending.node() == from && ending.source() && ending.fluid() == fluid) {
                    limit += ending.limit();
                    chain.places.add(ending.at());
                }
            }
            chain.step(icon(from), plenty(from, link.piped ? link.name : text("connection"), moved, fluid));
            // The pipe may be busy with other things as well.
            double all = from.out.of(stuff -> stuff.isFluid() == fluid) / seconds;
            chain.step(Icon.of(link.icon), moved == 0 ? text("moves_none", name(to))
                    : limit > 0 && all >= limit * FULL ? text("moves_full", perSecond(limit, fluid)) : text("moves_slow"));
            return;
        }
        // Through more than one kind of pipe.
        chain.step(icon(from), plenty(from, text("connection"), moved, fluid));
        chain.step(Icon.NONE, moved == 0 ? text("moves_none", name(to)) : text("moves_slow"));
        chain.blame(from);
    }

    private Component plenty(LineNode from, Component link, long moved, boolean fluid) {
        return moved == 0 ? text("plenty_none", name(from), link) : text("plenty", name(from), link, rate(moved, fluid));
    }

    // ---- towards what should use a product

    private void downstream(LineNode node, Stuff product, Chain chain, Set<LineNode> seen) {
        Want want = Want.of(product);
        List<LineNode> takers = graph.neighbours(node, true, product.isFluid()).stream().filter(other -> other.kind != Kind.MACHINE
                || other.machine.needs().stream().anyMatch(need -> need.accepts(product))).toList();
        if (takers.isEmpty()) {
            chain.step(icon(node), text("no_taker", name(node)));
            chain.blame(node);
            return;
        }
        // The same pipes may lead to storages for something else, so prefer one that is known to be for this.
        LineNode buffer = takers.stream().filter(other -> other.kind == Kind.BUFFER).max(Comparator.comparingInt((LineNode other) ->
                other.buffer.hasHeld(want) ? 2 : other.buffer.hasRoom(product) ? 1 : 0)).orElse(null);
        if (buffer != null) {
            if (buffer.buffer.hasRoom(product)) {
                slowLink(node, buffer, want, node.out, chain);
            } else if (!seen.add(buffer)) {
                loop(buffer, chain, seen);
            } else {
                chain.full.add(buffer);
                chain.step(icon(buffer), text("buffer_full", buffer.name));
                if (graph.neighbours(buffer, true, product.isFluid()).isEmpty()) {
                    chain.step(product.icon(), text("buffer_unused"));
                    chain.blame(buffer);
                } else {
                    downstream(buffer, product, chain, seen);
                }
            }
            return;
        }
        List<LineNode> users = takers.stream().filter(other -> other.kind == Kind.MACHINE).toList();
        if (!users.isEmpty()) {
            LineNode worst = users.stream().max(Comparator.comparingDouble(user -> user.machine.times().lost())).get();
            if (worst.machine.times().lost() >= NEGLIGIBLE) {
                if (users.size() > 1) {
                    chain.step(icon(worst), text("users", count(users)));
                }
                explain(worst, chain, seen, users.size() > 1 ? Lead.ONE : Lead.USER);
            } else {
                chain.step(icon(worst), text("user_busy", count(users)));
                users.forEach(chain::blame);
                advice(worst, chain);
            }
            return;
        }
        LineNode end = takers.get(0);
        chain.step(icon(end), end.kind == Kind.GAP ? text("source_gap") : end.measured
                ? text("end_full", end.name, rate(end.in.of(want::accepts), product.isFluid())) : text("network_full", end.name));
        chain.blame(end);
    }

    // ---- warnings

    /** Storages that fill the gap for now, and will run out. */
    private void shortages(Chain chain) {
        for (LineNode node : line.nodes.values()) {
            if (node.kind != Kind.BUFFER) {
                continue;
            }
            for (Stuff stuff : interesting(node)) {
                double left = secondsLeft(node, stuff);
                if (left > 0 && left < SOON_SECONDS && machines().stream().anyMatch(machine -> machine.machine.needs().stream()
                        .anyMatch(want -> want.accepts(stuff)))) {
                    chain.step(stuff.icon(), text("runs_out", node.name, stuff.name(), time(left)));
                }
            }
        }
    }

    /** How long a storage lasts if it goes on like this; 0 when it doesn't drain. */
    private double secondsLeft(LineNode node, Stuff stuff) {
        long change = node.buffer.change(stuff::equals);
        return change >= 0 ? 0 : node.buffer.amount(stuff::equals) / (-change / seconds);
    }

    // ---- everything there is ---------------------------------------------------------------------

    private List<Section> sections(Set<LineNode> culprits) {
        List<Section> sections = new ArrayList<>();
        for (Kind kind : List.of(Kind.MACHINE, Kind.BUFFER, Kind.END, Kind.OTHER)) {
            List<Row> rows = new ArrayList<>();
            switch (kind) {
                case MACHINE -> machines(culprits, rows);
                case BUFFER -> buffers(culprits, rows);
                default -> line.nodes.values().stream().filter(node -> node.kind == kind && !node.junction && !node.gone)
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
        for (LineNode node : machines()) {
            Times times = node.machine.times();
            alike.computeIfAbsent(List.of(name(node).getString(), culprits.contains(node), times.lost() < NEGLIGIBLE ? 0 : cause(node)),
                    key -> new ArrayList<>()).add(node);
        }
        alike.values().forEach(nodes -> rows.add(machine(nodes, culprits)));
    }

    /** What it loses the most time to, to tell whether others lose it to the same. */
    private static String cause(LineNode node) {
        Times times = node.machine.times();
        int most = most(times);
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
        if (lost >= NEGLIGIBLE) {
            int most = most(node.machine.times());
            Times its = node.machine.times();
            List<Lack> lacks = node.machine.lacks();
            Stuff stuck = node.machine.stuck();
            Component reason = node.machine.otherReason();
            detail = most == its.starved() && !lacks.isEmpty() ? text("row.waits", lacks.get(0).want().name(), percent(times.share(times.starved())))
                    : most == its.starved() ? text("row.nothing") : most == its.blocked()
                    ? stuck == null ? text("row.stands") : text("row.stuck", stuck.name(), percent(times.share(times.blocked())))
                    : most == its.powerless() ? text("row.powerless", percent(times.share(times.powerless())))
                    : most == its.off() ? text("row.off")
                    : most == its.unformed() ? text("row.unformed")
                    : reason == null ? text("row.stands") : reason;
        }
        SlotState state = culprits.contains(node) ? SlotState.MISSING : lost >= NEGLIGIBLE ? SlotState.SHORT : SlotState.OK;
        return new Row(icon(node), nodes.size() == 1 ? name(node) : Component.translatable("frequencylens.amount.item", nodes.size(), name(node)),
                text(nodes.size() == 1 ? "row.runs" : "row.run", percent(1 - lost)), detail, state, node.pos());
    }

    private static int most(Times times) {
        return Math.max(Math.max(Math.max(times.starved(), times.blocked()), Math.max(times.powerless(), times.off())),
                Math.max(times.unformed(), times.other()));
    }

    /** The few things there is most of, so a big storage doesn't fill the whole list. */
    private List<Stuff> interesting(LineNode node) {
        List<Stuff> kinds = new ArrayList<>();
        for (Tally tally : List.of(node.in, node.out)) {
            most(tally).stream().filter(stuff -> !kinds.contains(stuff)).forEach(kinds::add);
        }
        if (kinds.isEmpty()) {
            node.buffer.kinds().forEach(kinds::add);
            kinds.sort(Comparator.comparingLong((Stuff stuff) -> node.buffer.amount(stuff::equals)).reversed());
        }
        return kinds.stream().limit(STUFF_PER_NODE).toList();
    }

    private static List<Stuff> most(Tally tally) {
        return tally.amounts().entrySet().stream().sorted(Map.Entry.<Stuff, Long>comparingByValue().reversed())
                .map(Map.Entry::getKey).toList();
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
        for (LineNode node : line.nodes.values()) {
            if (node.kind == Kind.BUFFER && !node.gone) {
                held(node, culprits).forEach(held -> alike.computeIfAbsent(held.looks(), key -> new ArrayList<>()).add(held));
            }
        }
        for (List<Held> same : alike.values()) {
            Held held = same.get(0);
            LineNode node = held.node;
            Component name = same.size() == 1 ? node.name : Component.translatable("frequencylens.amount.item", same.size(), node.name);
            rows.add(held.stuff == null ? new Row(icon(node), name, held.trend, Component.empty(), held.state, node.pos())
                    : new Row(held.stuff.icon(), held.stuff.name(), held.amount, text("row.in", name, held.trend), held.state, node.pos()));
        }
    }

    private List<Held> held(LineNode node, Set<LineNode> culprits) {
        List<Held> all = new ArrayList<>();
        List<Stuff> kinds = interesting(node);
        if (kinds.isEmpty()) {
            all.add(new Held(node, null, Component.empty(), text(node.buffer.isEmpty() ? "row.empty" : "row.unused"), SlotState.OK));
        }
        boolean fed = !graph.neighbours(node, false, null).isEmpty();
        for (Stuff stuff : kinds) {
            long amount = node.buffer.amount(stuff::equals);
            long change = node.buffer.change(stuff::equals);
            boolean room = node.buffer.hasRoom(stuff);
            double left = secondsLeft(node, stuff);
            Component trend = amount == 0 ? text("row.empty") : !room ? text("row.full")
                    : left > 0 ? text("row.drains", perSecond(-change / seconds, stuff.isFluid()), time(left))
                    : change > 0 ? text("row.fills", perSecond(change / seconds, stuff.isFluid())) : text("row.steady");
            SlotState state = culprits.contains(node) ? SlotState.MISSING
                    // Full is only bad for something that wants to put more in, and empty when it isn't meant to pass everything on.
                    : !room && fed || left > 0 && left < SOON_SECONDS ? SlotState.SHORT : SlotState.OK;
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
        most(tally).stream().limit(STUFF_PER_NODE).forEach(stuff -> rows.add(new Row(stuff.icon(), stuff.name(),
                rate(tally.of(stuff::equals), stuff.isFluid()), text(way, node.name), state, node.pos())));
    }

    // ---- texts -----------------------------------------------------------------------------------

    private static void advice(LineNode node, Chain chain) {
        Component advice = node.machine.advice();
        chain.step(Icon.NONE, advice == null ? text("advice.any") : advice);
    }

    private static Icon icon(LineNode node) {
        return node.icon.isEmpty() ? Icon.NONE : Icon.of(node.icon);
    }

    private static boolean sameKind(LineNode a, LineNode b) {
        return ItemStack.isSameItem(a.icon, b.icon);
    }

    /** "3 × Macerator, Mixer" */
    private Component count(List<LineNode> nodes) {
        Map<Item, List<LineNode>> kinds = new LinkedHashMap<>();
        nodes.forEach(node -> kinds.computeIfAbsent(node.icon.getItem(), item -> new ArrayList<>()).add(node));
        MutableComponent text = Component.empty();
        for (List<LineNode> same : kinds.values()) {
            text.append(text.getSiblings().isEmpty() ? "" : ", ").append(same.size() == 1 ? name(same.get(0))
                    : Component.translatable("frequencylens.amount.item", same.size(), same.get(0).name));
        }
        return text;
    }

    /** What {@code amount} since the watch began comes to. */
    private Component rate(long amount, boolean fluid) {
        return amount == 0 ? text("rate.none") : perSecond(amount / seconds, fluid);
    }

    /** Slow ones are easier to read by the minute. */
    private static Component perSecond(double amount, boolean fluid) {
        String unit = fluid ? " mB" : "";
        return amount < 1 ? text("rate.minute", decimal(amount * 60) + unit) : text("rate.second", decimal(amount) + unit);
    }

    private static String decimal(double value) {
        String text = String.format(Locale.ROOT, value < 100 ? "%,.1f" : "%,.0f", value);
        return text.endsWith(".0") ? text.substring(0, text.length() - 2) : text;
    }

    private static String amount(long amount, boolean fluid) {
        return String.format(Locale.ROOT, "%,d", amount) + (fluid ? " mB" : "");
    }

    private static String percent(double share) {
        return Math.round(share * 100) + "%";
    }

    private static Component time(double seconds) {
        return seconds < 60 ? Component.translatable("frequencylens.machine.seconds", Math.max(1, Math.round(seconds)))
                : Component.translatable("frequencylens.machine.minutes", Math.round(seconds / 60));
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("frequencylens.line." + key, args);
    }
}
