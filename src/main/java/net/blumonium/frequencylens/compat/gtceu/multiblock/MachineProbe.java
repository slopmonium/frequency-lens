package net.blumonium.frequencylens.compat.gtceu.multiblock;

import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.IRecipeHandler;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import net.blumonium.frequencylens.compat.gtceu.adapter.GregTech;
import net.blumonium.frequencylens.line.LineMachine.Lack;
import net.blumonium.frequencylens.line.LineMachine.Times;
import net.blumonium.frequencylens.line.LineMachine;
import net.blumonium.frequencylens.line.Stuff;
import net.blumonium.frequencylens.line.Want;
import net.blumonium.frequencylens.multiblock.MachineReport.Icon;
import net.blumonium.frequencylens.multiblock.MachineReport;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** A GregTech machine that is part of a line, a single block or a multiblock. */
final class MachineProbe implements LineMachine {
    /** Ingredients can arrive one by one, so an idle machine is looked at again this often. */
    private static final int LOOK_TICKS = 5;
    /** Going through every recipe takes longer. It is only needed for a machine that hasn't run since it was loaded. */
    private static final int SEARCH_TICKS = 200;
    /** Covers and hatches move things every 5 ticks, pipes often every 20. This sees every point of that in turn. */
    private static final int OUTPUT_TICKS = 3;
    private static final double NEARLY_ALWAYS = 0.98;

    private enum Idle {
        STARVED, EMPTY, BLOCKED, POWERLESS, OTHER
    }

    private final IRecipeLogicMachine machine;
    private final RecipeCheck recipes;
    private final ItemStack icon;
    private final Component name;
    private final RecipeLogic logic;
    private final WorkClock clock;

    private int worked;
    private int starved;
    private int blocked;
    private int powerless;
    private int off;
    private int unformed;
    private int other;

    private int ticks;
    private int idleFor;
    private int nextSearch;
    private Idle idle = Idle.OTHER;
    private List<Want> missing = List.of();
    /** What it ran last, or what fits what it holds. GregTech itself forgets this when a machine goes idle. */
    @Nullable
    private GTRecipe recipe;
    /** The one {@link #recipe} was worked out from. */
    @Nullable
    private GTRecipe remembered;
    @Nullable
    private Component reason;
    private final Map<String, Want> lacking = new HashMap<>();
    private final Map<String, Integer> lackTicks = new LinkedHashMap<>();
    private final Map<Stuff, Integer> stuckTicks = new HashMap<>();

    private final Set<ResourceLocation> known = new HashSet<>();
    private final Map<String, Want> needs = new LinkedHashMap<>();
    private final Set<Stuff> products = new LinkedHashSet<>();
    private final Set<Stuff> mainProducts = new LinkedHashSet<>();
    private final Map<Stuff, Integer> held = new HashMap<>();
    private int outputLooks;

    /** For a multiblock that has run, what the Multiblock Lens would say about it. */
    @Nullable
    private RunningWatch detail;

    MachineProbe(IRecipeLogicMachine machine, RecipeCheck recipes, ItemStack icon, Component name) {
        this.machine = machine;
        this.recipes = recipes;
        this.icon = icon;
        this.name = name;
        this.logic = machine.getRecipeLogic();
        this.clock = new WorkClock(logic);
        remember(logic.getLastRecipe());
    }

    @Override
    public boolean sample() {
        if (machine.self().isInValid()) {
            return false;
        }
        clock.tick();
        ticks++;
        if (machine instanceof IMultiController controller && !controller.isFormed()) {
            unformed++;
            detail = null;
            return true;
        }
        remember(logic.getLastRecipe());
        if (detail == null && machine instanceof WorkableMultiblockMachine multiblock && logic.isWorking()
                && logic.getLastRecipe() != null) {
            detail = RunningWatch.of(multiblock, icon, name, recipes);
        } else if (detail != null && !detail.sample()) {
            detail = null;
        }
        if (ticks % OUTPUT_TICKS == 0) {
            lookAtOutputs();
        }
        if (clock.works()) {
            worked++;
            idleFor = 0;
        } else if (clock.waits()) {
            idleFor = 0;
            GTRecipe running = logic.getLastRecipe();
            if (running != null && lacksPower(running)) {
                powerless++;
            } else {
                other++;
                reason = GregTech.adapter().waitingReason(logic);
            }
        } else if (logic.isSuspend() || !logic.isWorkingEnabled()) {
            idleFor = 0;
            off++;
        } else {
            if (idleFor++ % LOOK_TICKS == 0) {
                look();
            }
            switch (idle) {
                case STARVED -> {
                    starved++;
                    missing.forEach(want -> lackTicks.merge(key(want), 1, Integer::sum));
                }
                case EMPTY -> starved++;
                case BLOCKED -> blocked++;
                case POWERLESS -> powerless++;
                case OTHER -> other++;
            }
        }
        return true;
    }

    private void remember(@Nullable GTRecipe last) {
        // GregTech scales every run anew, so mostly it is the same recipe in a new object.
        if (last != null && last != remembered) {
            remembered = last;
            recipe = RecipeCheck.unscaled(machine, last);
            learn(last);
        }
    }

    private static String key(Want want) {
        return want.name().getString();
    }

