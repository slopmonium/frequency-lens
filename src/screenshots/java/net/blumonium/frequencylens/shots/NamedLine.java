package net.blumonium.frequencylens.shots;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import net.blumonium.frequencylens.shots.LineRig.Face;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;

/** A production line whose machines and storages have names, with short ways to add and connect them. */
abstract class NamedLine {
    final LineRig rig;
    /** Everything that has a name, by its name. */
    final Map<String, BlockPos> places = new HashMap<>();
    final Map<String, BlockPos> machines = new LinkedHashMap<>();
    final List<LineMultiblock> multiblocks = new ArrayList<>();
    /** Not to the top, as what is left over has to go back in. */
    static final int TANK_LEVEL = 4_000_000;

    /** Those that are kept at another level. */
    final Map<String, Integer> tankLevels = new HashMap<>();
    private final Map<BlockPos, Integer> facesUsed = new HashMap<>();

    NamedLine(LineRig rig) {
        this.rig = rig;
    }

    BlockPos place(String name, int x, int z) {
        BlockPos pos = rig.at(x, 0, z);
        places.put(name, pos);
        return pos;
    }

    BlockPos machine(String name, int x, int z, MachineDefinition definition) {
        BlockPos pos = place(name, x, z);
        rig.machine(pos, definition, true);
        machines.put(name, pos);
        return pos;
    }

    /** @param replace puts another block in the place of one of the preview, or null to keep it */
    LineMultiblock multiblock(String name, int x, int z, String id, int voltage, Function<MetaMachine, MachineDefinition> replace) {
        LineMultiblock multiblock = rig.multiblock(rig.at(x, -1, z), id, voltage, replace);
        places.put(name, multiblock.controller);
        machines.put(name, multiblock.controller);
        multiblocks.add(multiblock);
        return multiblock;
    }

    /** Takes a machine away and puts another in its place. The pipes forget that they took something out of it. */
    void replace(String name, MachineDefinition definition) {
        BlockPos pos = places.get(name);
        List<Direction> emptied = rig.extracting(pos);
        rig.level.removeBlock(pos, false);
        MultiblockShots.machine(rig.level, pos, definition, Direction.NORTH);
        rig.extract(pos, emptied);
        rig.refreshPipes(pos);
    }

    /** Puts a better energy hatch in the place of the one a multiblock has. */
    void upgradeEnergy(String name, int voltage) {
        BlockPos controller = places.get(name);
        for (BlockPos pos : BlockPos.betweenClosed(controller.offset(-6, -6, -6), controller.offset(6, 6, 6))) {
            if (MetaMachine.getMachine(rig.level, pos) instanceof EnergyHatchPartMachine hatch && hatch.getControllers().stream()
                    .anyMatch(other -> other.self().getPos().equals(controller))) {
                MultiblockShots.machine(rig.level, pos.immutable(), GTMachines.ENERGY_INPUT_HATCH[voltage], hatch.getFrontFacing());
            }
        }
    }

    BlockPos tank(String name, int x, int z, Material fluid) {
        BlockPos pos = place(name, x, z);
        rig.machine(pos, GTMachines.SUPER_TANK[GTValues.HV], false);
        rig.refill(pos, fluid.getFluid(1_000_000), () -> tankLevels.getOrDefault(name, TANK_LEVEL));
        return pos;
    }

    BlockPos drawer(String name, int x, int z, Material dust) {
        BlockPos pos = place(name, x, z);
        rig.drawer(pos, ChemicalHelper.get(TagPrefix.dust, dust, 1));
        return pos;
    }

    BlockPos metal(String name, int x, int z, Material dust) {
        return drawer(name, x, z, dust);
    }

    /** @param used by something outside of the line, so it never gets full */
    BlockPos fluidDrawer(String name, int x, int z, Material fluid, boolean used) {
        BlockPos pos = place(name, x, z);
        rig.fluidDrawer(pos, fluid.getFluid(1));
        if (used) {
            rig.drain(pos);
        }
        return pos;
    }

    void items(List<Face> from, List<Face> to) {
        rig.connect(LineRig.ITEMS, from, to);
    }

    void fluids(List<Face> from, List<Face> to) {
        rig.connect(LineRig.FLUIDS, from, to);
    }

    /** The next side that has no pipe yet. Machines have their front in the north. */
    Face side(BlockPos pos) {
        Direction[] order = {Direction.WEST, Direction.EAST, Direction.SOUTH, Direction.UP, Direction.DOWN};
        int used = facesUsed.merge(pos, 1, Integer::sum) - 1;
        if (used >= order.length) {
            throw new IllegalStateException("No side is left at " + pos);
        }
        return new Face(pos, order[used]);
    }

    static Face top(BlockPos pos) {
        return new Face(pos, Direction.UP);
    }

    static Face bottom(BlockPos pos) {
        return new Face(pos, Direction.DOWN);
    }

    static Face east(BlockPos pos) {
        return new Face(pos, Direction.EAST);
    }

    static Face south(BlockPos pos) {
        return new Face(pos, Direction.SOUTH);
    }

    static <T> List<T> concat(List<T> first, List<T> second) {
        return Stream.concat(first.stream(), second.stream()).toList();
    }
}
