package net.blumonium.frequencylens.shots;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.WorkableTieredMachine;
import com.gregtechceu.gtceu.common.data.GTMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Many machines side by side in two stages with one drawer in between. Each stage has rows of machines, with a pipe
 * above them that brings what they need and one below that takes what they make.
 */
final class BigLine {
    static final int PER_ROW = 20;
    private static final int MACERATOR_ROWS = 5;
    private static final int COMPRESSOR_ROWS = 3;
    private static final int ROW_DISTANCE = 3;

    final LineRig rig;
    final List<BlockPos> macerators = new ArrayList<>();
    final List<BlockPos> compressors = new ArrayList<>();

    BigLine(LineRig rig) {
        this.rig = rig;
    }

    void build() {
        int west = -1;
        BlockPos start = rig.at(west - 1, 1, 0);
        rig.drawer(start, new ItemStack(LineShots.A, 2000));
        rig.refill(start, new ItemStack(LineShots.A, 2000));
        int end = stage(GTMachines.MACERATOR[GTValues.LV], macerators, 0, MACERATOR_ROWS, west, PER_ROW, Direction.WEST);

        BlockPos between = rig.at(PER_ROW, -1, end + 1);
        rig.drawer(between, new ItemStack(LineShots.B));
        BlockPos out = between.south();
        rig.pipe(out, LineRig.ITEMS, Direction.NORTH);
        rig.upgrade(out, Direction.NORTH);
        rig.pipe(out.above(), LineRig.ITEMS);
        rig.pipe(out.above(2), LineRig.ITEMS);
        int last = stage(GTMachines.COMPRESSOR[GTValues.LV], compressors, end + 3, COMPRESSOR_ROWS, PER_ROW, west, null);

        BlockPos made = rig.at(west, -1, last + 1);
        rig.drawer(made, new ItemStack(LineShots.C));
        rig.drainItems(made);
    }

    /**
     * @param in     the column of the pipe that connects the rows above the machines, and {@code out} below them
     * @param source where the first pipe takes from, or null when something else fills it
     * @return where the last row is
     */
    private int stage(MachineDefinition definition, List<BlockPos> machines, int z, int rows, int in, int out, @Nullable Direction source) {
        int end = z + (rows - 1) * ROW_DISTANCE;
        for (int at = z; at <= end; at++) {
            if (at == z && source != null) {
                rig.pipe(rig.at(in, 1, at), LineRig.ITEMS, source);
                rig.upgrade(rig.at(in, 1, at), source);
            } else {
                rig.pipe(rig.at(in, 1, at), LineRig.ITEMS);
            }
            rig.pipe(rig.at(out, -1, at), LineRig.ITEMS);
        }
        for (int row = 0; row < rows; row++) {
            for (int x = 0; x < PER_ROW; x++) {
                BlockPos pos = rig.at(x, 0, z + row * ROW_DISTANCE);
                rig.machine(pos, definition, true);
                machines.add(pos);
                rig.pipe(pos.above(), LineRig.ITEMS);
                rig.pipe(pos.below(), LineRig.ITEMS, Direction.UP);
            }
        }
        return end;
    }

    void cutPower(BlockPos machine) {
        rig.unpowered(machine);
        ((WorkableTieredMachine) MetaMachine.getMachine(rig.level, machine)).energyContainer.setEnergyStored(0);
    }

    List<BlockPos> machines() {
        return Stream.concat(macerators.stream(), compressors.stream()).toList();
    }
}
