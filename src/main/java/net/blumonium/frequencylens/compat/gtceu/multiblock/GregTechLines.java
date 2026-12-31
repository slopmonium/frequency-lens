package net.blumonium.frequencylens.compat.gtceu.multiblock;

import com.gregtechceu.gtceu.api.blockentity.PipeBlockEntity;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.cover.CoverBehavior;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.IAutoOutputFluid;
import com.gregtechceu.gtceu.api.machine.feature.IAutoOutputItem;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.multiblock.part.TieredIOPartMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeHandlerList;
import com.gregtechceu.gtceu.common.blockentity.FluidPipeBlockEntity;
import com.gregtechceu.gtceu.common.blockentity.ItemPipeBlockEntity;
import com.gregtechceu.gtceu.common.cover.ConveyorCover;
import com.gregtechceu.gtceu.common.cover.PumpCover;
import com.gregtechceu.gtceu.common.cover.ender.AbstractEnderLinkCover;
import com.gregtechceu.gtceu.common.cover.ender.EnderFluidLinkCover;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.MultiblockTankMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.DualHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.owner.MachineOwner;
import com.gregtechceu.gtceu.common.machine.storage.BufferMachine;
import com.gregtechceu.gtceu.common.machine.storage.CrateMachine;
import com.gregtechceu.gtceu.common.machine.storage.DrumMachine;
import com.gregtechceu.gtceu.common.machine.storage.QuantumChestMachine;
import com.gregtechceu.gtceu.common.machine.storage.QuantumTankMachine;
import net.blumonium.frequencylens.compat.gtceu.GtceuEnderLinks;
import net.blumonium.frequencylens.line.LineNode;
import net.blumonium.frequencylens.line.LineProvider.Mover;
import net.blumonium.frequencylens.line.LineProvider.Outlet;
import net.blumonium.frequencylens.line.LineProvider.PipeEnd;
import net.blumonium.frequencylens.line.LineProvider.PipeOutlet;
import net.blumonium.frequencylens.line.LineProvider.Pipes;
import net.blumonium.frequencylens.line.LineProvider;
import net.blumonium.frequencylens.line.StorageLines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** GregTech's machines, multiblocks, storages, item and fluid pipes, and covers. */
public final class GregTechLines implements LineProvider {
    /** So a mistake in a huge network can't hold up the server. */
    private static final int MAX_PIPES = 8192;

    private final RecipeCheck recipes;
    private final RecipeUses uses = new RecipeUses();

    private GregTechLines(RecipeCheck recipes) {
        this.recipes = recipes;
    }

    public static LineProvider create() throws ReflectiveOperationException {
        return new GregTechLines(new RecipeCheck());
    }

    @Nullable
    private static MetaMachine machine(@Nullable BlockEntity block) {
        return block instanceof IMachineBlockEntity holder ? holder.getMetaMachine() : null;
    }

    private static boolean isPipe(@Nullable BlockEntity block) {
        return block instanceof ItemPipeBlockEntity || block instanceof FluidPipeBlockEntity;
    }

    @Override
    public boolean isStart(BlockState state, @Nullable BlockEntity block) {
        return isPipe(block) || machine(block) != null;
    }

    // ---- pipes -----------------------------------------------------------------------------------

