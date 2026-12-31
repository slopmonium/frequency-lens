package net.blumonium.frequencylens.line;

import net.blumonium.frequencylens.multiblock.MachineReport.Icon;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/** One line being watched. Whoever starts it has to {@link #stop} it, or the hooks go on counting. */
public final class LineWatch {
    static final int UPDATE_TICKS = 20;
    /** The line may be changed while it is watched. */
    private static final int SURVEY_TICKS = 200;
    private static final int MAX_DISTANCE = 128;

    private final BlockPos start;
    private final Icon icon;
    private Line line;
    private int ticks;
    private boolean outdated;

    private LineWatch(Line line, BlockPos start) {
        this.line = line;
        this.start = start.immutable();
        this.icon = Icon.of(new ItemStack(line.level.getBlockState(start).getBlock()));
        line.lookAtStorages();
        LineFlows.add(line);
    }

    /** Null when nothing there is connected to anything. */
    @Nullable
    public static LineWatch start(ServerPlayer player, BlockPos start) {
        Line line = LineSurvey.run(player.serverLevel(), player, start, Map.of());
        return line.links.isEmpty() ? null : new LineWatch(line, start);
    }

    /** Called at the end of every tick. False when there is nothing left to watch, or the player is gone. */
    public boolean tick(ServerPlayer player) {
        ServerLevel level = line.level;
        if (player.level() != level || !level.isLoaded(start)
                || start.distToCenterSqr(player.position()) > (double) MAX_DISTANCE * MAX_DISTANCE) {
            return false;
        }
        ticks++;
        outdated |= !line.sample();
        if (ticks % UPDATE_TICKS != 0) {
            return true;
        }
        if (outdated || ticks % SURVEY_TICKS == 0) {
            outdated = false;
            Line found = LineSurvey.run(level, player, start, line.nodes);
            if (found.links.isEmpty()) {
                return false;
            }
            LineFlows.remove(line);
            line = found;
            LineFlows.add(line);
        }
        line.lookAtStorages();
        return true;
    }

    public void stop() {
        LineFlows.remove(line);
    }

    /** What is known by now. */
    public LineReport report() {
        return LineAnalysis.report(line, icon, ticks);
    }

    public Line line() {
        return line;
    }

    public int ticks() {
        return ticks;
    }
}