    private void learn(@Nullable GTRecipe recipe) {
        if (recipe == null || !known.add(recipe.id)) {
            return;
        }
        for (Need need : Need.inputs(recipe)) {
            if (need.consumed()) {
                needs.putIfAbsent(key(want(need)), want(need));
            }
        }
        boolean first = true;
        for (RecipeCapability<?> cap : List.of(ItemRecipeCapability.CAP, FluidRecipeCapability.CAP)) {
            for (Content content : recipe.getOutputContents(cap)) {
                Need made = Need.of(content, cap == FluidRecipeCapability.CAP, false);
                Stuff stuff = made == null ? null : stuff(made.icon());
                if (stuff != null) {
                    products.add(stuff);
                    if (first) {
                        mainProducts.add(stuff);
                    }
                    first = false;
                }
            }
        }
    }

    private static Want want(Need need) {
        return new Want(need.icon(), need.name(), need.fluid() != null, need::accepts);
    }

    @Nullable
    private static Stuff stuff(Icon icon) {
        return !icon.fluid().isEmpty() ? Stuff.of(icon.fluid()) : icon.items().isEmpty() ? null : Stuff.of(icon.items().get(0));
    }

    /** Why it stands idle right now. */
    private void look() {
        missing = List.of();
        reason = null;
        idle = Idle.OTHER;
        boolean empty = recipe == null && new Hatches(machine).isEmpty();
        if (empty) {
            idle = Idle.EMPTY;
            return;
        }
        if (recipe == null && ticks >= nextSearch) {
            nextSearch = ticks + SEARCH_TICKS;
            recipe = RecipeCheck.closest(machine);
            learn(recipe);
        }
        if (recipe == null) {
            reason = Component.translatable("frequencylens.line.reason.empty");
            return;
        }
        List<Need> lacks = RecipeCheck.missing(machine, recipe);
        if (!lacks.isEmpty() && lacks.stream().allMatch(Need::consumed)) {
            idle = Idle.STARVED;
            missing = lacks.stream().map(MachineProbe::want).toList();
            missing.forEach(want -> lacking.putIfAbsent(key(want), want));
            return;
        }
        List<Icon> stuck = lacks.isEmpty() ? RecipeCheck.stuck(machine, recipe) : List.of();
        if (!stuck.isEmpty()) {
            idle = Idle.BLOCKED;
            for (Icon icon : stuck) {
                Stuff stuff = stuff(icon);
                if (stuff != null) {
                    stuckTicks.merge(stuff, 1, Integer::sum);
                }
            }
            return;
        }
        if (lacks.isEmpty() && lacksPower(recipe)) {
            idle = Idle.POWERLESS;
            return;
        }
        MachineReport.RecipeMatch next = recipes.nextRun(machine, recipe);
        reason = next.problems().isEmpty() ? null : next.problems().get(0).text();
    }

    private boolean lacksPower(GTRecipe recipe) {
        List<Content> energy = recipe.getTickInputContents(EURecipeCapability.CAP);
        return !energy.isEmpty() && !RecipeCheck.voltageTooLow(machine, recipe) && !RecipeHelper.handleRecipe(machine, recipe,
                IO.IN, Map.of(EURecipeCapability.CAP, energy), Collections.emptyMap(), true, true).isSuccess();
    }

    private void lookAtOutputs() {
        outputLooks++;
        Set<Stuff> now = new HashSet<>();
        for (RecipeCapability<?> cap : List.of(ItemRecipeCapability.CAP, FluidRecipeCapability.CAP)) {
            for (IRecipeHandler<?> handler : machine.getCapabilitiesFlat(IO.OUT, cap)) {
                for (Object content : handler.getContents()) {
                    if (content instanceof ItemStack stack && !stack.isEmpty()) {
                        now.add(Stuff.of(stack));
                    } else if (content instanceof FluidStack stack && !stack.isEmpty()) {
                        now.add(Stuff.of(stack));
                    }
                }
            }
        }
        now.forEach(stuff -> held.merge(stuff, 1, Integer::sum));
    }

    @Override
    public Times times() {
        return new Times(worked, starved, blocked, powerless, off, unformed, other);
    }

    @Override
    public List<Lack> lacks() {
        return lackTicks.entrySet().stream().map(entry -> new Lack(lacking.get(entry.getKey()), entry.getValue()))
                .sorted(Comparator.comparingInt(Lack::ticks).reversed()).toList();
    }

    @Override
    @Nullable
    public Stuff stuck() {
        return stuckTicks.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
    }

    @Override
    @Nullable
    public Component otherReason() {
        return reason == null || reason.getString().isBlank() ? null : reason;
    }

    @Override
    public Collection<Want> needs() {
        return needs.values();
    }

    @Override
    public Collection<Stuff> products() {
        return products;
    }

    @Override
    public Collection<Stuff> mainProducts() {
        return mainProducts;
    }

    @Override
    public boolean backsUp(Want product) {
        return outputLooks > 0 && held.entrySet().stream().anyMatch(entry -> product.accepts(entry.getKey())
                && entry.getValue() >= outputLooks * NEARLY_ALWAYS);
    }

    @Override
    @Nullable
    public Component advice() {
        if (!(machine instanceof WorkableMultiblockMachine)) {
            return Component.translatable("frequencylens.line.advice.single");
        }
        List<MachineReport.Problem> problems = detail == null ? List.of() : detail.report().problems();
        return problems.isEmpty() ? null : problems.get(0).text();
    }
}
