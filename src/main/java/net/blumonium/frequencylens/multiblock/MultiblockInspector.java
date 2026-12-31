package net.blumonium.frequencylens.multiblock;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** Finds out what is wrong with a multiblock. Implemented per tech mod; every method only reads the world. */
public interface MultiblockInspector {

    /** Whether the lens takes clicks on this block (either side). */
    boolean isMachine(Level level, BlockPos pos);

    /** The controller at {@code pos}, or of the formed multiblock the part at {@code pos} belongs to; else null. */
    @Nullable
    BlockPos controllerAt(Level level, BlockPos pos);

    /** The controller's structure problems, or null when it is formed or no controller is there. */
    @Nullable
    StructureReport inspectStructure(ServerLevel level, BlockPos controller, ServerPlayer player);

    /** What a formed multiblock is doing, or lacks. */
    MachineResult inspectMachine(ServerLevel level, BlockPos controller, ServerPlayer player);

    /** Whether a formed controller is at {@code pos}. */
    boolean isFormed(Level level, BlockPos pos);

    /** The name of the multiblock at {@code pos}. */
    Component name(Level level, BlockPos pos);

    /** A look at a running machine over some time, to find what keeps it from doing more. */
    interface Observation {
        /** Before this, single ticks and short pauses weigh too much for a reliable answer. */
        int SETTLED_SECONDS = 10;

        /** Called at the end of every tick. False when the machine is gone or was changed. */
        boolean sample();

        /** What all samples so far add up to. Can be called at any time, and again after more samples. */
        MachineReport report();
    }

    /** A report to show in full, one line when there is nothing to fix, or a running machine to watch. */
    record MachineResult(@Nullable MachineReport report, @Nullable Component message, @Nullable Observation observation) {
        public static MachineResult message(Component message) {
            return new MachineResult(null, message, null);
        }

        public static MachineResult report(MachineReport report) {
            return new MachineResult(report, null, null);
        }

        public static MachineResult watch(Observation observation) {
            return new MachineResult(null, null, observation);
        }
    }
}
