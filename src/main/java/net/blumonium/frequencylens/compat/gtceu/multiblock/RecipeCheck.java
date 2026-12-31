package net.blumonium.frequencylens.compat.gtceu.multiblock;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.IEnergyContainer;
import com.gregtechceu.gtceu.api.capability.recipe.CWURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.machine.feature.IOverclockMachine;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.multiblock.CoilWorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.steam.SteamEnergyRecipeHandler;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.ActionResult;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.RecipeCondition;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.EnergyStack;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.AssemblyLineMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.CleanroomMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.DistillationTowerMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.research.ResearchStationMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import com.gregtechceu.gtceu.common.recipe.condition.ResearchCondition;
import com.gregtechceu.gtceu.utils.GTUtil;
import net.blumonium.frequencylens.FrequencyLens;
import net.blumonium.frequencylens.compat.gtceu.adapter.GregTech;
import net.blumonium.frequencylens.compat.gtceu.adapter.GregTechAdapter;
import net.blumonium.frequencylens.multiblock.MachineReport.Icon;
import net.blumonium.frequencylens.multiblock.MachineReport.Problem;
import net.blumonium.frequencylens.multiblock.MachineReport.RecipeMatch;
import net.blumonium.frequencylens.multiblock.MachineReport.Slot;
import net.blumonium.frequencylens.multiblock.MachineReport.SlotState;
import net.blumonium.frequencylens.multiblock.MachineReport;
import net.blumonium.frequencylens.multiblock.MultiblockInspector.MachineResult;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Works out what a formed multiblock lacks. GregTech only looks for recipes whose ingredients are all there,
 * so it has nothing to say when one is missing. This compares every recipe the machine can run with what its
 * hatches hold, and explains the ones that come closest.
 */
final class RecipeCheck {
    private static final int MAX_RECIPES = 8;
    /** Recipes scoring less than this share of the best one are left out. */
    private static final double MIN_RELATIVE_SCORE = 0.4;
    /** Taken off recipes of a mode the machine isn't set to. */
    private static final double OTHER_MODE_PENALTY = 0.15;
    private static final int SLOW_MILLIS = 50;

    // GregTech keeps the per-machine match test (such as the assembly line's ordering) protected.
    private final Method matchRecipe;
    private final Field cleanAmount;
    private final OwnLogic ownLogic = new OwnLogic();
    private final MachineRules rules = new MachineRules();

    RecipeCheck() throws ReflectiveOperationException {
        matchRecipe = RecipeLogic.class.getDeclaredMethod("matchRecipe", GTRecipe.class);
        matchRecipe.setAccessible(true);
        cleanAmount = OwnLogic.field(CleanroomMachine.class, "cleanAmount");
    }

