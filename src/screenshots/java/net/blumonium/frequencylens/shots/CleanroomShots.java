package net.blumonium.frequencylens.shots;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMaintenanceMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.machines.GTMultiMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.mojang.logging.LogUtils;
import net.blumonium.frequencylens.client.multiblock.MachineReportScreen;
import net.blumonium.frequencylens.client.multiblock.StructureState;
import net.blumonium.frequencylens.multiblock.MultiblockInspector;
import net.blumonium.frequencylens.multiblock.Multiblocks;
import net.blumonium.frequencylens.multiblock.StructureReport;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Predicate;

/** Cleanrooms of every size: whole, broken, badly proportioned and dirty. */
final class CleanroomShots {
    private static final Logger LOG = LogUtils.getLogger();
    private static final int CASES = 150;

    private final ShotDirector director;
    private BlockPos controller;
    private Room room;

    CleanroomShots(ShotDirector director) {
        this.director = director;
    }

    /** Distances from the controller, which is in the ceiling, to the walls and the floor. */
    private record Room(BlockPos controller, int west, int east, int north, int south, int depth) {
        Map<BlockPos, BlockState> blocks() {
            Map<BlockPos, BlockState> blocks = new HashMap<>();
            for (int x = -west; x <= east; x++) {
                for (int z = -north; z <= south; z++) {
                    for (int y = 0; y <= depth; y++) {
                        boolean edge = isEdge(x, z);
                        if (edge || y == 0 || y == depth) {
                            boolean glass = edge && y > 1 && y < depth - 1 && (x + y + z & 1) == 0;
                            blocks.put(controller.offset(x, -y, z), y == 0 && !edge ? GTBlocks.FILTER_CASING.getDefaultState()
                                    : glass ? GTBlocks.CLEANROOM_GLASS.getDefaultState() : GTBlocks.PLASTCRETE.getDefaultState());
                        }
                    }
                }
            }
            blocks.put(controller, GTMultiMachines.CLEANROOM.defaultBlockState());
            blocks.put(controller.offset(-west, -1, 1), ShotDirector.facing(
                    GTMachines.ENERGY_INPUT_HATCH[1].defaultBlockState(), Direction.WEST));
            blocks.put(controller.offset(-west, -2, 1), ShotDirector.facing(
                    GTMachines.MAINTENANCE_HATCH.defaultBlockState(), Direction.WEST));
            BlockState door = Blocks.IRON_DOOR.defaultBlockState();
            blocks.put(controller.offset(-1, 1 - depth, -north), door);
            blocks.put(controller.offset(-1, 2 - depth, -north), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
            return blocks;
        }

        boolean isEdge(int x, int z) {
            return x == -west || x == east || z == -north || z == south;
        }

        boolean isFilter(BlockPos pos) {
            return pos.getY() == controller.getY() && !isEdge(pos.getX() - controller.getX(), pos.getZ() - controller.getZ());
        }

        void place(ServerLevel level, int flags) {
            blocks().forEach((pos, state) -> level.setBlock(pos, state, flags));
        }

        void clear(ServerLevel level) {
            for (BlockPos pos : BlockPos.betweenClosed(controller.offset(-west - 1, -depth - 1, -north - 1),
                    controller.offset(east + 1, 1, south + 1))) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(),
                        Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
            }
        }
    }

