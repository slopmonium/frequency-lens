package net.blumonium.frequencylens.line;

import com.buuz135.functionalstorage.block.tile.ControllableDrawerTile;
import com.buuz135.functionalstorage.block.tile.EnderDrawerTile;
import com.buuz135.functionalstorage.block.tile.StorageControllerTile;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Functional Storage: drawers, alone or behind a storage controller, are buffers; Ender Drawers end a line. */
public final class StorageLines implements LineProvider {
    @Override
    @Nullable
    public LineNode node(ServerLevel level, ServerPlayer player, BlockPos pos, BlockEntity block) {
        ItemStack icon = new ItemStack(block.getBlockState().getBlock());
        if (block instanceof EnderDrawerTile) {
            return LineNode.end(pos, null, icon, block.getBlockState().getBlock().getName(), true);
        }
        if (block instanceof ChestBlockEntity || block instanceof BarrelBlockEntity) {
            return LineNode.buffer(pos, icon, block.getBlockState().getBlock().getName(), Set.of(pos), new Handlers(block, List.of()));
        }
        if (!(block instanceof ControllableDrawerTile<?> drawer)) {
            return null;
        }
        // A drawer behind a controller fills and empties through it, so all of them are one storage.
        BlockPos controllerPos = drawer.getControllerPos();
        StorageControllerTile<?> controller = drawer instanceof StorageControllerTile<?> itself ? itself
                : controllerPos != null && level.isLoaded(controllerPos)
                && level.getBlockEntity(controllerPos) instanceof StorageControllerTile<?> its ? its : null;
        if (controller == null) {
            return LineNode.buffer(pos, icon, block.getBlockState().getBlock().getName(), Set.of(pos), new Handlers(block, List.of()));
        }
        Set<BlockPos> blocks = new LinkedHashSet<>();
        blocks.add(controller.getBlockPos().immutable());
        List<EnderDrawerTile> shared = new ArrayList<>();
        for (long packed : controller.getConnectedDrawers().getConnectedDrawers()) {
            BlockPos connected = BlockPos.of(packed);
            blocks.add(connected);
            if (level.isLoaded(connected) && level.getBlockEntity(connected) instanceof EnderDrawerTile ender) {
                shared.add(ender);
            }
        }
        blocks.add(pos); // an extension isn't among the drawers
        return LineNode.buffer(controller.getBlockPos().immutable(), new ItemStack(controller.getBlockState().getBlock()),
                controller.getBlockState().getBlock().getName(), blocks, new Handlers(controller, shared));
    }

    /**
     * What a block shows to pipes.
     *
     * @param shared the Ender Drawers among what it holds
     */
    public record Handlers(BlockEntity block, List<EnderDrawerTile> shared) implements LineBuffer.Contents {
        @Nullable
        private IItemHandler items() {
            return block.getCapability(ForgeCapabilities.ITEM_HANDLER).orElse(null);
        }

        @Nullable
        private IFluidHandler fluids() {
            return block.getCapability(ForgeCapabilities.FLUID_HANDLER).orElse(null);
        }

        @Override
        public int size() {
            IItemHandler items = items();
            return items == null ? 1 : items.getSlots();
        }

        @Override
        public void read(BiConsumer<Stuff, Long> out) {
            read(items(), out);
            IFluidHandler fluids = fluids();
            for (int tank = 0; fluids != null && tank < fluids.getTanks(); tank++) {
                FluidStack held = fluids.getFluidInTank(tank);
                if (!held.isEmpty()) {
                    out.accept(Stuff.of(held), (long) held.getAmount());
                }
            }
        }

        private static void read(@Nullable IItemHandler items, BiConsumer<Stuff, Long> out) {
            // Neighbouring slots mostly hold the same, and this runs every tick for every storage.
            ItemStack kind = ItemStack.EMPTY;
            long amount = 0;
            for (int slot = 0; items != null && slot < items.getSlots(); slot++) {
                ItemStack held = items.getStackInSlot(slot);
                if (held.isEmpty()) {
                    continue;
                }
                if (amount > 0 && !ItemStack.isSameItemSameTags(kind, held)) {
                    out.accept(Stuff.of(kind), amount);
                    amount = 0;
                }
                kind = held;
                amount += held.getCount();
            }
            if (amount > 0) {
                out.accept(Stuff.of(kind), amount);
            }
        }

        @Override
        public boolean hasRoom(Stuff stuff) {
            if (stuff.stack() instanceof FluidStack fluid) {
                IFluidHandler fluids = fluids();
                return fluids != null && fluids.fill(new FluidStack(fluid, 1), IFluidHandler.FluidAction.SIMULATE) > 0;
            }
            IItemHandler items = items();
            for (int slot = 0; items != null && slot < items.getSlots(); slot++) {
                if (items.insertItem(slot, ((ItemStack) stuff.stack()).copy(), true).isEmpty()) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public void readShared(Consumer<Stuff> out) {
            shared.forEach(ender -> read(ender.getStorage(), (stuff, amount) -> out.accept(stuff)));
        }
    }
}
