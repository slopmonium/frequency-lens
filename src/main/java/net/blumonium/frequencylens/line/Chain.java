package net.blumonium.frequencylens.line;

import net.blumonium.frequencylens.line.LineNode.Kind;
import net.blumonium.frequencylens.multiblock.MachineReport.Icon;
import net.blumonium.frequencylens.multiblock.MachineReport.Problem;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static net.blumonium.frequencylens.line.LineTexts.text;

/** The way from a machine that loses time to the reason for it. */
final class Chain {
    private static final int MAX_STEPS = 10;
    private static final int FIRST_STEPS = 3;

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

    /**
     * Takes in another one that has found the same reason, so it is told once. One that is only about a connection has
     * no culprit; alike connections beside each other are one reason in more places.
     */
    boolean absorb(Chain other) {
        if (!culprits.equals(other.culprits)) {
            return false;
        }
        if (culprits.isEmpty() && !places.equals(other.places)) {
            if (!texts().equals(other.texts())) {
                return false;
            }
            other.places.stream().filter(place -> !places.contains(place)).forEach(places::add);
        }
        return true;
    }

    private List<String> texts() {
        return steps.stream().map(step -> step.text().getString()).toList();
    }

    void blame(LineNode node) {
        if (culprits.add(node) && node.kind != Kind.GAP) {
            places.add(node.pos());
        }
    }
}