    MachineResult check(IMultiController controller, Component name) {
        List<Problem> problems = PartCheck.problems(controller);
        ItemStack icon = new ItemStack(controller.self().getBlockState().getBlock());
        if (controller instanceof CleanroomMachine room) {
            return cleanroom(room, icon, name, problems);
        }
        WorkableMultiblockMachine machine = controller instanceof WorkableMultiblockMachine workable ? workable : null;
        RecipeLogic logic = machine == null ? null : machine.getRecipeLogic();
        GTRecipe current = logic == null ? null : logic.getLastRecipe();
        if (logic != null && logic.isWorking() && current != null) {
            return running(machine, icon, name);
        }
        // A recipe that is under way is explained like any other, whatever the machine.
        boolean started = current != null && (logic.isWaiting() || logic.getProgress() > 0);
        OwnLogic.State own = started ? null : ownLogic.check(controller, name);
        if (own != null) {
            return ownLogic(machine, own, icon, name, problems);
        }
        if (machine == null || machine.getRecipeTypes() == null || machine.getRecipeTypes().length == 0) {
            return problems.isEmpty()
                    ? message("message.frequencylens.multiblock.no_recipes", ChatFormatting.GREEN, name)
                    : MachineResult.report(new MachineReport(icon, name,
                    Component.translatable("frequencylens.machine.status.problem"), problems, List.of(),
                    Component.empty()));
        }

        MachineRules.always(machine, problems);
        Problem dynamo = dynamoProblem(machine, current);
        if (dynamo != null) {
            problems.add(0, dynamo);
        }
        boolean off = logic.isSuspend() || !logic.isWorkingEnabled();
        if (off) {
            // GregTech can be set to switch machines off that run out of power, and says so nowhere.
            problems.add(0, Problem.of(PartCheck.text(started && GregTech.adapter().stopsOnPowerFail(machine) ? "off_power" : "off")));
        }

        long start = System.nanoTime();
        Hatches hatches = new Hatches(machine);
        Component status;
        Component hint = Component.empty();
        List<RecipeMatch> recipes;
        boolean known = !problems.isEmpty();
        if (started) {
            // Its ingredients are used up already; something it needs every tick ran out.
            Component reason = GregTech.adapter().waitingReason(logic);
            status = reason == null || reason.getString().isBlank()
                    ? Component.translatable("frequencylens.machine.status.paused")
                    : Component.translatable("frequencylens.machine.status.waiting", reason);
            recipes = List.of(explain(machine, new Candidate(current, machine.getRecipeType(), hatches.all, 1), hatches, true,
                    false, known));
        } else {
            List<Candidate> candidates = search(machine, hatches);
            status = Component.translatable(off ? "frequencylens.machine.status.off"
                    : hatches.isEmpty() ? "frequencylens.machine.status.empty" : "frequencylens.machine.status.idle");
            if (candidates.isEmpty() && logic.getLastOriginRecipe() != null) {
                candidates = List.of(new Candidate(logic.getLastOriginRecipe(), logic.getLastOriginRecipe().recipeType,
                        hatches.all, 0));
                status = Component.translatable("frequencylens.machine.status.last_recipe");
            }
            recipes = candidates.stream().map(candidate -> explain(machine, candidate, hatches, false, dynamo != null, known)).toList();
            if (recipes.isEmpty()) {
                if (!off && !hatches.isEmpty()) {
                    status = Component.translatable("frequencylens.machine.status.no_match");
                }
                hint = Component.translatable(hatches.isEmpty()
                        ? "frequencylens.machine.hint.empty" : "frequencylens.machine.hint.no_match");
            }
        }
        if (dynamo != null && !off) {
            status = Component.translatable("frequencylens.machine.status.dynamo_full");
        }
        long millis = (System.nanoTime() - start) / 1_000_000L;
        if (millis >= SLOW_MILLIS) {
            FrequencyLens.LOGGER.debug("Looking through the recipes of {} took {} ms", name.getString(), millis);
        }
        return MachineResult.report(new MachineReport(icon, name, status, problems, recipes, hint));
    }

    private static MachineResult message(String key, ChatFormatting colour, Object... args) {
        return MachineResult.message(Component.translatable(key, args).withStyle(colour));
    }

    // ---- the machine itself ----------------------------------------------------------------------

    /** What will stop a running machine soon; without that, a watch to find what holds it back. */
    private MachineResult running(WorkableMultiblockMachine machine, ItemStack icon, Component name) {
        List<Problem> problems = new ArrayList<>();
        MachineRules.always(machine, problems);
        return problems.isEmpty() ? MachineResult.watch(RunningWatch.of(machine, icon, name, this))
                : MachineResult.report(new MachineReport(icon, name,
                Component.translatable("frequencylens.machine.status.running"), problems, List.of(), Component.empty()));
    }

    /** What the machine lacks to run {@code recipe} once more. */
    RecipeMatch nextRun(IRecipeLogicMachine machine, GTRecipe recipe) {
        Hatches hatches = new Hatches(machine);
        Candidate candidate = score(recipe, recipe.recipeType, hatches, 0);
        return explain(machine, candidate == null ? new Candidate(recipe, recipe.recipeType, hatches.all, 0) : candidate,
                hatches, false, false, true);
    }

    // For machines in a line, which are looked at often: only what is asked, without words.

    /** The ingredients of {@code recipe} that the machine lacks, wholly or in part. */
    static List<Need> missing(IRecipeLogicMachine machine, GTRecipe recipe) {
        Hatches hatches = new Hatches(machine);
        Candidate candidate = score(recipe, recipe.recipeType, hatches, 0);
        Hatches.Group.Supply supply = (candidate == null ? hatches.all : candidate.group).supply();
        return Need.inputs(recipe).stream().filter(need -> supply.take(need) < need.amount()).toList();
    }

