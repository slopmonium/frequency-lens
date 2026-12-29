package net.blumonium.frequencylens.compat.gtceu.multiblock;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.IRecipeHandler;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeHandlerGroup;
import com.gregtechceu.gtceu.api.machine.trait.RecipeHandlerGroupColor;
import com.gregtechceu.gtceu.api.machine.trait.RecipeHandlerGroupDistinctness;
import com.gregtechceu.gtceu.api.machine.trait.RecipeHandlerList;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** What a multiblock's input hatches hold, split up the way GregTech combines them for a recipe. */
final class Hatches {
    /** Everything held, whatever bus it is in. */
    final Group all = new Group();
    /** The sets of buses GregTech tries: plain ones, each colour, and each distinct bus with the plain ones. */
    final List<Group> groups = new ArrayList<>();

    Hatches(WorkableMultiblockMachine machine) {
        List<RecipeHandlerList> shared = new ArrayList<>();
        Map<RecipeHandlerGroup, List<RecipeHandlerList>> coloured = new LinkedHashMap<>();
        List<RecipeHandlerList> distinct = new ArrayList<>();
        // A pattern buffer lists its shared slots again with every pattern, so each handler counts once.
        Set<Object> counted = Collections.newSetFromMap(new IdentityHashMap<>());
        for (RecipeHandlerList list : machine.getCapabilitiesForIO(IO.IN)) {
            all.add(list, counted);
            RecipeHandlerGroup group = list.getGroup();
            if (list.doesCapabilityBypassDistinct() || group == RecipeHandlerGroupDistinctness.BYPASS_DISTINCT) {
                shared.add(list);
            } else if (group == RecipeHandlerGroupDistinctness.BUS_DISTINCT) {
                distinct.add(list);
            } else if (group instanceof RecipeHandlerGroupColor && !group.equals(RecipeHandlerGroupColor.UNDYED)) {
                coloured.computeIfAbsent(group, g -> new ArrayList<>()).add(list);
            } else {
                shared.add(list);
            }
        }
        addGroup(shared);
        coloured.values().forEach(this::addGroup);
        for (RecipeHandlerList list : distinct) {
            List<RecipeHandlerList> lists = new ArrayList<>(shared);
            lists.add(list);
            addGroup(lists);
        }
        if (groups.isEmpty()) {
            groups.add(all);
        }
    }

    private void addGroup(List<RecipeHandlerList> lists) {
        Group group = new Group();
        Set<Object> counted = Collections.newSetFromMap(new IdentityHashMap<>());
        lists.forEach(list -> group.add(list, counted));
        if (!group.held.isEmpty() && groups.stream().noneMatch(group::holdsTheSame)) {
            groups.add(group);
        }
    }

    /** Whether there is nothing but circuits, which stay in place between recipes. */
    boolean isEmpty() {
        return all.held.stream().allMatch(held -> held.circuit);
    }

    private static final class Held {
        final Object stack;
        final boolean circuit;
        long amount;

        Held(Object stack, long amount) {
            this.stack = stack;
            this.amount = amount;
            this.circuit = stack instanceof ItemStack item && IntCircuitBehaviour.isIntegratedCircuit(item);
        }

        boolean isSame(Object other) {
            return stack instanceof ItemStack a && other instanceof ItemStack b && ItemStack.isSameItemSameTags(a, b)
                    || stack instanceof FluidStack c && other instanceof FluidStack d && c.isFluidEqual(d);
        }
    }

    static final class Group {
        private final List<Held> held = new ArrayList<>();

        private void add(RecipeHandlerList list, Set<Object> counted) {
            for (RecipeCapability<?> cap : List.of(ItemRecipeCapability.CAP, FluidRecipeCapability.CAP)) {
                for (IRecipeHandler<?> handler : list.getCapability(cap)) {
                    if (!counted.add(handler)) {
                        continue;
                    }
                    for (Object content : handler.getContents()) {
                        if (content instanceof ItemStack stack && !stack.isEmpty()) {
                            add(stack, stack.getCount());
                        } else if (content instanceof FluidStack stack && !stack.isEmpty()) {
                            add(stack, stack.getAmount());
                        }
                    }
                }
            }
        }

        private void add(Object stack, long amount) {
            for (Held entry : held) {
                if (entry.isSame(stack)) {
                    entry.amount += amount;
                    return;
                }
            }
            held.add(new Held(stack, amount));
        }

        /** Empty pattern slots all come down to the same shared contents. */
        private boolean holdsTheSame(Group other) {
            if (held.size() != other.held.size()) {
                return false;
            }
            for (int i = 0; i < held.size(); i++) {
                if (held.get(i).amount != other.held.get(i).amount || !held.get(i).isSame(other.held.get(i).stack)) {
                    return false;
                }
            }
            return true;
        }

        /** The number of different things held, with circuits counting half (see {@link Need#weight()}). */
        double weight() {
            double weight = 0;
            for (Held entry : held) {
                weight += entry.circuit ? 0.5 : 1;
            }
            return weight;
        }

        boolean holds(Need need) {
            for (Held entry : held) {
                if (need.accepts(entry.stack)) {
                    return true;
                }
            }
            return false;
        }

        long available(Need need) {
            return supply().take(need);
        }

        Supply supply() {
            long[] left = new long[held.size()];
            for (int i = 0; i < left.length; i++) {
                left[i] = held.get(i).amount;
            }
            return new Supply(left);
        }

        /** The group's contents while a recipe's ingredients are taken from it one by one. */
        final class Supply {
            private final long[] left;

            private Supply(long[] left) {
                this.left = left;
            }

            /** Takes what the ingredient needs, as far as it is there, and returns how much there was. */
            long take(Need need) {
                long found = 0;
                long toTake = need.amount();
                for (int i = 0; i < left.length; i++) {
                    if (left[i] > 0 && need.accepts(held.get(i).stack)) {
                        found += left[i];
                        long taken = Math.min(toTake, left[i]);
                        left[i] -= taken;
                        toTake -= taken;
                    }
                }
                return found;
            }
        }
    }
}
