package net.blumonium.frequencylens.line;

import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Machines, storages and what connects them, with everything counted since the watch began. */
public final class Line {
    public final ServerLevel level;
    public final Map<LineNode.Key, LineNode> nodes = new LinkedHashMap<>();
    public final List<LineLink> links = new ArrayList<>();
    final Map<LineFlows.Port, List<Tally>> ports = new HashMap<>();
    /** Whether the line goes on beyond what is watched. */
    boolean cut;

    Line(ServerLevel level) {
        this.level = level;
    }

    /** False when something is gone, so the line needs another look. */
    boolean sample() {
        boolean complete = true;
        for (LineNode node : nodes.values()) {
            if (node.machine != null && !node.gone) {
                node.gone = !node.machine.sample();
                complete &= !node.gone;
            }
            if (node.buffer != null) {
                node.buffer.sample();
            }
        }
        return complete;
    }

    /** So the amounts are those of right now. */
    void lookAtStorages() {
        for (LineNode node : nodes.values()) {
            if (node.buffer != null) {
                node.buffer.look();
            }
        }
    }

    public boolean isCut() {
        return cut;
    }
}