    /** The products of {@code recipe} that the machine has no room for. */
    static List<Icon> stuck(IRecipeLogicMachine machine, GTRecipe recipe) {
        return outputs(machine, recipe, false, new ArrayList<>()).stream().filter(slot -> slot.state() == SlotState.MISSING)
                .map(Slot::icon).toList();
    }

    /**
     * The recipe that fits best what the machine holds, or several when they fit equally well. Goes through all of them,
     * which takes milliseconds.
     */
    static List<GTRecipe> closest(IRecipeLogicMachine machine) {
        List<Candidate> candidates = search(machine, new Hatches(machine));
        return candidates.stream().filter(candidate -> candidate.score == candidates.get(0).score).map(Candidate::recipe).toList();
    }

    /** Machines that work without a recipe list. */
    private MachineResult ownLogic(@Nullable WorkableMultiblockMachine machine, OwnLogic.State own, ItemStack icon,
                                   Component name, List<Problem> problems) {
        boolean off = !own.running() && machine != null && machine.getRecipeLogic().isSuspend();
        if (off) {
            problems.add(0, Problem.of(PartCheck.text("off")));
        }
        problems.addAll(own.problems());
        if (own.running() && problems.isEmpty()) {
            return MachineResult.message(own.message().copy().withStyle(ChatFormatting.GREEN));
        }
        List<RecipeMatch> recipes = own.recipe() == null || machine == null ? List.of()
                : List.of(explain(machine, new Candidate(own.recipe(), machine.getRecipeType(), new Hatches.Group(), 1),
                new Hatches(machine), false, false, !problems.isEmpty()));
        return MachineResult.report(new MachineReport(icon, name, Component.translatable("frequencylens.machine.status."
                + (off ? "off" : own.recipe() != null ? "about_to" : "problem")), problems, recipes, Component.empty()));
    }

    /** A generator stops when its dynamo hatches can't take what it makes in a tick. */
    @Nullable
    private static Problem dynamoProblem(WorkableMultiblockMachine machine, @Nullable GTRecipe current) {
        long makes = current == null ? 0 : current.getOutputEUt().getTotalEU();
        if (makes <= 0) {
            if (!machine.getDefinition().isGenerator()) {
                return null;
            }
            // Between recipes, GregTech has scaled none up yet; this is what it scales them to.
            makes = machine instanceof IOverclockMachine overclock ? Math.max(1, overclock.getOverclockVoltage()) : 1;
        }
        return dynamoProblem(machine, makes);
    }

    /** Null when the dynamo hatches have room for {@code makes} EU. */
    @Nullable
    static Problem dynamoProblem(WorkableMultiblockMachine machine, long makes) {
        long stored = 0;
        long capacity = 0;
        for (Object handler : machine.getCapabilitiesFlat(IO.OUT, EURecipeCapability.CAP)) {
            if (handler instanceof IEnergyContainer container) {
                stored += container.getEnergyStored();
                capacity += container.getEnergyCapacity();
            }
        }
        if (capacity == 0 || capacity - stored >= Math.min(makes, capacity)) {
            return null;
        }
        Icon icon = machine.getParts().stream().filter(part -> PartNames.isDynamo(part.self().getBlockState().getBlock()))
                .findFirst().map(PartCheck::icon).orElse(Icon.NONE);
        return new Problem(icon, Component.translatable("frequencylens.machine.problem.dynamo_full", number(stored),
                number(capacity)));
    }

    // ---- cleanrooms ------------------------------------------------------------------------------

    /** Cleanrooms have no recipes: once formed they only need power, and time to get clean. */
    private MachineResult cleanroom(CleanroomMachine room, ItemStack icon, Component name, List<Problem> problems) {
        int clean;
        try {
            clean = cleanAmount.getInt(room);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Could not read how clean a GregTech cleanroom is", e);
        }
        // As in CleanroomLogic#consumeEnergy: less when there is only the cleanliness to keep up.
        int tier = Math.max(GTValues.ULV, Math.min(GTValues.MAX, room.getTier()));
        long uses = room.isClean() ? Math.max(8, 3 * GTValues.V[tier] / 16) : GTValues.VA[tier];
        long stored = room.getInputEnergyContainers() == null ? 0 : room.getInputEnergyContainers().getEnergyStored();
        if (stored < uses) {
            problems.add(Problem.of(Component.translatable("frequencylens.machine.problem.energy", number(uses), number(stored))));
        }
        if (problems.isEmpty()) {
            return room.isClean()
                    ? message("message.frequencylens.multiblock.cleanroom.clean", ChatFormatting.GREEN, name, clean)
                    : message("message.frequencylens.multiblock.cleanroom.cleaning", ChatFormatting.YELLOW, name, clean,
                    CleanroomMachine.CLEAN_AMOUNT_THRESHOLD);
        }
        return MachineResult.report(new MachineReport(icon, name, Component.translatable(room.isClean()
                ? "frequencylens.machine.status.cleanroom.clean" : "frequencylens.machine.status.cleanroom.dirty", clean,
                CleanroomMachine.CLEAN_AMOUNT_THRESHOLD), problems, List.of(), Component.empty()));
    }

