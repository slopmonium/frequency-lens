package net.blumonium.frequencylens.line;

import com.google.common.collect.Iterables;
import net.blumonium.frequencylens.line.LineLink.Ending;
import net.blumonium.frequencylens.line.LineMachine.Lack;
import net.blumonium.frequencylens.line.LineMachine.Times;
import net.blumonium.frequencylens.line.LineNode.Kind;
import net.blumonium.frequencylens.multiblock.MachineReport.Icon;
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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import static net.blumonium.frequencylens.line.LineTexts.icon;
import static net.blumonium.frequencylens.line.LineTexts.perSecond;
import static net.blumonium.frequencylens.line.LineTexts.percent;
import static net.blumonium.frequencylens.line.LineTexts.text;
import static net.blumonium.frequencylens.line.LineTexts.time;
import static net.blumonium.frequencylens.line.LineTexts.times;

/**
 * Finds what holds a line back.
 *
 * <p>Only the machines at the end of the line decide how much comes out of it; one further up that waits now and then
 * may simply be faster than it has to be. So this starts at the end. A machine there that waits for an ingredient
 * leads back to where that comes from, and so on, until something doesn't wait for anything else: that is the cause.
 * One that has no room for its products leads the other way, to whatever should take them.
 */
final class LineCauses {
    /** A pipe that moves this share of the most it can is full. */
    private static final double FULL = 0.9;
    private static final int MAX_FINDINGS = 3;

    private final LineFacts facts;

    LineCauses(LineFacts facts) {
        this.facts = facts;
    }

