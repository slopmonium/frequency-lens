package net.blumonium.frequencylens.compat.emi;

import dev.emi.emi.api.EmiDragDropHandler;
import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import net.blumonium.frequencylens.client.LensScreen;
import net.blumonium.frequencylens.menu.LensMenu;
import net.blumonium.frequencylens.scan.LensFilter;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.material.Fluid;
import org.jetbrains.annotations.Nullable;

/**
 * EMI integration, discovered by EMI through {@link EmiEntrypoint}. Only class-loaded when EMI is
 * installed, so EMI stays an optional dependency.
 *
 * <p>Registers a drag-and-drop handler so an item or fluid dragged from EMI onto the lens's phantom slot
 * sets the filter. EMI also uses the handler to highlight the slot while something is being dragged.
 */
@EmiEntrypoint
public class FrequencyLensEmiPlugin implements EmiPlugin {

    @Override
    public void register(EmiRegistry registry) {
        registry.addDragDropHandler(LensScreen.class, new EmiDragDropHandler.SlotBased<>(
                (screen, slot) -> slot.index == LensMenu.FILTER_SLOT,
                (screen, slot, ingredient) -> screen.requestFilter(firstFilter(ingredient))));
    }

    /** The first item or fluid in a dragged ingredient (a tag drags as its first entry). */
    @Nullable
    private static LensFilter firstFilter(EmiIngredient ingredient) {
        for (EmiStack stack : ingredient.getEmiStacks()) {
            Object key = stack.getKey();
            LensFilter filter = key instanceof Fluid fluid ? LensFilter.fluid(fluid)
                    : key instanceof Item item ? LensFilter.item(item) : null;
            if (filter != null) {
                return filter;
            }
        }
        return null;
    }
}