    // ---- finding the closest recipes -------------------------------------------------------------

    /** @param type the machine mode the recipe belongs to */
    private record Candidate(GTRecipe recipe, GTRecipeType type, Hatches.Group group, double score) {
    }

    private static List<Candidate> search(IRecipeLogicMachine machine, Hatches hatches) {
        // GregTech's lookup lists a recipe once for every way to find it.
        Map<ResourceLocation, Candidate> found = new HashMap<>();
        GTRecipeType active = machine.getRecipeType();
        for (GTRecipeType type : machine.getRecipeTypes()) {
            double penalty = type == active ? 0 : OTHER_MODE_PENALTY;
            Consumer<GTRecipe> consider = recipe -> {
                if (!found.containsKey(recipe.id)) {
                    Candidate candidate = score(recipe, type, hatches, penalty);
                    if (candidate != null) {
                        found.put(recipe.id, candidate);
                    }
                }
            };
            GregTech.adapter().recipes(type).forEach(consider);
            for (GTRecipeType.ICustomRecipeLogic custom : type.getCustomRecipeLogicRunners()) {
                GTRecipe recipe = custom.createCustomRecipe(machine);
                if (recipe != null) {
                    consider.accept(recipe);
                }
            }
        }
        List<Candidate> candidates = new ArrayList<>(found.values());
        candidates.sort(Comparator.comparingDouble((Candidate c) -> -c.score)
                .thenComparing(c -> voltageTooLow(machine, c.recipe))
                .thenComparingLong(c -> c.recipe.getInputEUt().getTotalEU())
                .thenComparing(c -> c.recipe.id));
        double least = candidates.isEmpty() ? 0 : candidates.get(0).score * MIN_RELATIVE_SCORE;
        return candidates.stream().limit(MAX_RECIPES).filter(c -> c.score >= least).toList();
    }

    /**
     * How well a recipe fits what the hatches hold: 1 when it uses exactly that, less for every ingredient
     * that is missing or left over. Null when nothing it needs is there.
     */
    @Nullable
    private static Candidate score(GTRecipe recipe, GTRecipeType type, Hatches hatches, double penalty) {
        List<Need> needs = Need.inputs(recipe);
        // Most recipes share nothing with the hatches; one look at everything held rules them out.
        boolean onlyCircuits = needs.stream().allMatch(Need::isCircuit);
        if (needs.isEmpty() || needs.stream().noneMatch(need -> (onlyCircuits || !need.isCircuit())
                && hatches.all.holds(need))) {
            return null;
        }
        double wanted = 0;
        for (Need need : needs) {
            wanted += need.weight();
        }
        Candidate best = null;
        for (Hatches.Group group : hatches.groups) {
            Hatches.Group.Supply supply = group.supply();
            double matched = 0;
            boolean usesSomething = false;
            boolean complete = true;
            for (Need need : needs) {
                long have = supply.take(need);
                if (have > 0) {
                    matched += need.weight() * (have >= need.amount() ? 1 : 0.75);
                    usesSomething |= onlyCircuits || !need.isCircuit();
                }
                complete &= have >= need.amount();
            }
            if (!usesSomething) {
                continue;
            }
            double score = 2 * matched / (wanted + group.weight()) + (complete ? 0.25 : 0) - penalty;
            if (best == null || score > best.score) {
                best = new Candidate(recipe, type, group, score);
            }
        }
        return best;
    }

    // ---- explaining one recipe -------------------------------------------------------------------

