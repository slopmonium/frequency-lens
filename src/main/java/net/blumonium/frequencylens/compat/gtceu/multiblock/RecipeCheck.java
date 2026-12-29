package net.blumonium.frequencylens.compat.gtceu.multiblock;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.IDataAccessHatch;
import com.gregtechceu.gtceu.api.capability.IEnergyContainer;
import com.gregtechceu.gtceu.api.capability.recipe.CWURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.machine.feature.IOverclockMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMaintenanceMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMufflerMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IRotorHolderMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.CoilWorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.steam.SteamEnergyRecipeHandler;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.ActionResult;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.RecipeCondition;
import com.gregtechceu.gtceu.api.recipe.RecipeFailureReason;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.EnergyStack;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.AssemblyLineMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.CleanroomMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.DistillationTowerMachine;
import com.gregtechceu.gtceu.common.recipe.condition.ResearchCondition;
import com.gregtechceu.gtceu.config.ConfigHolder;
import net.blumonium.frequencylens.FrequencyLens;
import net.blumonium.frequencylens.multiblock.MachineReport;
import net.blumonium.frequencylens.multiblock.MachineReport.Icon;
import net.blumonium.frequencylens.multiblock.MachineReport.Problem;
import net.blumonium.frequencylens.multiblock.MachineReport.RecipeMatch;
import net.blumonium.frequencylens.multiblock.MachineReport.Slot;
import net.blumonium.frequencylens.multiblock.MachineReport.SlotState;
import net.blumonium.frequencylens.multiblock.MultiblockInspector.MachineResult;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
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

    RecipeCheck() throws ReflectiveOperationException {
        matchRecipe = RecipeLogic.class.getDeclaredMethod("matchRecipe", GTRecipe.class);
        matchRecipe.setAccessible(true);
        cleanAmount = CleanroomMachine.class.getDeclaredField("cleanAmount");
        cleanAmount.setAccessible(true);
    }

    MachineResult check(IMultiController controller, Component name) {
        List<Problem> problems = machineProblems(controller);
        ItemStack icon = new ItemStack(controller.self().getBlockState().getBlock());
        if (controller instanceof CleanroomMachine room) {
            return cleanroom(room, icon, name, problems);
        }
        if (!(controller instanceof WorkableMultiblockMachine machine) || machine.getRecipeTypes() == null
                || machine.getRecipeTypes().length == 0) {
            return problems.isEmpty()
                    ? message("message.frequencylens.multiblock.no_recipes", ChatFormatting.GREEN, name)
                    : MachineResult.report(new MachineReport(icon, name,
                    Component.translatable("frequencylens.machine.status.problem"), problems, List.of(),
                    Component.empty()));
        }

        RecipeLogic logic = machine.getRecipeLogic();
        GTRecipe current = logic.getLastRecipe();
        if (logic.isWorking() && current != null) {
            return message("message.frequencylens.multiblock.running", ChatFormatting.GREEN, name,
                    title(current), (int) (logic.getProgressPercent() * 100));
        }
        Problem dynamo = dynamoProblem(machine, current);
        if (dynamo != null) {
            problems.add(0, dynamo);
        }
        boolean off = logic.isSuspend() || !logic.isWorkingEnabled();
        if (off) {
            problems.add(0, Problem.of(Component.translatable("frequencylens.machine.problem.off")));
        }

        long start = System.nanoTime();
        Hatches hatches = new Hatches(machine);
        Component status;
        Component hint = Component.empty();
        List<RecipeMatch> recipes;
        if (current != null && (logic.isWaiting() || logic.getProgress() > 0)) {
            // Its ingredients are used up already; something it needs every tick ran out.
            Component reason = logic.getWaitingReason();
            status = reason == null || reason.getString().isBlank()
                    ? Component.translatable("frequencylens.machine.status.paused")
                    : Component.translatable("frequencylens.machine.status.waiting", reason);
            recipes = List.of(explain(machine, new Candidate(current, machine.getRecipeType(), hatches.all, 1), hatches, true, false));
        } else {
            List<Candidate> candidates = search(machine, hatches);
            status = Component.translatable(off ? "frequencylens.machine.status.off"
                    : hatches.isEmpty() ? "frequencylens.machine.status.empty" : "frequencylens.machine.status.idle");
            if (candidates.isEmpty() && logic.getLastOriginRecipe() != null) {
                candidates = List.of(new Candidate(logic.getLastOriginRecipe(), logic.getLastOriginRecipe().recipeType,
                        hatches.all, 0));
                status = Component.translatable("frequencylens.machine.status.last_recipe");
            }
            recipes = candidates.stream().map(candidate -> explain(machine, candidate, hatches, false, dynamo != null)).toList();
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

    private static final String[] MAINTENANCE_TOOLS =
            {"wrench", "screwdriver", "soft_mallet", "hard_hammer", "wire_cutter", "crowbar"};

    private static List<Problem> machineProblems(IMultiController controller) {
        List<Problem> problems = new ArrayList<>();
        for (IMultiPart part : controller.getParts()) {
            Icon icon = Icon.of(new ItemStack(part.self().getBlockState().getBlock()));
            if (part instanceof IMaintenanceMachine maintenance && maintenance.hasMaintenanceProblems()
                    && ConfigHolder.INSTANCE.machines.enableMaintenance) {
                MutableComponent tools = Component.empty();
                int missing = 0;
                for (int i = 0; i < MAINTENANCE_TOOLS.length; i++) {
                    if ((maintenance.getMaintenanceProblems() >> i & 1) == 0) {
                        tools.append(missing++ == 0 ? "" : ", ")
                                .append(Component.translatable("frequencylens.tool." + MAINTENANCE_TOOLS[i]));
                    }
                }
                problems.add(new Problem(icon, Component.translatable("frequencylens.machine.problem.maintenance", tools)));
            } else if (part instanceof IMufflerMachine muffler && !muffler.isFrontFaceFree()) {
                problems.add(new Problem(icon, Component.translatable("frequencylens.machine.problem.muffler")));
            } else if (part instanceof IRotorHolderMachine rotor) {
                if (!rotor.hasRotor()) {
                    problems.add(new Problem(icon, Component.translatable("frequencylens.machine.problem.no_rotor")));
                } else if (!rotor.isFrontFaceFree()) {
                    problems.add(new Problem(icon, Component.translatable("frequencylens.machine.problem.rotor_blocked")));
                }
            }
        }
        return problems;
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
        Icon icon = Icon.NONE;
        for (IMultiPart part : machine.getParts()) {
            Block block = part.self().getBlockState().getBlock();
            if (PartNames.isDynamo(block)) {
                icon = Icon.of(new ItemStack(block));
                break;
            }
        }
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

    private static List<Candidate> search(WorkableMultiblockMachine machine, Hatches hatches) {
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
            type.getLookup().getLookup().getRecipes(false).forEach(consider);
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

    private RecipeMatch explain(WorkableMultiblockMachine machine, Candidate candidate, Hatches hatches, boolean started,
                                boolean dynamoFull) {
        GTRecipe recipe = candidate.recipe;
        List<Problem> problems = new ArrayList<>();
        if (candidate.type != machine.getRecipeType()) {
            problems.add(Problem.of(Component.translatable("frequencylens.machine.problem.mode", modeName(candidate.type))));
        }
        List<Slot> inputs = inputs(candidate, hatches, started, problems);
        List<Slot> outputs = outputs(machine, recipe, started, problems);
        power(machine, recipe, problems);
        otherInputs(machine, recipe, started, problems);
        conditions(machine, recipe, problems);
        if (problems.isEmpty() && !started && !dynamoFull) { // GregTech's reason would only be the dynamo again
            verdict(machine, recipe, problems);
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

    private static List<Slot> outputs(WorkableMultiblockMachine machine, GTRecipe original, boolean started,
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
                if (started) {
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
        List<IFluidHandler> hatches = tower.getFluidOutputs();
        if (hatches == null || tower.canVoidRecipeOutputs(FluidRecipeCapability.CAP)) {
            return true;
        }
        IFluidHandler hatch = recipe.getOutputContents(FluidRecipeCapability.CAP).size() == 1 && tower.getFirstValid() != null
                && hatches.size() == 1 ? tower.getFirstValid() : index < hatches.size() ? hatches.get(index) : null;
        FluidStack fluid = made.icon().fluid().copy();
        if (hatch == null || fluid.isEmpty()) {
            return true; // GregTech drops what a short tower has no layer for
        }
        fluid.setAmount((int) made.amount());
        int filled = hatch instanceof NotifiableFluidTank tank
                ? tank.fillInternal(fluid, IFluidHandler.FluidAction.SIMULATE)
                : hatch.fill(fluid, IFluidHandler.FluidAction.SIMULATE);
        return filled >= fluid.getAmount();
    }

    private static boolean voltageTooLow(WorkableMultiblockMachine machine, GTRecipe recipe) {
        return machine instanceof IOverclockMachine overclock && !recipe.getInputEUt().isEmpty()
                && RecipeHelper.getRecipeEUtTier(recipe) > overclock.getMaxOverclockTier();
    }

    private static void power(WorkableMultiblockMachine machine, GTRecipe recipe, List<Problem> problems) {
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
            int tier = ((IOverclockMachine) machine).getMaxOverclockTier();
            problems.add(Problem.of(Component.translatable("frequencylens.machine.problem.voltage",
                    voltage(RecipeHelper.getRecipeEUtTier(recipe)), voltage(tier))));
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

    private static Component voltage(int tier) {
        return Component.literal(GTValues.VN[Math.max(0, Math.min(GTValues.VN.length - 1, tier))]);
    }

    /** Computation, and whatever kinds of input an add-on brings. */
    private static void otherInputs(WorkableMultiblockMachine machine, GTRecipe recipe, boolean started,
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
                            ? Component.translatable("frequencylens.machine.problem.computation")
                            : Component.translatable("frequencylens.machine.problem.other_input", cap.getName())));
                }
            }
        }
    }

    private static void conditions(WorkableMultiblockMachine machine, GTRecipe recipe, List<Problem> problems) {
        RecipeLogic logic = machine.getRecipeLogic();
        Map<Object, List<RecipeCondition<?>>> anyOf = new LinkedHashMap<>();
        for (RecipeCondition<?> condition : recipe.conditions) {
            if (condition instanceof ResearchCondition) {
                if (!hasResearch(machine, recipe)) {
                    problems.add(Problem.of(Component.translatable("frequencylens.machine.problem.research")));
                }
            } else if (condition.isOr()) {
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

    private static boolean hasResearch(WorkableMultiblockMachine machine, GTRecipe recipe) {
        for (IMultiPart part : machine.getParts()) {
            if (part instanceof IDataAccessHatch hatch && (hatch.isCreative() || hatch.isRecipeAvailable(recipe))) {
                return true;
            }
        }
        return false;
    }

    /** Nothing found so far: pass on GregTech's own reason, or say the recipe should start. */
    private void verdict(WorkableMultiblockMachine machine, GTRecipe recipe, List<Problem> problems) {
        RecipeLogic logic = machine.getRecipeLogic();
        ActionResult match;
        try {
            match = (ActionResult) matchRecipe.invoke(logic, recipe);
        } catch (IllegalAccessException | InvocationTargetException e) {
            FrequencyLens.LOGGER.debug("Could not match recipe {}", recipe.id, e);
            match = ActionResult.SUCCESS;
        }
        if (!match.isSuccess()) {
            if (machine instanceof AssemblyLineMachine && ConfigHolder.INSTANCE.machines.orderedAssemblyLineItems) {
                problems.add(Problem.of(Component.translatable("frequencylens.machine.problem.order")));
                return;
            }
            Component reason = match.reasonComponent();
            problems.add(Problem.of(reason.getString().isBlank()
                    ? Component.translatable("frequencylens.machine.problem.unknown")
                    : Component.translatable("frequencylens.machine.problem.gregtech", reason)));
            return;
        }
        RecipeFailureReason reason = logic.getFailureReasonMap().get(recipe);
        if (reason != null && reason.component() != null && !isGeneric(reason.component())) {
            problems.add(Problem.of(Component.translatable("frequencylens.machine.problem.gregtech", reason.component())));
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
                number(energy.getTotalEU()), voltage(com.gregtechceu.gtceu.utils.GTUtil.getTierByVoltage(energy.voltage())), seconds);
    }

    static String number(long value) {
        return String.format(Locale.ROOT, "%,d", value);
    }
}
