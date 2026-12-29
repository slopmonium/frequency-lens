package net.blumonium.frequencylens.compat.gtceu.multiblock;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntProviderFluidIngredient;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntProviderIngredient;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import net.blumonium.frequencylens.multiblock.MachineReport.Icon;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * An item or fluid a recipe uses or makes, without GregTech's wrappers for amounts.
 *
 * @param item     what items fit; null for fluids
 * @param fluid    what fluids fit; null for items
 * @param amount   items or millibuckets; the most it can be when the recipe picks at random
 * @param consumed false for a mould or circuit the recipe keeps
 */
record Need(@Nullable Ingredient item, @Nullable FluidIngredient fluid, long amount, boolean consumed, boolean perTick) {
    private static final int MAX_ICONS = 12;

    /** Null for an empty ingredient. */
    @Nullable
    static Need of(Content content, boolean isFluid, boolean perTick) {
        boolean consumed = content.chance > 0 || content.tierChanceBoost > 0;
        if (isFluid) {
            FluidIngredient fluid = FluidRecipeCapability.CAP.of(content.content);
            long amount = fluid.getAmount();
            if (fluid instanceof IntProviderFluidIngredient ranged) {
                fluid = ranged.getInner();
                amount = ranged.getCountProvider().getMaxValue();
            }
            return fluid.isEmpty() || amount <= 0 ? null : new Need(null, fluid, amount, consumed, perTick);
        }
        Ingredient item = ItemRecipeCapability.CAP.of(content.content);
        long amount = 1;
        // Asking a ranged ingredient for its items would roll its amount, so look inside instead.
        while (item instanceof SizedIngredient || item instanceof IntProviderIngredient) {
            if (item instanceof SizedIngredient sized) {
                amount = sized.getAmount();
                item = sized.getInner();
            } else {
                IntProviderIngredient ranged = (IntProviderIngredient) item;
                amount = ranged.getCountProvider().getMaxValue();
                item = ranged.getInner();
            }
        }
        return item.isEmpty() || amount <= 0 ? null : new Need(item, null, amount, consumed, perTick);
    }

    static List<Need> inputs(GTRecipe recipe) {
        List<Need> needs = new ArrayList<>();
        add(needs, recipe.getInputContents(ItemRecipeCapability.CAP), false, false);
        add(needs, recipe.getInputContents(FluidRecipeCapability.CAP), true, false);
        add(needs, recipe.getTickInputContents(ItemRecipeCapability.CAP), false, true);
        add(needs, recipe.getTickInputContents(FluidRecipeCapability.CAP), true, true);
        return needs;
    }

    private static void add(List<Need> needs, List<Content> contents, boolean fluid, boolean perTick) {
        for (Content content : contents) {
            Need need = of(content, fluid, perTick);
            if (need != null) {
                needs.add(need);
            }
        }
    }

    boolean isCircuit() {
        return item instanceof IntCircuitIngredient;
    }

    /** The number on the programmed circuit. */
    int circuit() {
        ItemStack[] items = item == null ? new ItemStack[0] : item.getItems();
        return items.length == 0 ? 0 : IntCircuitBehaviour.getCircuitConfiguration(items[0]);
    }

    /** Circuits say less about what someone means to make than the ingredients do. */
    double weight() {
        return isCircuit() ? 0.5 : 1;
    }

    boolean accepts(Object held) {
        return item != null ? held instanceof ItemStack stack && item.test(stack)
                : held instanceof FluidStack other && fluid.test(other);
    }

    Icon icon() {
        if (fluid != null) {
            FluidStack[] stacks = fluid.getStacks();
            return stacks.length == 0 || stacks[0].isEmpty() ? Icon.NONE : Icon.of(new FluidStack(stacks[0], 1000));
        }
        List<ItemStack> icons = new ArrayList<>();
        for (ItemStack stack : item.getItems()) {
            if (!stack.isEmpty() && icons.size() < MAX_ICONS) {
                icons.add(stack.copyWithCount(1));
            }
        }
        return new Icon(icons, FluidStack.EMPTY);
    }

    Component name() {
        Icon icon = icon();
        return !icon.items().isEmpty() ? icon.items().get(0).getHoverName()
                : !icon.fluid().isEmpty() ? icon.fluid().getDisplayName()
                : Component.translatable("frequencylens.multiblock.something");
    }

    /** "4 × Iron Ingot" or "1,000 mB Oxygen". */
    Component describe(long amount) {
        return Component.translatable(fluid != null ? "frequencylens.amount.fluid" : "frequencylens.amount.item",
                RecipeCheck.number(amount), name());
    }

    Component describeAmount(long amount) {
        return Component.literal(RecipeCheck.number(amount) + (fluid != null ? " mB" : ""));
    }
}
