package net.blumonium.frequencylens.shots;

import com.buuz135.functionalstorage.block.tile.DrawerTile;
import com.buuz135.functionalstorage.block.tile.EnderDrawerTile;
import com.buuz135.functionalstorage.block.tile.FluidDrawerTile;
import com.gregtechceu.gtceu.api.blockentity.PipeBlockEntity;
import com.gregtechceu.gtceu.api.capability.ICoverable;
import com.gregtechceu.gtceu.api.capability.forge.GTCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.cover.CoverBehavior;
import com.gregtechceu.gtceu.api.cover.CoverDefinition;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.TieredEnergyMachine;
import com.gregtechceu.gtceu.api.machine.feature.IAutoOutputFluid;
import com.gregtechceu.gtceu.api.machine.feature.IAutoOutputItem;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMaintenanceMachine;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.cover.ConveyorCover;
import com.gregtechceu.gtceu.common.cover.PumpCover;
import com.gregtechceu.gtceu.common.data.GTCovers;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterialBlocks;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.mojang.logging.LogUtils;
import de.maxhenkel.pipez.blocks.PipeBlock;
import de.maxhenkel.pipez.blocks.tileentity.PipeTileEntity;
import de.maxhenkel.pipez.blocks.tileentity.UpgradeTileEntity;
import net.blumonium.frequencylens.line.LineNode;
import net.blumonium.frequencylens.line.LineReport;
import net.blumonium.frequencylens.line.LineWatch;
import net.blumonium.frequencylens.line.Stuff;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Clearable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.items.ItemHandlerHelper;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import java.util.function.Function;
import java.util.function.IntSupplier;

/** Builds a production line out of machines, storages and pipes, keeps it going, and takes it away again. */
final class LineRig {
    private static final Logger LOG = LogUtils.getLogger();
    static final String ITEMS = "item_pipe";
    static final String FLUIDS = "fluid_pipe";

    final ServerLevel level;
    private final BlockPos origin;
    private final Set<BlockPos> placed = new LinkedHashSet<>();
    /** What needs everything to be in place. */
    private final List<Runnable> last = new ArrayList<>();
    private final List<Runnable> each = new ArrayList<>();
    private final Set<BlockPos> powered = new LinkedHashSet<>();
    /** Filled or emptied by hand, so the pipes' counts can't add up. */
    private final Set<BlockPos> fed = new HashSet<>();
    /** Those not drained any more. */
    private final Set<BlockPos> drained = new HashSet<>();
    private int ticks;
    private int networks;
    private final List<Runnable> connections = new ArrayList<>();
    /** Places where pipes have to start, so no other pipe may pass there. */
    private final Set<BlockPos> reserved = new HashSet<>();

    LineRig(ServerLevel level, BlockPos origin) {
        this.level = level;
        this.origin = origin;
    }

    BlockPos at(int x, int y, int z) {
        return origin.offset(x, y, z);
    }

    ServerPlayer player() {
        return level.getServer().getPlayerList().getPlayers().get(0);
    }

    void set(BlockPos pos, BlockState state) {
        level.setBlock(pos, state, Block.UPDATE_ALL);
        placed.add(pos);
    }

    void last(Runnable action) {
        last.add(action);
    }

    /** Every so many ticks. */
    void every(int interval, Runnable action) {
        each.add(() -> {
            if (ticks % interval == 0) {
                action.run();
            }
        });
    }

    void finish() {
        last.forEach(Runnable::run);
    }

    /** Called at the start of every tick. */
    void tick() {
        ticks++;
        for (BlockPos pos : powered) {
            MetaMachine machine = MetaMachine.getMachine(level, pos);
            if (machine instanceof TieredEnergyMachine single) {
                single.energyContainer.setEnergyStored(single.energyContainer.getEnergyCapacity());
            } else if (machine instanceof EnergyHatchPartMachine hatch) {
                hatch.energyContainer.setEnergyStored(hatch.energyContainer.getEnergyCapacity());
            }
        }
        each.forEach(Runnable::run);
    }