    @Override
    @Nullable
    public Pipes pipes(ServerLevel level, BlockPos pos, BlockState state, @Nullable BlockEntity block) {
        if (!isPipe(block)) {
            return null;
        }
        boolean fluid = block instanceof FluidPipeBlockEntity;
        Set<BlockPos> found = new LinkedHashSet<>();
        List<PipeEnd> ends = new ArrayList<>();
        List<BlockPos> open = new ArrayList<>();
        List<PipeOutlet> outlets = new ArrayList<>();
        List<BlockPos> gaps = new ArrayList<>();
        Deque<BlockPos> toVisit = new ArrayDeque<>();
        found.add(pos);
        toVisit.add(pos);
        while (!toVisit.isEmpty()) {
            BlockPos at = toVisit.poll();
            PipeBlockEntity<?, ?> pipe = (PipeBlockEntity<?, ?>) level.getBlockEntity(at);
            for (Direction side : Direction.values()) {
                CoverBehavior cover = pipe.getCoverContainer().getCoverAtSide(side);
                if (GtceuEnderLinks.isItemOrFluidLink(cover)) {
                    outlets.add(new PipeOutlet(at, link(at, cover)));
                }
                if (!pipe.isConnected(side)) {
                    continue;
                }
                BlockPos next = at.relative(side);
                if (!level.isLoaded(next)) {
                    gaps.add(next);
                    continue;
                }
                BlockEntity neighbour = level.getBlockEntity(next);
                if (neighbour != null && neighbour.getClass() == block.getClass()) {
                    if (((PipeBlockEntity<?, ?>) neighbour).isConnected(side.getOpposite()) && found.size() < MAX_PIPES
                            && found.add(next)) {
                        toVisit.add(next);
                    }
                    continue;
                }
                open.add(next);
                if (neighbour != null && LineProvider.connects(neighbour, side.getOpposite(), fluid)) {
                    ends.add(end(level, at, side, cover, neighbour, fluid));
                }
            }
        }
        ItemStack icon = new ItemStack(state.getBlock());
        return new Pipes(icon, icon.getHoverName(), found, ends, open, outlets, gaps);
    }

    /** These pipes only take what is pushed into them, so whatever pushes tells which way things go. */
    private PipeEnd end(ServerLevel level, BlockPos pipe, Direction side, @Nullable CoverBehavior cover, BlockEntity neighbour,
                        boolean fluid) {
        Mover onPipe = cover(cover);
        if (onPipe != null && onPipe.fluid() == fluid) {
            return new PipeEnd(pipe, side, !onPipe.out(), fluid, onPipe.limit());
        }
        for (Mover mover : movers(level, neighbour.getBlockPos(), neighbour, side.getOpposite())) {
            if (mover.fluid() == fluid) {
                return new PipeEnd(pipe, side, mover.out(), fluid, mover.limit());
            }
        }
        return new PipeEnd(pipe, side, false, fluid, 0);
    }

    // ---- machines and storages -------------------------------------------------------------------

    @Override
    @Nullable
    public LineNode node(ServerLevel level, ServerPlayer player, BlockPos pos, BlockEntity block) {
        MetaMachine machine = machine(block);
        if (machine == null) {
            return null;
        }
        if (machine instanceof IMultiPart part && !part.getControllers().isEmpty()) {
            machine = part.getControllers().first().self();
        }
        BlockPos at = machine.getPos().immutable();
        BlockState state = machine.getBlockState();
        ItemStack icon = new ItemStack(state.getBlock());
        Component name = state.getBlock().getName();
        Set<BlockPos> blocks = blocks(machine);
        if (!MachineOwner.canOpenOwnerMachine(player, machine)) {
            return LineNode.other(at, icon, name, blocks);
        }
        if (isStorage(machine)) {
            return LineNode.buffer(at, icon, name, blocks, new StorageLines.Handlers(level.getBlockEntity(at), List.of()));
        }
        if (machine instanceof IRecipeLogicMachine worker && worker.getRecipeTypes() != null && worker.getRecipeTypes().length > 0) {
            return LineNode.machine(at, icon, name, blocks, new MachineProbe(worker, recipes, uses, icon, name));
        }
        return LineNode.other(at, icon, name, blocks);
    }

    private static Set<BlockPos> blocks(MetaMachine machine) {
        Set<BlockPos> blocks = new LinkedHashSet<>();
        blocks.add(machine.getPos().immutable());
        if (machine instanceof IMultiController controller && controller.isFormed()) {
            controller.getParts().forEach(part -> blocks.add(part.self().getPos().immutable()));
        }
        return blocks;
    }

    private static boolean isStorage(MetaMachine machine) {
        return machine instanceof QuantumChestMachine || machine instanceof QuantumTankMachine || machine instanceof DrumMachine
                || machine instanceof CrateMachine || machine instanceof BufferMachine || machine instanceof MultiblockTankMachine;
    }

    // ---- what moves things without pipes ---------------------------------------------------------

