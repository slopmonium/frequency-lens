package net.blumonium.frequencylens.line;

import net.blumonium.frequencylens.line.LineLink.Ending;
import net.blumonium.frequencylens.line.LineNode.Kind;
import net.blumonium.frequencylens.line.LineProvider.Mover;
import net.blumonium.frequencylens.line.LineProvider.Outlet;
import net.blumonium.frequencylens.line.LineProvider.PipeEnd;
import net.blumonium.frequencylens.line.LineProvider.PipeOutlet;
import net.blumonium.frequencylens.line.LineProvider.Pipes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Follows pipes and direct connections from one block to every block of its line. The nearest ones come first, so a
 * line that is too long loses its far ends. Never loads a chunk.
 */
final class LineSurvey {
    static final int MAX_NODES = 512;

    private final Line line;
    private final ServerPlayer player;
    private final List<LineProvider> providers;
    /** What was found before; a node that is still there keeps what it has counted. */
    private final Map<LineNode.Key, LineNode> before;
    private final Map<BlockPos, LineNode> owners = new HashMap<>();
    private final Map<BlockPos, Pipes> pipes = new HashMap<>();
    private final Map<Pipes, LineLink> connected = new IdentityHashMap<>();
    /** Pipes that lead on to pipes of another kind, and where they do. */
    private final Deque<Pipes> toConnect = new ArrayDeque<>();
    private final Map<Pipes, List<PipeEnd>> joints = new IdentityHashMap<>();
    private final Set<Object> ends = new HashSet<>();
    private final Set<Object> direct = new HashSet<>();
    private final Deque<LineNode> toVisit = new ArrayDeque<>();

    private LineSurvey(Line line, ServerPlayer player, List<LineProvider> providers, Map<LineNode.Key, LineNode> before) {
        this.line = line;
        this.player = player;
        this.providers = providers;
        this.before = before;
    }

    static Line run(ServerLevel level, ServerPlayer player, BlockPos start, Map<LineNode.Key, LineNode> before) {
        LineSurvey survey = new LineSurvey(new Line(level), player, Lines.providers(), before);
        survey.follow(start.immutable());
        return survey.line;
    }

    private void follow(BlockPos start) {
        Pipes first = pipes(start);
        if (first != null) {
            connect(first);
        } else {
            nodeAt(start);
        }
        while (!toVisit.isEmpty() || !toConnect.isEmpty()) {
            if (!toConnect.isEmpty()) {
                connect(toConnect.poll());
                continue;
            }
            LineNode node = toVisit.poll();
            if (!node.junction && node.kind != Kind.END && node.kind != Kind.GAP) {
                node.blocks.forEach(pos -> around(node, pos));
            }
        }
    }

    @Nullable
    private BlockEntity block(BlockPos pos) {
        BlockEntity block = line.level.isLoaded(pos) ? line.level.getBlockEntity(pos) : null;
        return block == null || block.isRemoved() ? null : block;
    }

    // ---- nodes -----------------------------------------------------------------------------------

    /** What stands at a place; null when there is no room for more. */
    @Nullable
    private LineNode nodeAt(BlockPos pos) {
        LineNode known = owners.get(pos);
        if (known != null) {
            return known;
        }
        if (!line.level.isLoaded(pos)) {
            return add(LineNode.gap(pos));
        }
        BlockEntity block = block(pos);
        if (block == null) {
            return null;
        }
        for (LineProvider provider : providers) {
            LineNode node = provider.node(line.level, player, pos, block);
            if (node != null) {
                return add(node);
            }
        }
        return add(LineNode.other(pos, new ItemStack(block.getBlockState().getBlock()), block.getBlockState().getBlock().getName()));
    }

    @Nullable
    private LineNode add(LineNode found) {
        LineNode node = line.nodes.get(found.key);
        if (node == null) {
            if (line.nodes.size() >= MAX_NODES) {
                line.cut = true;
                return null;
            }
            LineNode old = before.get(found.key);
            node = old != null && old.kind == found.kind && !old.gone ? old : found;
            node.blocks = found.blocks;
            line.nodes.put(node.key, node);
            toVisit.add(node);
        }
        if (node.key.face() == null && !node.junction) {
            for (BlockPos pos : node.blocks) {
                owners.putIfAbsent(pos, node);
            }
        }
        return node;
    }

    // ---- links -----------------------------------------------------------------------------------

    @Nullable
    private Pipes pipes(BlockPos pos) {
        Pipes known = pipes.get(pos);
        if (known != null || !line.level.isLoaded(pos)) {
            return known;
        }
        BlockState state = line.level.getBlockState(pos);
        BlockEntity block = block(pos);
        for (LineProvider provider : providers) {
            Pipes found = provider.pipes(line.level, pos, state, block);
            if (found != null) {
                found.pipes().forEach(pipe -> pipes.put(pipe, found));
                pipes.put(pos, found);
                return found;
            }
        }
        return null;
    }

    private void around(LineNode node, BlockPos pos) {
        BlockEntity block = block(pos);
        if (block == null) {
            return;
        }
        for (LineProvider provider : providers) {
            for (Outlet outlet : provider.outlets(line.level, pos, block)) {
                outlet(node, pos, outlet);
            }
        }
        for (Direction side : Direction.values()) {
            BlockPos next = pos.relative(side);
            if (node.blocks.contains(next)) {
                continue;
            }
            Pipes network = pipes(next);
            if (network != null) {
                if (!connected.containsKey(network) && network.ends().stream().anyMatch(end -> node.blocks.contains(
                        end.pipe().relative(end.side())))) {
                    connect(network);
                }
                continue;
            }
            BlockEntity neighbour = block(next);
            if (neighbour == null) {
                continue;
            }
            for (LineProvider provider : providers) {
                for (Mover mover : provider.movers(line.level, pos, block, side)) {
                    direct(pos, block, side, next, neighbour, mover);
                }
                for (Mover mover : provider.movers(line.level, next, neighbour, side.getOpposite())) {
                    direct(next, neighbour, side.getOpposite(), pos, block, mover);
                }
            }
        }
    }

