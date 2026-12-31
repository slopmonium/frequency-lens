package net.blumonium.frequencylens.line;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Where the hooks in {@code net.blumonium.frequencylens.mixin} report what pipes, covers and machines really move.
 *
 * <p>Those hooks sit in code that runs all the time, so while no line is watched each of them does nothing but
 * look at {@link #active()}. They must check that before anything that costs more.
 */
public final class LineFlows {
    /**
     * One side of the block that does the moving, seen from that block.
     *
     * @param out away from the block, towards its neighbour on that side
     */
    record Port(BlockPos pos, Direction side, boolean out) {
    }

    private static boolean enabled;
    @Nullable
    private static Thread serverThread;
    private static final List<Line> lines = new ArrayList<>();

    private LineFlows() {
    }

    /** On the server thread, as all of this. */
    static void add(Line line) {
        lines.add(line);
        serverThread = Thread.currentThread();
        enabled = true;
    }

    static void remove(Line line) {
        lines.remove(line);
        enabled = !lines.isEmpty();
    }

    /** A server stopped; nothing of it is to be kept. */
    static void clear() {
        lines.clear();
        enabled = false;
    }

    /** Whether any line is being watched. */
    public static boolean active() {
        return enabled && Thread.currentThread() == serverThread;
    }

    /** Whether something moved through this side of the block belongs to a line. */
    public static boolean isWatched(@Nullable Level level, BlockPos pos, @Nullable Direction side) {
        if (!active() || side == null) {
            return false;
        }
        for (Line line : lines) {
            if (line.level == level && (line.ports.containsKey(new Port(pos, side, true))
                    || line.ports.containsKey(new Port(pos, side, false)))) {
                return true;
            }
        }
        return false;
    }

    /** Something really moved, not simulated. */
    public static void moved(@Nullable Level level, BlockPos pos, @Nullable Direction side, boolean out, ItemStack stack,
                             int amount) {
        if (active() && side != null && amount > 0 && !stack.isEmpty()) {
            moved(level, new Port(pos, side, out), Stuff.of(stack), amount);
        }
    }

    public static void moved(@Nullable Level level, BlockPos pos, @Nullable Direction side, boolean out, FluidStack stack,
                             int amount) {
        if (active() && side != null && amount > 0 && !stack.isEmpty()) {
            moved(level, new Port(pos, side, out), Stuff.of(stack), amount);
        }
    }

    private static void moved(@Nullable Level level, Port port, Stuff stuff, long amount) {
        for (Line line : lines) {
            List<Tally> tallies = line.level == level ? line.ports.get(port) : null;
            if (tallies != null) {
                tallies.forEach(tally -> tally.add(stuff, amount));
            }
        }
    }
}
