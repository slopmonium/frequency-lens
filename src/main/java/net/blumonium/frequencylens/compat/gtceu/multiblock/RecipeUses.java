package net.blumonium.frequencylens.compat.gtceu.multiblock;

import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import net.blumonium.frequencylens.compat.gtceu.adapter.GregTech;
import net.blumonium.frequencylens.line.Stuff;
import net.minecraft.world.item.crafting.RecipeManager;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/** Whether a kind of machine has a recipe that uses something up. The answers are kept, as there are thousands of recipes. */
final class RecipeUses {
    private record Question(GTRecipeType type, Stuff stuff) {
    }

    private final Map<Question, Boolean> answers = new HashMap<>();
    /** Where the answers are from. There is a new one whenever the recipes are loaded again. */
    @Nullable
    private RecipeManager source;

    boolean uses(RecipeManager recipes, GTRecipeType type, Stuff stuff) {
        if (source != recipes) {
            source = recipes;
            answers.clear();
        }
        return answers.computeIfAbsent(new Question(type, stuff), question -> GregTech.adapter().recipes(type)
                .anyMatch(recipe -> Need.inputs(recipe).stream().anyMatch(need -> need.consumed() && need.accepts(stuff.stack()))));
    }
}
