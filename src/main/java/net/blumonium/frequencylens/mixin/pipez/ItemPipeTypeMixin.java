package net.blumonium.frequencylens.mixin.pipez;

import de.maxhenkel.pipez.blocks.tileentity.PipeLogicTileEntity;
import de.maxhenkel.pipez.blocks.tileentity.PipeTileEntity;
import de.maxhenkel.pipez.blocks.tileentity.types.ItemPipeType;
import net.blumonium.frequencylens.compat.pipez.PipezFlows;
import net.blumonium.frequencylens.line.LineFlows;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.List;

/** Reports what item pipes move, while a Line Lens watches. */
@Mixin(value = ItemPipeType.class, remap = false)
public abstract class ItemPipeTypeMixin {
    @Redirect(method = {"insertEqually", "insertOrdered"}, at = @At(value = "INVOKE", target =
            "Lnet/minecraftforge/items/ItemHandlerHelper;insertItem(Lnet/minecraftforge/items/IItemHandler;Lnet/minecraft/world/item/ItemStack;Z)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack frequencylens$insert(IItemHandler target, ItemStack stack, boolean simulate, PipeLogicTileEntity pipe,
                                           Direction side, List<PipeTileEntity.Connection> connections, IItemHandler source) {
        if (simulate || !LineFlows.active()) {
            return ItemHandlerHelper.insertItem(target, stack, simulate);
        }
        ItemStack given = stack.copy();
        ItemStack left = ItemHandlerHelper.insertItem(target, stack, false);
        PipezFlows.moved(pipe, side, connections, target, given, given.getCount() - left.getCount());
        return left;
    }
}