    private RecipeMatch explain(IRecipeLogicMachine machine, Candidate candidate, Hatches hatches, boolean started,
                                boolean dynamoFull, boolean machineProblems) {
        GTRecipe recipe = candidate.recipe;
        List<Problem> problems = new ArrayList<>();
        if (candidate.type != machine.getRecipeType()) {
            problems.add(Problem.of(Component.translatable("frequencylens.machine.problem.mode", modeName(candidate.type))));
        }
        int before = problems.size();
        List<Slot> inputs = inputs(candidate, hatches, started, problems);
        if (machine instanceof AssemblyLineMachine line && !started && problems.size() == before) {
            problems.addAll(MachineRules.misplaced(line, recipe));
        }
        List<Slot> outputs = outputs(machine, recipe, started, problems);
        power(machine, recipe, problems);
        otherInputs(machine, recipe, started, problems);
        conditions(machine, recipe, problems);
        if (!started && machine instanceof IMultiController multiblock) { // GregTech only asks before a recipe starts
            DataHatches.refusing(multiblock, recipe, problems);
        }
        rules.forRecipe(machine, recipe, problems);
        if (problems.isEmpty() && !started && !dynamoFull) { // GregTech's reason would only be the dynamo again
            verdict(machine, recipe, problems, machineProblems);
        }
        return new RecipeMatch(title(recipe), details(recipe), inputs, outputs, problems);
    }

    private static List<Slot> inputs(Candidate candidate, Hatches hatches, boolean started, List<Problem> problems) {
        List<Slot> slots = new ArrayList<>();
        Hatches.Group.Supply supply = candidate.group.supply();
        List<Problem> shortages = new ArrayList<>();
        for (Need need : Need.inputs(candidate.recipe)) {
            long have = supply.take(need);
            boolean used = started && !need.perTick();
            SlotState state = used || have >= need.amount() ? SlotState.OK : have > 0 ? SlotState.SHORT : SlotState.MISSING;
            slots.add(new Slot(need.icon(), need.amount(), used ? need.amount() : have, state, need.consumed(),
                    need.perTick(), 100));
            if (state == SlotState.OK) {
                continue;
            }
            // Present, but in a bus GregTech won't combine with the rest.
            boolean elsewhere = hatches.all.available(need) >= need.amount();
            if (elsewhere) {
                shortages.add(new Problem(need.icon(), Component.translatable("frequencylens.machine.problem.other_bus", need.name())));
            } else if (need.isCircuit()) {
                shortages.add(new Problem(need.icon(), Component.translatable("frequencylens.machine.problem.circuit", need.circuit())));
            } else if (state == SlotState.SHORT) {
                shortages.add(new Problem(need.icon(), Component.translatable("frequencylens.machine.problem.short",
                        need.name(), need.describeAmount(have), need.describeAmount(need.amount()))));
            } else {
                // A kept item (a mould) reads better without an amount.
                shortages.add(new Problem(need.icon(), Component.translatable("frequencylens.machine.problem.missing",
                        need.consumed() ? need.describe(need.amount()) : need.name())));
            }
        }
        problems.addAll(shortages);
        return slots;
    }

    private static List<Slot> outputs(IRecipeLogicMachine machine, GTRecipe original, boolean started,
                                      List<Problem> problems) {
        GTRecipe recipe = machine.getOutputLimits().isEmpty() ? original
                : RecipeHelper.trimRecipeOutputs(original, machine.getOutputLimits());
        List<Slot> slots = new ArrayList<>();
        for (RecipeCapability<?> cap : List.of(ItemRecipeCapability.CAP, FluidRecipeCapability.CAP)) {
            boolean fluid = cap == FluidRecipeCapability.CAP;
            boolean hasHatch = !machine.getCapabilitiesFlat(IO.OUT, cap).isEmpty();
            boolean toldNoHatch = false;
            List<Content> contents = recipe.getOutputContents(cap);
            List<Content> fitting = new ArrayList<>();
            for (int i = 0; i < contents.size(); i++) {
                Content content = contents.get(i);
                Need made = Need.of(content, fluid, false);
                if (made == null) {
                    continue;
                }
                boolean fits;
                if (started || machine instanceof ResearchStationMachine) { // it leaves the result in its object holder
                    fits = true;
                } else if (fluid && machine instanceof DistillationTowerMachine tower) {
                    fits = towerFits(tower, recipe, made, i);
                } else {
                    // Added one by one, so what doesn't fit is told apart from what does.
                    fitting.add(content);
                    fits = RecipeHelper.handleRecipe(machine, recipe, IO.OUT, Map.of(cap, fitting),
                            Collections.emptyMap(), false, true).isSuccess();
                    if (!fits) {
                        fitting.remove(fitting.size() - 1);
                    }
                }
                float chance = content.maxChance <= 0 ? 100 : 100F * content.chance / content.maxChance;
                slots.add(new Slot(made.icon(), made.amount(), 0, fits ? SlotState.OK : SlotState.MISSING, true, false,
                        chance));
                if (fits) {
                    continue;
                }
                if (hasHatch) {
                    problems.add(new Problem(made.icon(), Component.translatable(fluid
                            ? "frequencylens.machine.problem.no_room_fluid" : "frequencylens.machine.problem.no_room_item",
                            made.describe(made.amount()))));
                } else if (!toldNoHatch) {
                    toldNoHatch = true;
                    problems.add(new Problem(made.icon(), Component.translatable(fluid
                            ? "frequencylens.machine.problem.no_output_hatch"
                            : "frequencylens.machine.problem.no_output_bus")));
                }
            }
        }
        return slots;
    }

