package net.blumonium.frequencylens.compat.emi;

import dev.emi.emi.api.EmiDragDropHandler;
import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import net.blumonium.frequencylens.client.LensScreen;
import net.blumonium.frequencylens.menu.LensMenu;
import net.minecraft.world.item.ItemStack;

/**
 * EMI integration, discovered by EMI through {@link EmiEntrypoint}. Only class-loaded when EMI is
 * installed, so EMI stays an optional dependency.
 *
 * <p>Registers a drag-and-drop handler so a stack dragged from EMI onto the lens's phantom slot sets
 * the filter. EMI also uses the handler to highlight the slot while something is being dragged.
 */
@EmiEntrypoint
public class FrequencyLensEmiPlugin implements EmiPlugin {

    @Override
    public void register(EmiRegistry registry) {
        registry.addDragDropHandler(LensScreen.class, new EmiDragDropHandler.SlotBased<>(
                (screen, slot) -> slot.index == LensMenu.FILTER_SLOT,
                (screen, slot, ingredient) -> screen.requestFilter(firstItem(ingredient))));
    }

    /** The first item in a dragged ingredient (a tag drags as its first item); empty for fluids. */
    private static ItemStack firstItem(EmiIngredient ingredient) {
        for (EmiStack stack : ingredient.getEmiStacks()) {
            ItemStack item = stack.getItemStack();
            if (!item.isEmpty()) {
                return item;
            }
        }
        return ItemStack.EMPTY;
    }
}