    private void connect(Pipes network) {
        if (connected.containsKey(network)) {
            return;
        }
        LineLink link = new LineLink(network.icon(), network.name(), true);
        connected.put(network, link);
        network.ends().forEach(end -> end(link, end));
        joints.getOrDefault(network, List.of()).forEach(end -> end(link, end));
        for (BlockPos next : network.open()) {
            Pipes other = pipes(next);
            if (other != null) {
                toConnect.add(other);
            }
        }
        for (PipeOutlet place : network.outlets()) {
            Outlet outlet = place.outlet();
            LineNode end = add(outlet.end());
            if (end != null) {
                link.endings.add(new Ending(end, place.pipe(), !outlet.out(), outlet.fluid(), 0,
                        against(end, place.pipe(), outlet.side(), !outlet.out())));
                count(place.pipe(), outlet.side(), true, end.in);
                count(place.pipe(), outlet.side(), false, end.out);
            }
        }
        for (BlockPos pos : network.gaps()) {
            LineNode gap = nodeAt(pos);
            if (gap != null) {
                for (boolean fluid : new boolean[] {false, true}) {
                    link.endings.add(new Ending(gap, pos, true, fluid, 0));
                    link.endings.add(new Ending(gap, pos, false, fluid, 0));
                }
            }
        }
        line.links.add(link);
    }

    private void end(LineLink link, PipeEnd end) {
        if (!ends.add(List.of(end.pipe(), end.side(), end.fluid()))) {
            return;
        }
        BlockPos at = end.pipe().relative(end.side());
        Pipes other = pipes(at);
        LineNode node = other == null ? nodeAt(at) : add(LineNode.junction(end.pipe(), at));
        if (node == null) {
            return;
        }
        link.endings.add(new Ending(node, end.pipe(), end.source(), end.fluid(), end.limit(),
                against(node, end.pipe(), end.side(), end.source())));
        // Both ways, as some blocks do what the pipe's setting doesn't tell.
        count(end.pipe(), end.side(), true, node.in);
        count(end.pipe(), end.side(), false, node.out);
        if (other != null) {
            // What leaves these pipes here goes into the others, whether or not they show that they take it.
            PipeEnd joint = new PipeEnd(at, end.side().getOpposite(), !end.source(), end.fluid(), 0);
            LineLink known = connected.get(other);
            if (known != null) {
                end(known, joint);
            } else {
                joints.computeIfAbsent(other, key -> new ArrayList<>()).add(joint);
                toConnect.add(other);
            }
        }
    }

    /** @param pos the block that does the moving, towards or from the one next to it on {@code side} */
    private void direct(BlockPos pos, BlockEntity block, Direction side, BlockPos next, BlockEntity neighbour, Mover mover) {
        if (!direct.add(List.of(pos, side, mover.out(), mover.fluid()))
                || !LineProvider.connects(neighbour, side.getOpposite(), mover.fluid())) {
            return;
        }
        LineNode here = nodeAt(pos);
        LineNode there = nodeAt(next);
        if (here == null || there == null || here == there) {
            return;
        }
        ItemStack icon = new ItemStack(block.getBlockState().getBlock());
        LineLink link = new LineLink(icon, icon.getHoverName(), false);
        link.endings.add(new Ending(here, pos, mover.out(), mover.fluid(), mover.limit()));
        link.endings.add(new Ending(there, pos, !mover.out(), mover.fluid(), mover.limit()));
        count(pos, side, mover.out(), mover.out() ? here.out : there.out);
        count(pos, side, mover.out(), mover.out() ? there.in : here.in);
        line.links.add(link);
    }

    private void outlet(LineNode node, BlockPos pos, Outlet outlet) {
        LineNode end = add(outlet.end());
        if (end == null) {
            return;
        }
        LineLink link = new LineLink(end.icon, end.name, false);
        link.endings.add(new Ending(node, pos, outlet.out(), outlet.fluid(), 0));
        link.endings.add(new Ending(end, pos, !outlet.out(), outlet.fluid(), 0));
        count(pos, outlet.side(), outlet.out(), outlet.out() ? node.out : end.out);
        count(pos, outlet.side(), outlet.out(), outlet.out() ? end.in : node.in);
        line.links.add(link);
    }

    /** Counts what goes into a node where the pipe is set to take from it, and the reverse. */
    @Nullable
    private Tally against(LineNode node, BlockPos pipe, @Nullable Direction side, boolean source) {
        if (side == null) {
            return null;
        }
        Tally tally = node.passed(new LineFlows.Port(pipe, side, source));
        count(pipe, side, source, tally);
        return tally;
    }

    private void count(BlockPos pos, @Nullable Direction side, boolean out, Tally tally) {
        if (side != null) {
            List<Tally> tallies = line.ports.computeIfAbsent(new LineFlows.Port(pos, side, out), port -> new ArrayList<>());
            if (!tallies.contains(tally)) { // an end for items and one for fluids
                tallies.add(tally);
            }
        }
    }

}