    /** Distillation towers put each fluid in the hatch of its own layer. */
    private static boolean towerFits(DistillationTowerMachine tower, GTRecipe recipe, Need made, int index) {
        FluidStack fluid = made.icon().fluid().copy();
        IFluidHandler hatch;
        if (recipe.recipeType == GTRecipeTypes.DISTILLERY_RECIPES) {
            // These make one fluid, which goes in the lowest hatch there is, whatever the voiding setting.
            hatch = tower.getFirstValid();
            if (hatch == null) {
                return false;
            }
        } else {
            List<IFluidHandler> hatches = tower.getFluidOutputs();
            if (hatches == null || tower.canVoidRecipeOutputs(FluidRecipeCapability.CAP)) {
                return true;
            }
            hatch = index < hatches.size() ? hatches.get(index) : null;
            if (hatch == null) {
                return true; // GregTech drops what a short tower has no layer for
            }
        }
        if (fluid.isEmpty()) {
            return true;
        }
        fluid.setAmount((int) made.amount());
        int filled = hatch instanceof NotifiableFluidTank tank
                ? tank.fillInternal(fluid, IFluidHandler.FluidAction.SIMULATE)
                : hatch.fill(fluid, IFluidHandler.FluidAction.SIMULATE);
        return filled >= fluid.getAmount();
    }

    /**
     * The recipe as it was before GregTech overclocked it and ran several at once. GregTech remembers that only
     * while the machine runs, and not always then.
     */
    static GTRecipe unscaled(IRecipeLogicMachine machine, GTRecipe recipe) {
        GTRecipe origin = machine.getRecipeLogic().getLastOriginRecipe();
        if (origin != null && origin.id.equals(recipe.id)) {
            return origin;
        }
        return machine.self().getLevel().getRecipeManager().byKey(recipe.id).orElse(null) instanceof GTRecipe listed
                ? listed : recipe;
    }

    /**
     * Only the recipe itself has to stay within the voltage of the best energy hatch. With more amps, GregTech
     * overclocks it past that: a 4 A hatch by one tier, a 16 A one by two.
     */
    static boolean voltageTooLow(IRecipeLogicMachine machine, GTRecipe recipe) {
        GTRecipe origin = unscaled(machine, recipe);
        boolean scaled = origin.ocLevel > 0 || origin.parallels > 1; // so it has run already
        return !scaled && !origin.getInputEUt().isEmpty() && RecipeHelper.getRecipeEUtTier(origin) > highestTier(machine);
    }

    /** Says so when only the amps would be enough, which many would take for enough. */
    private static Problem voltageProblem(IRecipeLogicMachine machine, GTRecipe recipe) {
        int needed = RecipeHelper.getRecipeEUtTier(unscaled(machine, recipe));
        int allowed = highestTier(machine);
        boolean amps = machine instanceof IOverclockMachine overclock
                && GTUtil.getFloorTierByVoltage(overclock.getOverclockVoltage()) >= needed;
        String key = machine instanceof SteamParallelMultiblockMachine ? "voltage_steam" : amps ? "voltage_amps" : "voltage";
        return Problem.of(PartCheck.text(key, voltage(needed), voltage(allowed)));
    }

