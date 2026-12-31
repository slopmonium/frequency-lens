package net.blumonium.frequencylens.line;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** One thing in a line that isn't a pipe, with what the pipes brought and took since the watch began. */
public final class LineNode {
    public enum Kind {
        MACHINE,
        /** A storage in the middle of the line. */
        BUFFER,
        /** Where the line goes on somewhere else, such as an ender storage or an ME network. */
        END,
        /** Any other block; only what goes in and out is known. */
        OTHER,
        /** In a chunk that isn't loaded. */
        GAP
    }

    /**
     * @param face for something on one side of a block, such as a cover, that side
     */
    public record Key(BlockPos pos, @Nullable Direction face) {
    }

    public final Key key;
    public final Kind kind;
    public final ItemStack icon;
    public final Component name;
    /** Only for a {@link Kind#MACHINE}. */
    @Nullable
    public final LineMachine machine;
    /** Only for a {@link Kind#BUFFER}. */
    @Nullable
    public final LineBuffer buffer;
    /** What went into it, and what came out of it. */
    public final Tally in = new Tally();
    public final Tally out = new Tally();
    /** The same for each place where pipes meet it, only for those that need to know. */
    private final Map<LineFlows.Port, Tally> passed = new HashMap<>();
    /** Whether what goes in and out can be counted. */
    public final boolean measured;
    /** Where pipes of two kinds meet. Everything passes through at once, so it is never shown. */
    final boolean junction;
    /** A multiblock has more than one. */
    Set<BlockPos> blocks;
    /** Whether it isn't there any more. */
    boolean gone;

    private LineNode(Key key, Kind kind, ItemStack icon, Component name, Set<BlockPos> blocks, @Nullable LineMachine machine,
                     @Nullable LineBuffer buffer, boolean measured, boolean junction) {
        this.key = key;
        this.kind = kind;
        this.icon = icon;
        this.name = name;
        this.blocks = blocks;
        this.machine = machine;
        this.buffer = buffer;
        this.measured = measured;
        this.junction = junction;
    }

    public static LineNode machine(BlockPos pos, ItemStack icon, Component name, Set<BlockPos> blocks, LineMachine machine) {
        return new LineNode(key(pos, null), Kind.MACHINE, icon, name, blocks, machine, null, true, false);
    }

    public static LineNode buffer(BlockPos pos, ItemStack icon, Component name, Set<BlockPos> blocks, LineBuffer.Contents contents) {
        return new LineNode(key(pos, null), Kind.BUFFER, icon, name, blocks, null, new LineBuffer(contents), true, false);
    }

    /** @param face for one that is only on one side of the block */
    public static LineNode end(BlockPos pos, @Nullable Direction face, ItemStack icon, Component name, boolean measured) {
        return new LineNode(key(pos, face), Kind.END, icon, name, Set.of(pos), null, null, measured, false);
    }

    public static LineNode other(BlockPos pos, ItemStack icon, Component name) {
        return other(pos, icon, name, Set.of(pos));
    }

    public static LineNode other(BlockPos pos, ItemStack icon, Component name, Set<BlockPos> blocks) {
        return new LineNode(key(pos, null), Kind.OTHER, icon, name, blocks, null, null, true, false);
    }

    static LineNode gap(BlockPos pos) {
        return new LineNode(key(pos, null), Kind.GAP, ItemStack.EMPTY, Component.translatable("frequencylens.line.gap"),
                Set.of(pos), null, null, true, false);
    }

    /** Between two pipes next to each other; the same whichever is named first. */
    static LineNode junction(BlockPos a, BlockPos b) {
        BlockPos first = a.compareTo(b) < 0 ? a : b;
        BlockPos second = first == a ? b : a;
        Direction side = Direction.getNearest(second.getX() - first.getX(), second.getY() - first.getY(),
                second.getZ() - first.getZ());
        return new LineNode(key(first, side), Kind.OTHER, ItemStack.EMPTY, Component.empty(), Set.of(a, b), null, null, true, true);
    }

    private static Key key(BlockPos pos, @Nullable Direction face) {
        return new Key(pos.immutable(), face);
    }

    /** What moved through one place, kept for as long as the node is. */
    Tally passed(LineFlows.Port port) {
        return passed.computeIfAbsent(port, key -> new Tally());
    }

    public BlockPos pos() {
        return key.pos;
    }
}