    void plan(MultiblockShots shots) {
        Minecraft mc = Minecraft.getInstance();
        director.step("cleanroom: compare with GregTech", 500, () -> MultiblockShots.server(level -> sweep(level, shots.base())));
        director.step("cleanroom: problems of its own", 500, () -> MultiblockShots.server(level -> special(level, shots.base())));

        director.step("cleanroom: build", 500, () -> MultiblockShots.server(level -> {
            controller = shots.base().offset(0, 46, 0);
            room = new Room(controller, 4, 4, 4, 4, 5);
            room.place(level, Block.UPDATE_ALL);
            // A gap in the row GregTech measures by, one next to it, a wall block of the wrong kind, and a machine that isn't allowed
            level.setBlock(controller.offset(0, 0, -4), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            level.setBlock(controller.offset(2, 0, -4), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            level.setBlock(controller.offset(-3, -3, -4), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
            level.setBlock(controller.offset(2, 0, -1), GTBlocks.PLASTCRETE.getDefaultState(), Block.UPDATE_ALL);
            MultiblockShots.machine(level, controller.offset(1, -4, -1), GTMachines.MUFFLER_HATCH[1], Direction.UP);
        }));
        director.step("cleanroom: hold the lens", 300, () -> mc.player.getInventory().selected = 3);
        director.step("cleanroom: stand on it", 1500, () -> director.teleport(controller.offset(0, 1, 2), 180.0F, 40.0F));
        director.step("cleanroom: click", 1500, () -> MultiblockShots.click(controller));
        director.step("cleanroom: step back", 500, () -> {
            mc.player.getAbilities().flying = true;
            director.teleport(controller.offset(-4, 3, -11), -22.0F, 28.0F);
        });
        director.check("an unfinished cleanroom is measured at the size it is being built to", 8000, () -> {
            StructureReport report = StructureState.visible();
            if (report == null) {
                return false;
            }
            Set<BlockPos> found = new HashSet<>();
            report.fixes().forEach(fix -> found.add(fix.pos()));
            return found.equals(Set.of(controller.offset(0, 0, -4), controller.offset(2, 0, -4), controller.offset(-3, -3, -4),
                    controller.offset(2, 0, -1), controller.offset(1, -4, -1)));
        });
        director.step("cleanroom: log it", 100, () -> LOG.info("[shots] cleanroom: {}", StructureState.visible() == null ? null
                : MultiblockShots.describe(StructureState.visible())));
        director.step("shot: cleanroom", 1500, () -> director.shot("41_multiblock_cleanroom.png"));
        director.step("cleanroom: finish it", 300, () -> MultiblockShots.server(level -> {
            level.setBlock(controller.offset(1, -4, -1), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            Map<BlockPos, BlockState> blocks = room.blocks();
            for (BlockPos pos : List.of(controller.offset(0, 0, -4), controller.offset(2, 0, -4), controller.offset(-3, -3, -4),
                    controller.offset(2, 0, -1))) {
                level.setBlock(pos, blocks.get(pos), Block.UPDATE_ALL);
            }
        }));
        director.check("the highlights go away once the cleanroom forms", 15000, () -> StructureState.visible() == null
                && director.actionBar().contains("formed"));
        director.step("cleanroom: stand on it", 500, () -> director.teleport(controller.offset(0, 1, 2), 180.0F, 40.0F));
        director.step("cleanroom: click it unpowered", 1500, () -> MultiblockShots.click(controller));
        director.check("a cleanroom without power says so", 5000, () -> mc.screen instanceof MachineReportScreen screen
                && screen.report().status().getString().startsWith("Not clean yet: 0%")
                && MultiblockShots.has(screen.report().problems(), "Not enough energy")
                && MultiblockShots.has(screen.report().problems(), "Needs maintenance"));
        director.step("cleanroom: log it", 100, () -> {
            if (mc.screen instanceof MachineReportScreen screen) {
                MultiblockShots.log(screen.report());
            }
        });
        director.step("shot: dirty cleanroom", 800, () -> director.shot("42_multiblock_cleanroom_dirty.png"));
        director.step("cleanroom: close", 200, () -> mc.setScreen(null));
        director.step("cleanroom: power and repair it", 300, () -> MultiblockShots.server(level -> {
            for (var part : ((IMultiController) MetaMachine.getMachine(level, controller)).getParts()) {
                if (part instanceof IMaintenanceMachine hatch) {
                    hatch.setMaintenanceProblems(IMaintenanceMachine.NO_PROBLEMS);
                } else if (part instanceof EnergyHatchPartMachine hatch) {
                    hatch.energyContainer.setEnergyStored(hatch.energyContainer.getEnergyCapacity());
                }
            }
        }));
        director.step("cleanroom: click it cleaning", 500, () -> MultiblockShots.click(controller));
        director.check("a cleanroom that is cleaning says how far it is", 5000, () -> mc.screen == null
                && director.actionBar().contains("still cleaning"));
        director.step("cleanroom: log it", 100, () -> LOG.info("[shots] cleanroom: '{}'", director.actionBar()));
        director.step("cleanroom: remove", 200, () -> MultiblockShots.server(room::clear));
    }

    // ---- against GregTech's own check -------------------------------------------------------------

    /**
     * Rooms of random sizes, some next to or on top of another room, whole and with random blocks broken: the lens
     * must name exactly the broken blocks, and call a room whole when GregTech does.
     */
    private void sweep(ServerLevel level, BlockPos base) {
        MultiblockInspector inspector = Multiblocks.inspector();
        ServerPlayer player = level.getServer().getPlayerList().getPlayers().get(0);
        Random random = new Random(11);
        List<String> failures = new ArrayList<>();
        Map<String, Integer> rejected = new HashMap<>();
        long slowest = 0;
        long total = 0;
        int whole = 0;
        for (int i = 0; i < CASES; i++) {
            int west = 2 + random.nextInt(6);
            int north = 2 + random.nextInt(6);
            int east = Math.max(2, Math.min(7, west + random.nextInt(3) - 1));
            int south = Math.max(2, Math.min(7, north + random.nextInt(3) - 1));
            Room room = new Room(new BlockPos(base.getX(), 250, base.getZ()), west, east, north, south, 4 + random.nextInt(11));
            Room other = i % 3 == 1 ? new Room(room.controller.offset(east + 4, 0, 0), 4, 4, 4, 4, 6)
                    : i % 3 == 2 ? new Room(room.controller.below(room.depth + 1), west, east, north, south, 5) : null;
            if (other != null) {
                other.place(level, Block.UPDATE_CLIENTS);
            }
            Map<BlockPos, BlockState> blocks = room.blocks();
            room.place(level, Block.UPDATE_CLIENTS);
            String size = "w" + west + " e" + east + " n" + north + " s" + south + " d" + room.depth + " #" + i;
            IMultiController machine = (IMultiController) MetaMachine.getMachine(level, room.controller);
            StructureReport report = inspector.inspectStructure(level, room.controller, player);
            boolean accepted = machine.checkPatternWithLock();
            boolean clean = report.total() == 0 && report.options().isEmpty() && report.notes().stream()
                    .allMatch(note -> note.getString().contains("Every block is right"));
            whole += accepted ? 1 : 0;
            if (accepted != clean) {
                failures.add(size + " accepted=" + accepted + " lens: " + MultiblockShots.describe(report));
            }
            if (!accepted) {
                rejected.merge((west - east) + "," + (north - south), 1, Integer::sum);
            }
            // Break some of it, more often than not in the rows that GregTech measures by.
            List<BlockPos> spots = new ArrayList<>(blocks.keySet());
            spots.remove(room.controller);
            spots.removeIf(pos -> blocks.get(pos).getBlock() instanceof DoorBlock || blocks.get(pos).hasBlockEntity()
                    || blocks.get(pos.above()) != null && blocks.get(pos.above()).getBlock() instanceof DoorBlock);
            spots.sort(null);
            Set<BlockPos> broken = new HashSet<>();
            int breaks = 1 + random.nextInt(8);
            for (int b = 0; b < breaks; b++) {
                BlockPos spot = b == 0 && i % 2 == 0 ? List.of(room.controller.west(west), room.controller.east(east),
                        room.controller.north(north), room.controller.south(south), room.controller.below(room.depth))
                        .get(random.nextInt(5)) : spots.get(random.nextInt(spots.size()));
                boolean filter = room.isFilter(spot);
                level.setBlock(spot, (filter && random.nextBoolean() ? GTBlocks.PLASTCRETE.get()
                        : random.nextBoolean() ? Blocks.AIR : Blocks.DIRT).defaultBlockState(), Block.UPDATE_CLIENTS);
                broken.add(spot);
            }
            long start = System.nanoTime();
            report = inspector.inspectStructure(level, room.controller, player);
            long micros = (System.nanoTime() - start) / 1000;
            slowest = Math.max(slowest, micros);
            total += micros;
            Set<BlockPos> found = new HashSet<>();
            report.fixes().forEach(fix -> found.add(fix.pos()));
            if (!found.equals(broken)) {
                failures.add(size + " broke " + broken.stream().map(pos -> pos.subtract(room.controller).toShortString()).toList()
                        + " lens: " + MultiblockShots.describe(report));
            }
            room.clear(level);
            if (other != null) {
                other.clear(level);
            }
        }
        failures.stream().limit(12).forEach(failure -> LOG.info("[shots] cleanroom mismatch: {}", failure));
        LOG.info("[shots] cleanroom sweep: {} rooms, GregTech accepts {} whole; rejected by lopsidedness {}; checks take {} us, at most {} us; "
                + "{} mismatches", CASES, whole, rejected, total / CASES, slowest, failures.size());
        director.verify("the lens agrees with GregTech on " + CASES + " cleanrooms and names exactly the broken blocks",
                failures.isEmpty());
    }

    /** Rooms GregTech rejects for something other than a missing block. */
    private void special(ServerLevel level, BlockPos base) {
        BlockPos at = new BlockPos(base.getX(), 250, base.getZ());
        special(level, "off centre", new Room(at, 5, 2, 3, 3, 5), Map.of(),
                report -> report.total() == 0 && note(report, "5 blocks from the west wall and 2 from the east wall"));
        special(level, "too wide", new Room(at, 8, 8, 3, 3, 5), Map.of(),
                report -> report.total() == 0 && note(report, "Too wide: 17 blocks from west to east, and at most 15"));
        special(level, "too high", new Room(at, 3, 3, 3, 3, 16), Map.of(),
                report -> report.total() == 0 && note(report, "Too high: 17 blocks, and at most 15"));
        special(level, "too low", new Room(at, 3, 3, 3, 3, 3), Map.of(),
                report -> note(report, "Too low: 4 blocks high, and it needs at least 5"));
        special(level, "a false floor", new Room(at, 3, 3, 3, 3, 8), Map.of(new BlockPos(0, -5, 0), GTBlocks.PLASTCRETE.getDefaultState()),
                report -> report.total() == 1 && report.fixes().get(0).pos().equals(at.below(5))
                        && report.reason(report.fixes().get(0)).getString().contains("takes this for the floor"));
        special(level, "a banned machine", new Room(at, 3, 3, 3, 3, 6),
                Map.of(new BlockPos(1, -5, 1), GTMachines.COMBUSTION[1].defaultBlockState()),
                report -> report.total() == 1 && report.fixes().get(0).pos().equals(at.offset(1, -5, 1))
                        && report.reason(report.fixes().get(0)).getString().contains("isn't allowed inside"));
        special(level, "mixed filters", new Room(at, 3, 3, 3, 3, 6),
                Map.of(new BlockPos(1, 0, 1), GTBlocks.FILTER_CASING_STERILE.getDefaultState()),
                report -> report.total() == 1 && report.fixes().get(0).pos().equals(at.offset(1, 0, 1)));
        special(level, "no energy hatch", new Room(at, 3, 3, 3, 3, 6), Map.of(new BlockPos(-3, -1, 1), GTBlocks.PLASTCRETE.getDefaultState()),
                report -> report.total() == 0 && note(report, "Needs at least 1 \u00d7 Energy Hatch"));
        Map<BlockPos, BlockState> doors = new HashMap<>();
        for (int x : new int[] {-2, 0, 1, 2}) {
            doors.put(new BlockPos(x, -5, -3), Blocks.IRON_DOOR.defaultBlockState());
            doors.put(new BlockPos(x, -4, -3), Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        }
        special(level, "too many doors", new Room(at, 3, 3, 3, 3, 6), doors,
                report -> report.total() == 2 && report.reasons().get(0).getString().equals("Too many: at most 4 \u00d7 Iron Door"));
        special(level, "no walls yet", new Room(at, 5, 5, 4, 4, 7), walls(new Room(at, 5, 5, 4, 4, 7)),
                report -> report.fixes().stream().allMatch(fix -> fix.kind() == StructureReport.Kind.MISSING));
    }

    /** Air for every wall block, by its place relative to the controller. */
    private static Map<BlockPos, BlockState> walls(Room room) {
        Map<BlockPos, BlockState> air = new HashMap<>();
        for (BlockPos pos : room.blocks().keySet()) {
            int y = pos.getY() - room.controller.getY();
            if (y < 0 && y > -room.depth) {
                air.put(pos.subtract(room.controller), Blocks.AIR.defaultBlockState());
            }
        }
        return air;
    }

    private void special(ServerLevel level, String name, Room room, Map<BlockPos, BlockState> changes,
                         Predicate<StructureReport> expected) {
        room.place(level, Block.UPDATE_CLIENTS);
        changes.forEach((offset, state) -> level.setBlock(room.controller.offset(offset), state, Block.UPDATE_CLIENTS));
        IMultiController machine = (IMultiController) MetaMachine.getMachine(level, room.controller);
        boolean accepted = machine.checkPatternWithLock();
        StructureReport report = Multiblocks.inspector().inspectStructure(level, room.controller,
                level.getServer().getPlayerList().getPlayers().get(0));
        LOG.info("[shots] cleanroom, {}: accepted={} {}", name, accepted, MultiblockShots.describe(report));
        director.verify("a cleanroom with this wrong is explained: " + name, !accepted && expected.test(report));
        changes.keySet().forEach(offset -> level.setBlock(room.controller.offset(offset), Blocks.AIR.defaultBlockState(),
                Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS));
        room.clear(level);
    }

    private static boolean note(StructureReport report, String text) {
        return report.notes().stream().anyMatch(note -> note.getString().contains(text));
    }
}