    private static int highestTier(IRecipeLogicMachine machine) {
        return machine instanceof IOverclockMachine overclock ? overclock.getMaxOverclockTier()
                : machine instanceof SteamParallelMultiblockMachine ? MachineRules.STEAM_TIER : GTValues.MAX;
    }

    private static void power(IRecipeLogicMachine machine, GTRecipe recipe, List<Problem> problems) {
        if (machine instanceof CoilWorkableElectricMultiblockMachine coils && recipe.data.contains("ebf_temp")) {
            int needed = recipe.data.getInt("ebf_temp");
            // As in GTRecipeModifiers#ebfOverclock: every voltage tier above MV adds 100 K.
            int reached = coils.getCoilType().getCoilTemperature() + 100 * Math.max(0, coils.getTier() - GTValues.MV);
            if (reached < needed) {
                problems.add(Problem.of(Component.translatable("frequencylens.machine.problem.coils", needed, reached)));
            }
        }
        EnergyStack use = recipe.getInputEUt();
        if (use.isEmpty()) {
            return;
        }
        if (voltageTooLow(machine, recipe)) {
            problems.add(voltageProblem(machine, recipe));
            return; // the stored energy doesn't matter until this is fixed
        }
        List<Content> energy = recipe.getTickInputContents(EURecipeCapability.CAP);
        if (energy.isEmpty() || RecipeHelper.handleRecipe(machine, recipe, IO.IN, Map.of(EURecipeCapability.CAP, energy),
                Collections.emptyMap(), true, true).isSuccess()) {
            return;
        }
        long stored = 0;
        boolean known = false;
        boolean steam = false;
        for (Object handler : machine.getCapabilitiesFlat(IO.IN, EURecipeCapability.CAP)) {
            if (handler instanceof IEnergyContainer container) {
                stored += container.getEnergyStored();
                known = true;
            }
            steam |= handler instanceof SteamEnergyRecipeHandler;
        }
        problems.add(Problem.of(known
                ? Component.translatable("frequencylens.machine.problem.energy", number(use.getTotalEU()), number(stored))
                : Component.translatable(steam ? "frequencylens.machine.problem.steam"
                        : "frequencylens.machine.problem.no_energy")));
    }

    static Component voltage(int tier) {
        return Component.literal(GTValues.VN[Math.max(0, Math.min(GTValues.VN.length - 1, tier))]);
    }

    /** Computation, and whatever kinds of input an add-on brings. */
    private static void otherInputs(IRecipeLogicMachine machine, GTRecipe recipe, boolean started,
                                    List<Problem> problems) {
        for (boolean tick : new boolean[] {false, true}) {
            if (started && !tick) {
                continue;
            }
            for (Map.Entry<RecipeCapability<?>, List<Content>> entry : (tick ? recipe.tickInputs : recipe.inputs).entrySet()) {
                RecipeCapability<?> cap = entry.getKey();
                if (cap == ItemRecipeCapability.CAP || cap == FluidRecipeCapability.CAP || cap == EURecipeCapability.CAP
                        || entry.getValue().isEmpty()) {
                    continue;
                }
                ActionResult result = RecipeHelper.handleRecipe(machine, recipe, IO.IN, Map.of(cap, entry.getValue()),
                        Collections.emptyMap(), tick, true);
                if (!result.isSuccess()) {
                    problems.add(Problem.of(cap == CWURecipeCapability.CAP
                            ? computation(machine, entry.getValue())
                            : Component.translatable("frequencylens.machine.problem.other_input", cap.getName())));
                }
            }
        }
    }

    private static Component computation(IRecipeLogicMachine machine, List<Content> contents) {
        long needed = contents.stream().mapToLong(content -> CWURecipeCapability.CAP.of(content.content)).sum();
        return PartCheck.text("computation", number(needed),
                number(machine instanceof WorkableMultiblockMachine multiblock ? GregTech.adapter().computation(multiblock) : 0));
    }