    /** The ways to the causes, the most important one first. */
    List<Chain> find() {
        List<LineNode> last = new ArrayList<>(last());
        last.sort(Comparator.comparingDouble((LineNode node) -> node.machine.times().lost()).reversed());
        List<Chain> chains = new ArrayList<>();
        List<LineNode> busy = new ArrayList<>();
        for (LineNode node : last) {
            if (node.machine.times().lost() < LineFacts.NEGLIGIBLE) {
                busy.add(node);
                continue;
            }
            Chain chain = new Chain();
            boolean alone = last.stream().noneMatch(other -> other != node && facts.name(other).getString().equals(facts.name(node).getString()));
            explain(node, chain, new HashSet<>(), alone ? Lead.FIRST : Lead.ONE);
            // Machines side by side often share a cause; it is told once.
            if (chains.stream().noneMatch(known -> known.absorb(chain)) && chains.size() < MAX_FINDINGS) {
                chains.add(chain);
            }
        }
        if (!chains.isEmpty()) {
            backlogs(busy, chains);
        } else if (!busy.isEmpty()) {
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

    /** A machine at the end that never pauses holds back its own products, whatever the others wait for. */
    private void backlogs(List<LineNode> busy, List<Chain> chains) {
        for (LineNode node : busy) {
            Stuff backlog = facts.backlog(node);
            if (backlog != null && chains.size() < MAX_FINDINGS && chains.stream().noneMatch(chain -> chain.culprits.contains(node))) {
                Chain chain = new Chain();
                chain.step(backlog.icon(), text("backlog", facts.name(node), backlog.name()));
                chain.blame(node);
                advice(node, chain);
                chains.add(chain);
            }
        }
    }

    /**
     * The machines that make something no other machine of the line uses. By-products don't count: what a line makes on
     * the side may go back to its start, or be of no use. In a loop there are none, so it's all of them.
     */
    private Collection<LineNode> last() {
        List<LineNode> machines = facts.machines();
        List<LineNode> last = machines.stream().filter(node -> {
            Set<LineNode> next = facts.graph.nextMachines(node);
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
        int most = LineFacts.most(times);
        List<Lack> lacks = machine.lacks();
        if (times.starved() == most && lacks.isEmpty()) {
            // It has been empty all along, so there is no telling what it is for.
            chain.step(icon(node), lead.say(facts.name(node), text("empty")));
            upstream(node, null, chain, seen);
        } else if (times.starved() == most) {
            Lack lack = lacks.get(0);
            chain.step(lack.want().icon(), lead.say(facts.name(node), text("waits", lack.want().name(), percent(LineFacts.waiting(machine)))));
            upstream(node, lack.want(), chain, seen);
        } else if (times.blocked() == most && machine.stuck() != null) {
            Stuff stuck = machine.stuck();
            chain.step(stuck.icon(), lead.say(facts.name(node), text("stuck", stuck.name(), percent(times.share(times.blocked())))));
            downstream(node, stuck, chain, seen);
        } else {
            chain.blame(node);
            Component reason = machine.otherReason();
            chain.step(icon(node), lead.say(facts.name(node), times.powerless() == most ? text("powerless", percent(times.share(times.powerless())))
                    : times.off() == most ? text("off")
                    : times.unformed() == most ? text("unformed")
                    : reason == null ? text("stands", percent(times.lost()))
                    : text("stands_for", percent(times.lost()), reason)));
        }
    }

    /** It came back to where it has been. */
    private void loop(LineNode node, Chain chain, Set<LineNode> seen) {
        if (chain.full.isEmpty()) {
            chain.step(icon(node), text("loop", facts.name(node)));
            seen.stream().filter(other -> other.kind == Kind.MACHINE).forEach(chain::blame);
            return;
        }
        // What can't be put away stops the very machines that would use it up. Only making room gets it going again.
        LineNode full = chain.full.get(chain.full.size() - 1);
        chain.step(icon(full), text("loop_full", facts.name(node), full.name));
        chain.blame(full);
    }

    // ---- towards where an ingredient comes from

    /** @param want null for anything at all */
    private boolean supplies(LineNode node, @Nullable Want want) {
        Predicate<Stuff> fits = fits(want);
        return switch (node.kind) {
            case MACHINE -> want == null || node.machine.products().stream().anyMatch(fits);
            case BUFFER -> want == null || node.buffer.hasHeld(want) || node.in.of(fits) > 0 || node.out.of(fits) > 0
                    || facts.graph.neighbours(node, false, want.fluid()).stream().anyMatch(other -> other.kind == Kind.MACHINE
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
        Set<LineNode> all = facts.graph.neighbours(node, false, want == null ? null : want.fluid());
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
            if (worst.machine.times().lost() >= LineFacts.NEGLIGIBLE) {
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
                facts.rate(main.out.of(fits), want != null && want.fluid())));
        chain.blame(main);
    }

    /** It runs dry, so on to what fills it. */
    private void throughBuffer(LineNode buffer, @Nullable Want want, Chain chain, Set<LineNode> seen) {
        if (!seen.add(buffer)) {
            chain.step(icon(buffer), text("loop", buffer.name));
            chain.blame(buffer);
        } else if (want != null && buffer.buffer.isShared(want)) {
            chain.step(icon(buffer), text("source_shared", buffer.name, facts.rate(buffer.out.of(fits(want)), want.fluid())));
            chain.blame(buffer);
        } else if (facts.graph.neighbours(buffer, false, want == null ? null : want.fluid()).stream().anyMatch(other -> supplies(other, want))) {
            // Things just pass through it.
            upstream(buffer, want, chain, seen);
        } else {
            boolean had = want == null ? !Iterables.isEmpty(buffer.buffer.kinds()) : buffer.buffer.hasHeld(want);
            chain.step(icon(buffer), text(had ? "source_empty" : "source_none_in", buffer.name));
            if (facts.graph.neighbours(buffer, false, want == null ? null : want.fluid()).isEmpty()) {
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
        // One that hasn't run at all may well make it, if only it could.
        LineNode idle = all.stream().filter(other -> other.kind == Kind.MACHINE && other.machine.times().worked() == 0)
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
            chain.step(want == null ? Icon.NONE : want.icon(), text("source_none", facts.name(node)));
            chain.blame(node);
        }
    }

    /** @param counted what of it moved, counted at the machine this is about: others may use the same storage */
    private void slowLink(LineNode from, LineNode to, @Nullable Want want, Tally counted, Chain chain) {
        boolean fluid = want == null ? from.buffer != null && !from.buffer.isStocked(stuff -> !stuff.isFluid()) : want.fluid();
        long moved = counted.of(fits(want));
        for (LineLink link : facts.graph.links(from)) {
            if (!facts.graph.meets(link, from, true, fluid) || !facts.graph.meets(link, to, false, fluid)) {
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
            double all = from.out.of(stuff -> stuff.isFluid() == fluid) / facts.seconds;
            chain.step(Icon.of(link.icon), moved == 0 ? text("moves_none", facts.name(to))
                    : limit > 0 && all >= limit * FULL ? text("moves_full", perSecond(limit, fluid)) : text("moves_slow"));
            return;
        }
        // Through more than one kind of pipe.
        chain.step(icon(from), plenty(from, text("connection"), moved, fluid));
        chain.step(Icon.NONE, moved == 0 ? text("moves_none", facts.name(to)) : text("moves_slow"));
        chain.blame(from);
    }

    private Component plenty(LineNode from, Component link, long moved, boolean fluid) {
        return moved == 0 ? text("plenty_none", facts.name(from), link) : text("plenty", facts.name(from), link, facts.rate(moved, fluid));
    }

    // ---- towards what should use a product

    private List<LineNode> takers(LineNode node, Stuff product) {
        Set<LineNode> next = facts.graph.neighbours(node, true, product.isFluid());
        List<LineNode> takers = next.stream().filter(other -> other.kind != Kind.MACHINE
                || other.machine.needs().stream().anyMatch(need -> need.accepts(product))).toList();
        // One that is busy with other things may not have got to it yet.
        return takers.isEmpty() ? next.stream().filter(other -> other.machine != null && other.machine.couldUse(product)).toList() : takers;
    }

    private void downstream(LineNode node, Stuff product, Chain chain, Set<LineNode> seen) {
        Want want = Want.of(product);
        List<LineNode> takers = takers(node, product);
        if (takers.isEmpty()) {
            chain.step(icon(node), text("no_taker", facts.name(node)));
            chain.blame(node);
            return;
        }
        // The same pipes may lead to storages for something else, so prefer one that is known to be for this.
        LineNode buffer = takers.stream().filter(other -> other.kind == Kind.BUFFER).max(Comparator.comparingInt((LineNode other) ->
                other.buffer.hasHeld(want) ? 2 : other.buffer.hasRoom(product) ? 1 : 0)).orElse(null);
        if (buffer != null && !buffer.buffer.hasHeld(want) && !buffer.buffer.hasRoom(product) && !buffer.buffer.isFull()) {
            chain.step(icon(buffer), text("no_place"));
            chain.blame(node);
            return;
        }
        if (buffer != null) {
            if (buffer.buffer.hasRoom(product)) {
                slowLink(node, buffer, want, node.out, chain);
            } else if (!seen.add(buffer)) {
                loop(buffer, chain, seen);
            } else {
                chain.full.add(buffer);
                chain.step(icon(buffer), text("buffer_full", buffer.name));
                if (facts.graph.neighbours(buffer, true, product.isFluid()).isEmpty()) {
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
            if (worst.machine.times().lost() >= LineFacts.NEGLIGIBLE) {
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
                ? text("end_full", end.name, facts.rate(end.in.of(want::accepts), product.isFluid())) : text("network_full", end.name));
        chain.blame(end);
    }

    // ---- warnings

    /** Storages that fill the gap for now, and will run out. */
    private void shortages(Chain chain) {
        for (LineNode node : facts.line.nodes.values()) {
            if (node.kind != Kind.BUFFER) {
                continue;
            }
            for (Stuff stuff : facts.interesting(node)) {
                double left = facts.secondsLeft(node, stuff);
                if (left > 0 && left < LineFacts.SOON_SECONDS && facts.machines().stream().anyMatch(machine -> machine.machine.needs().stream()
                        .anyMatch(want -> want.accepts(stuff)))) {
                    chain.step(stuff.icon(), text("runs_out", node.name, stuff.name(), time(left)));
                }
            }
        }
    }

    private static void advice(LineNode node, Chain chain) {
        Component advice = node.machine.advice();
        chain.step(Icon.NONE, advice == null ? text("advice.any") : advice);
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
            text.append(text.getSiblings().isEmpty() ? "" : ", ").append(times(same.size(), same.size() == 1 ? facts.name(same.get(0)) : same.get(0).name));
        }
        return text;
    }
}