    void remove() {
        // Or everything in the chests would lie around.
        placed.forEach(pos -> Clearable.tryClear(level.getBlockEntity(pos)));
        placed.forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS));
    }

    // ---- storages --------------------------------------------------------------------------------

    static Block block(String mod, String id) {
        Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(mod, id));
        if (block == null || block == Blocks.AIR) {
            throw new IllegalStateException("No block " + mod + ":" + id);
        }
        return block;
    }

    void chest(BlockPos pos, @Nullable ItemStack everySlot) {
        set(pos, Blocks.CHEST.defaultBlockState());
        for (int slot = 0; everySlot != null && slot < 27; slot++) {
            ((ChestBlockEntity) level.getBlockEntity(pos)).setItem(slot, everySlot.copyWithCount(64));
        }
    }

    /** A drawer that takes nothing else than these: up to four kinds. */
    void drawer(BlockPos pos, ItemStack... stacks) {
        String size = stacks.length == 1 ? "oak_1" : stacks.length == 2 ? "oak_2" : "oak_4";
        set(pos, ShotDirector.facing(block("functionalstorage", size).defaultBlockState(), Direction.NORTH));
        var tile = (DrawerTile) level.getBlockEntity(pos);
        for (int slot = 0; slot < stacks.length; slot++) {
            tile.getHandler().insertItem(slot, stacks[slot], false);
        }
        tile.setLocked(true);
    }

    void fluidDrawer(BlockPos pos, FluidStack fluid) {
        set(pos, ShotDirector.facing(block("functionalstorage", "fluid_1").defaultBlockState(), Direction.NORTH));
        var tile = (FluidDrawerTile) level.getBlockEntity(pos);
        tile.getFluidHandler().fill(fluid, FluidAction.EXECUTE);
        tile.setLocked(true);
    }

    void enderDrawer(BlockPos pos, @Nullable String frequency) {
        set(pos, ShotDirector.facing(block("functionalstorage", "ender_drawer").defaultBlockState(), Direction.NORTH));
        if (frequency != null) {
            ((EnderDrawerTile) level.getBlockEntity(pos)).setFrequency(frequency);
        }
    }

    /** Keeps a storage as full as it gets. */
    void refill(BlockPos pos, ItemStack stack) {
        fed.add(pos);
        every(10, () -> insert(pos, stack));
    }

    /** Keeps a tank from getting below a level. */
    void refill(BlockPos pos, FluidStack fluid, IntSupplier level) {
        fed.add(pos);
        every(5, () -> {
            if (this.level.getBlockEntity(pos).getCapability(ForgeCapabilities.FLUID_HANDLER)
                    .map(tank -> tank.getFluidInTank(0).getAmount() < level.getAsInt()).orElse(false)) {
                insert(pos, fluid);
            }
        });
    }

    /** Takes away what a storage gets, as if something else used it. */
    void drain(BlockPos pos) {
        fed.add(pos);
        every(20, () -> level.getBlockEntity(pos).getCapability(ForgeCapabilities.FLUID_HANDLER).ifPresent(tank -> {
            if (!drained.contains(pos)) {
                tank.drain(Math.max(0, tank.getFluidInTank(0).getAmount() - 1000), FluidAction.EXECUTE);
            }
        }));
    }

    /** Takes away everything a storage gets, and adds it to a tally. */
    void collect(BlockPos pos, Map<Item, Long> collected) {
        fed.add(pos);
        every(20, () -> level.getBlockEntity(pos).getCapability(ForgeCapabilities.ITEM_HANDLER).ifPresent(items -> {
            for (int slot = 0; slot < items.getSlots(); slot++) {
                Item item = items.getStackInSlot(slot).getItem();
                int taken;
                do {
                    taken = items.extractItem(slot, 64, false).getCount();
                    if (taken > 0) {
                        collected.merge(item, (long) taken, Long::sum);
                    }
                } while (taken > 0);
            }
        }));
    }

    /** The same for items. */
    void drainItems(BlockPos pos) {
        fed.add(pos);
        every(20, () -> level.getBlockEntity(pos).getCapability(ForgeCapabilities.ITEM_HANDLER).ifPresent(items -> {
            while (items.getStackInSlot(0).getCount() > 1 && !items.extractItem(0, Math.min(64, items.getStackInSlot(0).getCount() - 1), false).isEmpty()) {
                // Until one is left.
            }
        }));
    }

    /** From now on that something else doesn't. */
    void stopDraining(BlockPos pos) {
        drained.add(pos);
    }

    void drainAgain(BlockPos pos) {
        drained.remove(pos);
    }

    void insert(BlockPos pos, ItemStack stack) {
        fed.add(pos);
        level.getBlockEntity(pos).getCapability(ForgeCapabilities.ITEM_HANDLER)
                .ifPresent(items -> ItemHandlerHelper.insertItem(items, stack.copy(), false));
    }

    void insert(BlockPos pos, FluidStack fluid) {
        fed.add(pos);
        level.getBlockEntity(pos).getCapability(ForgeCapabilities.FLUID_HANDLER).ifPresent(tank -> tank.fill(fluid.copy(), FluidAction.EXECUTE));
    }

    // ---- machines --------------------------------------------------------------------------------

    void machine(BlockPos pos, MachineDefinition definition, boolean power) {
        machine(pos, definition, power, Direction.NORTH);
    }

    void machine(BlockPos pos, MachineDefinition definition, boolean power, Direction front) {
        MultiblockShots.machine(level, pos, definition, front);
        placed.add(pos);
        if (power) {
            powered.add(pos);
        }
    }

    void unpowered(BlockPos pos) {
        powered.remove(pos);
    }

    /** Lets a machine or storage push out by itself. */
    void push(BlockPos pos, Direction side, boolean fluid) {
        last(() -> {
            if (fluid) {
                IAutoOutputFluid machine = (IAutoOutputFluid) MetaMachine.getMachine(level, pos);
                machine.setOutputFacingFluids(side);
                machine.setAutoOutputFluids(true);
            } else {
                IAutoOutputItem machine = (IAutoOutputItem) MetaMachine.getMachine(level, pos);
                machine.setOutputFacingItems(side);
                machine.setAutoOutputItems(true);
            }
        });
    }

    CoverBehavior cover(BlockPos pos, Direction side, CoverDefinition definition, ItemStack item) {
        ICoverable coverable = level.getBlockEntity(pos).getCapability(GTCapability.CAPABILITY_COVERABLE).resolve().orElseThrow();
        if (!coverable.placeCoverOnSide(side, item, definition, player())) {
            throw new IllegalStateException("No room for a cover at " + pos + " " + side);
        }
        return coverable.getCoverAtSide(side);
    }

    /** What a cover does on the block it is on: OUT is away from it. */
    void conveyor(BlockPos pos, Direction side, IO io) {
        last(() -> ((ConveyorCover) cover(pos, side, GTCovers.CONVEYORS[1], GTItems.CONVEYOR_MODULE_LV.asStack())).setIo(io));
    }

    void pump(BlockPos pos, Direction side, IO io) {
        last(() -> ((PumpCover) cover(pos, side, GTCovers.PUMPS[1], GTItems.ELECTRIC_PUMP_LV.asStack())).setIo(io));
    }

    /**
     * A multiblock as in GregTech's preview.
     *
     * @param corner  the lowest north-west one
     * @param voltage of the energy hatches
     * @param replace puts another block in the place of one of the preview, or null to keep it
     */
    LineMultiblock multiblock(BlockPos corner, String id, int voltage, Function<MetaMachine, MachineDefinition> replace) {
        return multiblock(corner, id, 0, voltage, replace);
    }

    /** @param size which of the previews: the first is the smallest */
    LineMultiblock multiblock(BlockPos corner, String id, int size, int voltage, Function<MetaMachine, MachineDefinition> replace) {
        MultiblockMachineDefinition definition = (MultiblockMachineDefinition) GTRegistries.MACHINES.get(new ResourceLocation("gtceu", id));
        BlockState[][][] shape = MultiblockShots.states(definition.getMatchingShapes().get(size));
        BlockPos controller = null;
        for (int x = 0; x < shape.length; x++) {
            for (int y = 0; y < shape[x].length; y++) {
                for (int z = 0; z < shape[x][y].length; z++) {
                    BlockState state = shape[x][y][z];
                    if (state == null || state.isAir()) {
                        continue;
                    }
                    BlockPos pos = corner.offset(x, y, z);
                    set(pos, state);
                    if (state.is(definition.getBlock())) {
                        controller = pos;
                    }
                    MetaMachine part = MetaMachine.getMachine(level, pos);
                    if (part == null) {
                        continue;
                    }
                    MachineDefinition with = part instanceof EnergyHatchPartMachine ? GTMachines.ENERGY_INPUT_HATCH[voltage] : replace.apply(part);
                    if (with != null) {
                        MultiblockShots.machine(level, pos, with, part.getFrontFacing());
                    }
                    if (part instanceof IMaintenanceMachine hatch) {
                        hatch.setMaintenanceProblems(IMaintenanceMachine.NO_PROBLEMS);
                    } else if (part instanceof EnergyHatchPartMachine) {
                        powered.add(pos);
                    }
                }
            }
        }
        return new LineMultiblock(level, controller);
    }

    /** Puts a part next to or above the controller, where the preview has just a casing. */
    void addPart(LineMultiblock multiblock, MachineDefinition part) {
        BlockPos controller = multiblock.controller;
        for (BlockPos pos : List.of(controller.west(), controller.east(), controller.above(), controller.above().west(), controller.above().east())) {
            if (MetaMachine.getMachine(level, pos) == null && !level.isEmptyBlock(pos)) {
                machine(pos, part, false);
                if (MetaMachine.getMachine(level, pos) instanceof EnergyHatchPartMachine) {
                    powered.add(pos);
                }
                return;
            }
        }
        throw new IllegalStateException("No casing is left at " + controller);
    }

    // ---- pipes -----------------------------------------------------------------------------------

    /** One of Pipez' pipes that connects to whatever is next to it. */
    void pipe(BlockPos pos, String kind, Direction... extracting) {
        PipeBlock pipe = (PipeBlock) block("pipez", kind);
        set(pos, pipe.defaultBlockState());
        last(() -> {
            level.setBlock(pos, Block.updateFromNeighbourShapes(level.getBlockState(pos), level, pos), Block.UPDATE_ALL);
            for (Direction side : extracting) {
                pipe.setExtracting(level, pos, side, true);
            }
        });
    }

    /** The sides of a block that a pipe takes something out of. */
    List<Direction> extracting(BlockPos pos) {
        return Stream.of(Direction.values()).filter(side -> level.getBlockEntity(pos.relative(side)) instanceof PipeTileEntity pipe
                && pipe.isExtracting(side.getOpposite())).toList();
    }

    void extract(BlockPos pos, List<Direction> sides) {
        sides.forEach(side -> ((PipeBlock) level.getBlockState(pos.relative(side)).getBlock()).setExtracting(level, pos.relative(side),
                side.getOpposite(), true));
    }

    /** Pipes remember what they are connected to until something next to them changes. */
    void refreshPipes(BlockPos beside) {
        for (Direction side : Direction.values()) {
            if (level.getBlockState(beside.relative(side)).getBlock() instanceof PipeBlock) {
                PipeTileEntity.markPipesDirty(level, beside.relative(side));
            }
        }
    }

    /** The fastest upgrade, on the side of a pipe that takes something out. */
    void upgrade(BlockPos pipe, Direction side) {
        last(() -> upgradeNow(pipe, side));
    }

    void upgradeNow(BlockPos pipe, Direction side) {
        ((UpgradeTileEntity) level.getBlockEntity(pipe)).setUpgradeItem(side,
                new ItemStack(ForgeRegistries.ITEMS.getValue(new ResourceLocation("pipez", "ultimate_upgrade"))));
    }

    void gtPipe(BlockPos pos, boolean fluid, Direction... sides) {
        set(pos, fluid ? GTMaterialBlocks.FLUID_PIPE_BLOCKS.get(TagPrefix.pipeNormalFluid, GTMaterials.Steel).getDefaultState()
                : GTMaterialBlocks.ITEM_PIPE_BLOCKS.get(TagPrefix.pipeNormalItem, GTMaterials.Cobalt).getDefaultState());
        last(() -> {
            for (Direction side : sides) {
                ((PipeBlockEntity<?, ?>) level.getBlockEntity(pos)).setConnection(side, true, false);
            }
        });
    }

    /**
     * Connects blocks with a pipe of their own, laid through free space. The sides where it passes something else are
     * closed, as a player would do with a wrench.
     */
    void connect(String kind, List<Face> from, List<Face> to) {
        connections.add(() -> lay(kind, from, to));
        Stream.concat(from.stream(), to.stream()).forEach(face -> reserved.add(face.next()));
    }

    /** Lays the pipes of all connections, once all the blocks they have to go around are there. */
    void layPipes() {
        connections.forEach(Runnable::run);
        connections.clear();
    }

    private void lay(String kind, List<Face> from, List<Face> to) {
        networks++;
        Set<BlockPos> laid = new LinkedHashSet<>();
        Map<BlockPos, Set<Direction>> open = new HashMap<>();
        List<Face> all = new ArrayList<>(from);
        all.addAll(to);
        for (Face face : all) {
            BlockPos target = face.next();
            if (laid.isEmpty()) {
                laid.add(target);
            } else if (!laid.contains(target)) {
                if (!level.isEmptyBlock(target)) {
                    throw new IllegalStateException("No room for a pipe at the " + face.side + " of " + level.getBlockState(face.pos)
                            + " at " + face.pos.subtract(origin) + ", as there is " + level.getBlockState(target));
                }
                List<BlockPos> path = PipeRouter.path(laid, target, pos -> level.isEmptyBlock(pos) && !reserved.contains(pos));
                for (int i = 1; i < path.size(); i++) {
                    Direction ahead = PipeRouter.direction(path.get(i - 1), path.get(i));
                    open.computeIfAbsent(path.get(i - 1), key -> EnumSet.noneOf(Direction.class)).add(ahead);
                    open.computeIfAbsent(path.get(i), key -> EnumSet.noneOf(Direction.class)).add(ahead.getOpposite());
                }
                laid.addAll(path);
            }
            open.computeIfAbsent(target, key -> EnumSet.noneOf(Direction.class)).add(face.side.getOpposite());
            // Right away, so the next path goes around it.
            laid.forEach(pos -> set(pos, block("pipez", kind).defaultBlockState()));
        }
        PipeBlock pipe = (PipeBlock) block("pipez", kind);
        last(() -> {
            for (BlockPos pos : laid) {
                for (Direction side : Direction.values()) {
                    if (!open.getOrDefault(pos, Set.of()).contains(side)) {
                        pipe.setDisconnected(level, pos, side, true);
                    }
                }
            }
            for (BlockPos pos : laid) {
                level.setBlock(pos, Block.updateFromNeighbourShapes(level.getBlockState(pos), level, pos), Block.UPDATE_ALL);
            }
            from.forEach(face -> pipe.setExtracting(level, face.pos.relative(face.side), face.side.getOpposite(), true));
        });
    }

    /** A side of a block that a pipe is to reach. */
    record Face(BlockPos pos, Direction side) {
        /** Where the pipe has to start. */
        BlockPos next() {
            return pos.relative(side);
        }
    }

    /** How many separate networks of pipes there are. */
    int pipes() {
        return networks;
    }

    // ---- checking --------------------------------------------------------------------------------

    /** What the lens counted has to match what really changed in each storage. */
    List<String> mismatches(LineWatch watch) {
        List<String> found = new ArrayList<>();
        for (LineNode node : watch.line().nodes.values()) {
            if (node.buffer == null || fed.contains(node.pos())) {
                continue;
            }
            for (Stuff stuff : node.buffer.kinds()) {
                long counted = node.in.of(stuff::equals) - node.out.of(stuff::equals);
                long changed = node.buffer.change(stuff::equals);
                if (counted != changed) {
                    found.add(node.name.getString() + " at " + node.pos().toShortString() + ": " + stuff.name().getString() + " changed by "
                            + changed + ", counted " + counted);
                }
            }
        }
        return found;
    }

    static void log(String name, @Nullable LineReport report) {
        if (report == null) {
            LOG.info("[shots] line: {} has no report", name);
            return;
        }
        LOG.info("[shots] line: {} / {}", name, report.size().getString());
        report.findings().forEach(finding -> LOG.info("[shots]   {}",
                finding.steps().stream().map(step -> step.text().getString()).toList()));
        report.sections().forEach(section -> section.rows().forEach(row -> LOG.info("[shots]     {}: {} | {} | {} ({})",
                section.title().getString(), row.name().getString(), row.value().getString(), row.detail().getString(), row.state())));
        report.notes().forEach(note -> LOG.info("[shots]   note: {}", note.getString()));
    }

    static String text(LineReport report) {
        return String.join("\n", report.findings().stream().flatMap(finding -> finding.steps().stream())
                .map(step -> step.text().getString()).toList());
    }
}
