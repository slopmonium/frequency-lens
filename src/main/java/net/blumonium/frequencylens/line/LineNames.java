package net.blumonium.frequencylens.line;

import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** A line can have many machines of a kind, so those that make different things are told apart by what they make. */
final class LineNames {
    private LineNames() {
    }

    /** The names of those machines whose own name isn't enough. */
    static Map<LineNode, Component> of(Collection<LineNode> machines) {
        Map<String, List<LineNode>> alike = new HashMap<>();
        machines.forEach(node -> alike.computeIfAbsent(node.name.getString(), name -> new ArrayList<>()).add(node));
        Map<LineNode, Component> names = new HashMap<>();
        for (List<LineNode> nodes : alike.values()) {
            if (nodes.stream().flatMap(node -> product(node).map(Component::getString).stream()).distinct().count() > 1) {
                nodes.forEach(node -> product(node).ifPresent(product ->
                        names.put(node, Component.translatable("frequencylens.line.makes", node.name, product))));
            }
        }
        return names;
    }

    private static Optional<Component> product(LineNode node) {
        return node.machine.mainProducts().stream().findFirst().map(Stuff::name);
    }
}