    @Override
    public List<Mover> movers(ServerLevel level, BlockPos pos, BlockEntity block, Direction side) {
        MetaMachine machine = machine(block);
        if (machine == null) {
            return List.of();
        }
        List<Mover> movers = new ArrayList<>();
        // First, as its limit is known.
        Mover cover = cover(machine.getCoverContainer().getCoverAtSide(side));
        if (cover != null) {
            movers.add(cover);
        }
        if (machine instanceof IAutoOutputItem items && items.isAutoOutputItems() && items.getOutputFacingItems() == side) {
            movers.add(new Mover(true, false, 0));
        }
        if (machine instanceof IAutoOutputFluid fluids && fluids.isAutoOutputFluids() && fluids.getOutputFacingFluids() == side) {
            movers.add(new Mover(true, true, 0));
        }
        if (machine instanceof TieredIOPartMachine part && part.isWorkingEnabled() && part.getFrontFacing() == side && !isMe(part)) {
            boolean items = part instanceof ItemBusPartMachine;
            boolean fluids = part instanceof FluidHatchPartMachine || part instanceof DualHatchPartMachine;
            for (boolean fluid : new boolean[] {false, true}) {
                if (fluid ? fluids : items) {
                    for (IO io : directions(part, fluid)) {
                        movers.add(new Mover(io == IO.OUT, fluid, 0));
                    }
                }
            }
        }
        return movers;
    }

    /** What a conveyor or pump does, as seen from the block it is on; null for any other cover. */
    @Nullable
    private static Mover cover(@Nullable CoverBehavior cover) {
        if (cover instanceof ConveyorCover conveyor && conveyor.isWorkingEnabled()) {
            return new Mover(conveyor.getIo() == IO.OUT, false, conveyor.getTransferRate());
        }
        if (cover instanceof PumpCover pump && pump.isWorkingEnabled()) {
            return new Mover(pump.getIo() == IO.OUT, true, 20.0 * pump.getTransferRate());
        }
        return null;
    }

    private static boolean isMe(MetaMachine machine) {
        return PartCheck.AE2 && machine instanceof IMultiPart part && MeParts.isMePart(part);
    }

    /** Whether a hatch gives, takes or both. */
    private static Set<IO> directions(IMultiPart part, boolean fluid) {
        RecipeCapability<?> kind = fluid ? FluidRecipeCapability.CAP : ItemRecipeCapability.CAP;
        Set<IO> found = new LinkedHashSet<>();
        for (RecipeHandlerList handlers : part.getRecipeHandlers()) {
            if (!handlers.getCapability(kind).isEmpty()) {
                IO io = handlers.getHandlerIO();
                if (io.support(IO.IN)) {
                    found.add(IO.IN);
                }
                if (io.support(IO.OUT)) {
                    found.add(IO.OUT);
                }
            }
        }
        return found;
    }

    // ---- ends that are part of a machine ---------------------------------------------------------

    @Override
    public List<Outlet> outlets(ServerLevel level, BlockPos pos, BlockEntity block) {
        MetaMachine machine = machine(block);
        if (machine == null) {
            return List.of();
        }
        List<Outlet> outlets = new ArrayList<>();
        for (CoverBehavior cover : machine.getCoverContainer().getCovers()) {
            if (GtceuEnderLinks.isItemOrFluidLink(cover)) {
                outlets.add(link(pos, cover));
            }
        }
        if (isMe(machine)) {
            LineNode network = LineNode.end(pos, machine.getFrontFacing(), new ItemStack(block.getBlockState().getBlock()),
                    block.getBlockState().getBlock().getName(), false);
            boolean both = MeParts.isPatternBuffer(machine);
            for (boolean fluid : new boolean[] {false, true}) {
                for (IO io : both ? Set.of(IO.IN) : directions((IMultiPart) machine, fluid)) {
                    outlets.add(new Outlet(network, null, io == IO.OUT, fluid));
                }
            }
        }
        return outlets;
    }

    private static Outlet link(BlockPos pos, CoverBehavior cover) {
        AbstractEnderLinkCover<?> link = (AbstractEnderLinkCover<?>) cover;
        ItemStack icon = cover.getPickItem();
        // Into the channel is "in" for the cover.
        return new Outlet(LineNode.end(pos, cover.attachedSide, icon, icon.getHoverName(), true), cover.attachedSide,
                link.getIo() == IO.IN, cover instanceof EnderFluidLinkCover);
    }
}
