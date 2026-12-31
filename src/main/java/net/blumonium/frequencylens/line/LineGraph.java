package net.blumonium.frequencylens.line;

import net.blumonium.frequencylens.line.LineLink.Ending;
import net.blumonium.frequencylens.line.LineNode.Kind;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Which nodes of a line pass things on to which others. */
final class LineGraph {
    /**
     * What a node does with a link.
     *
     * @param source whether it gives to it, rather than getting from it
     */
    private record Role(boolean source, boolean fluid) {
    }

    private record Question(LineNode node, boolean downstream, @Nullable Boolean fluid) {
    }

    private final Map<LineNode, List<LineLink>> links = new HashMap<>();
    private final Map<LineLink, Map<Role, Set<LineNode>>> roles = new IdentityHashMap<>();
    /** A long pipe leads from many nodes to many others, and the same ones are asked for again and again. */
    private final Map<Question, Set<LineNode>> answers = new HashMap<>();

    LineGraph(Line line) {
        for (LineLink link : line.links) {
            Map<Role, Set<LineNode>> its = new HashMap<>();
            for (Ending ending : link.endings) {
                LineNode node = ending.node();
                its.computeIfAbsent(new Role(ending.source(), ending.fluid()), key -> new LinkedHashSet<>()).add(node);
                // Whatever the pipe's settings say: it does so.
                if (node.kind != Kind.MACHINE && !node.junction && (ending.source() ? node.in : node.out)
                        .of(stuff -> stuff.isFluid() == ending.fluid()) > 0) {
                    its.computeIfAbsent(new Role(!ending.source(), ending.fluid()), key -> new LinkedHashSet<>()).add(node);
                }
            }
            roles.put(link, its);
            its.values().stream().flatMap(Set::stream).distinct()
                    .forEach(node -> links.computeIfAbsent(node, key -> new ArrayList<>()).add(link));
        }
    }

    List<LineLink> links(LineNode node) {
        return links.getOrDefault(node, List.of());
    }

    /** Whether a node gives to a link ({@code source}), or gets from it. */
    boolean meets(LineLink link, LineNode node, boolean source, boolean fluid) {
        return nodes(link, source, fluid).contains(node);
    }

    private Set<LineNode> nodes(LineLink link, boolean source, boolean fluid) {
        return roles.get(link).getOrDefault(new Role(source, fluid), Set.of());
    }

    /**
     * What a node passes things on to, or gets them from.
     *
     * @param fluid only by links that carry fluids or, when false, items; null for both
     */
    Set<LineNode> neighbours(LineNode node, boolean downstream, @Nullable Boolean fluid) {
        Question question = new Question(node, downstream, fluid);
        Set<LineNode> known = answers.get(question);
        if (known == null) {
            known = new LinkedHashSet<>();
            find(node, downstream, fluid, known, new HashSet<>());
            known.remove(node);
            answers.put(question, known);
        }
        return known;
    }

    /** Goes on through the places where two kinds of pipes meet. */
    private void find(LineNode node, boolean downstream, @Nullable Boolean fluid, Set<LineNode> found, Set<LineNode> joints) {
        for (LineLink link : links(node)) {
            for (boolean kind : new boolean[] {false, true}) {
                if ((fluid != null && fluid != kind) || !meets(link, node, downstream, kind)) {
                    continue;
                }
                for (LineNode other : nodes(link, !downstream, kind)) {
                    if (!other.junction) {
                        found.add(other);
                    } else if (other != node && joints.add(other)) {
                        find(other, downstream, kind, found, joints);
                    }
                }
            }
        }
    }

    /** The machines that what a node gives can get to without passing through another machine. */
    Set<LineNode> nextMachines(LineNode from) {
        Set<LineNode> machines = new LinkedHashSet<>();
        Set<LineNode> seen = new HashSet<>(Set.of(from));
        Deque<LineNode> toVisit = new ArrayDeque<>(seen);
        while (!toVisit.isEmpty()) {
            for (LineNode next : neighbours(toVisit.poll(), true, null)) {
                if (next.kind == Kind.MACHINE && next != from) {
                    machines.add(next);
                } else if ((next.kind == Kind.BUFFER || next.kind == Kind.OTHER) && seen.add(next)) {
                    toVisit.add(next);
                }
            }
        }
        return machines;
    }
}