    private static void conditions(IRecipeLogicMachine machine, GTRecipe recipe, List<Problem> problems) {
        RecipeLogic logic = machine.getRecipeLogic();
        Map<Object, List<RecipeCondition<?>>> anyOf = new LinkedHashMap<>();
        for (RecipeCondition<?> condition : recipe.conditions) {
            if (condition instanceof ResearchCondition) {
                continue; // it is the data hatches that turn a recipe down
            }
            if (condition.isOr()) {
                anyOf.computeIfAbsent(condition.getType(), type -> new ArrayList<>()).add(condition);
            } else if (!condition.check(recipe, logic)) {
                problems.add(Problem.of(Component.translatable("frequencylens.machine.problem.condition", describe(condition))));
            }
        }
        for (List<RecipeCondition<?>> group : anyOf.values()) {
            if (group.stream().noneMatch(condition -> condition.check(recipe, logic))) {
                MutableComponent options = Component.empty();
                for (int i = 0; i < group.size(); i++) {
                    options.append(i == 0 ? "" : " / ").append(describe(group.get(i)));
                }
                problems.add(Problem.of(Component.translatable("frequencylens.machine.problem.condition", options)));
            }
        }
    }

    private static Component describe(RecipeCondition<?> condition) {
        Component tooltip = condition.getTooltips();
        return tooltip == null ? Component.translatable("frequencylens.multiblock.something") : tooltip;
    }

    /** Nothing found so far: pass on GregTech's own reason, or say the recipe should start. */
    private void verdict(IRecipeLogicMachine machine, GTRecipe recipe, List<Problem> problems, boolean machineProblems) {
        RecipeLogic logic = machine.getRecipeLogic();
        ActionResult match;
        try {
            match = (ActionResult) matchRecipe.invoke(logic, recipe);
        } catch (IllegalAccessException | InvocationTargetException e) {
            FrequencyLens.LOGGER.debug("Could not match recipe {}", recipe.id, e);
            match = ActionResult.SUCCESS;
        }
        if (!match.isSuccess()) {
            Component reason = GregTech.adapter().reason(match);
            problems.add(Problem.of(reason.getString().isBlank()
                    ? Component.translatable("frequencylens.machine.problem.unknown")
                    : Component.translatable("frequencylens.machine.problem.gregtech", reason)));
            return;
        }
        Problem parallel = machine instanceof WorkableMultiblockMachine multiblock
                ? MachineRules.parallelMinimum(multiblock, recipe) : null;
        if (parallel != null) {
            problems.add(parallel);
            return;
        }
        GregTechAdapter.Refusal refusal = GregTech.adapter().refusal(logic, recipe);
        if (refusal != null && refusal.reason() != null && !isGeneric(refusal.reason())) {
            problems.add(Problem.of(PartCheck.text("gregtech", refusal.reason())));
        } else if (refusal != null && !machineProblems) { // which would be the reason
            problems.add(Problem.of(PartCheck.text(MachineRules.isPolluted(machine.self()) ? "polluted" : "unknown")));
        }
    }

    private static boolean isGeneric(Component reason) {
        return reason.getContents() instanceof TranslatableContents contents
                && contents.getKey().equals("gtceu.recipe_modifier.default_fail");
    }

    // ---- wording ---------------------------------------------------------------------------------

    private static Component modeName(GTRecipeType type) {
        return Component.translatable(type.registryName.toLanguageKey());
    }

    /** A recipe goes by its first product; one that only makes energy goes by its mode. */
    private static Component title(GTRecipe recipe) {
        for (RecipeCapability<?> cap : List.of(ItemRecipeCapability.CAP, FluidRecipeCapability.CAP)) {
            for (Content content : recipe.getOutputContents(cap)) {
                Need made = Need.of(content, cap == FluidRecipeCapability.CAP, false);
                if (made != null) {
                    return made.describe(made.amount());
                }
            }
        }
        return modeName(recipe.recipeType);
    }

    private static Component details(GTRecipe recipe) {
        String seconds = String.format(Locale.ROOT, recipe.duration % 20 == 0 ? "%.0f" : "%.1f", recipe.duration / 20.0);
        EnergyStack in = recipe.getInputEUt();
        EnergyStack energy = in.isEmpty() ? recipe.getOutputEUt() : in;
        if (energy.isEmpty()) {
            return Component.translatable("frequencylens.machine.details.time", seconds);
        }
        return Component.translatable(in.isEmpty() ? "frequencylens.machine.details.generates" : "frequencylens.machine.details",
                number(energy.getTotalEU()), voltage(GTUtil.getTierByVoltage(energy.voltage())), seconds);
    }

    static String number(long value) {
        return String.format(Locale.ROOT, "%,d", value);
    }
}
