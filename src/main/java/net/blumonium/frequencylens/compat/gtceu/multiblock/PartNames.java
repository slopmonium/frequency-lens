package net.blumonium.frequencylens.compat.gtceu.multiblock;

import com.gregtechceu.gtceu.api.block.IMachineBlock;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** The blocks a position in a pattern accepts, and what to call them. */
final class PartNames {
    /** GregTech's kinds of hatch and bus. */
    private static final List<PartAbility> ABILITIES = abilities();

    private static final List<PartAbility> DYNAMOS = List.of(PartAbility.OUTPUT_ENERGY, PartAbility.OUTPUT_ENERGY_2A,
            PartAbility.OUTPUT_ENERGY_4A, PartAbility.OUTPUT_ENERGY_16A, PartAbility.OUTPUT_LASER,
            PartAbility.SUBSTATION_OUTPUT_ENERGY);

    private PartNames() {
    }

    /**
     * The solid blocks GregTech lists for a predicate. They come as LDLib BlockInfos, a class that GregTech
     * 1.7.1 and 1.7.2 take from different packages, so it must not be named here.
     */
    static List<Block> candidates(SimplePredicate predicate) {
        Supplier<?> supplier = predicate.candidates;
        Object[] infos = supplier == null ? null : (Object[]) supplier.get();
        if (infos == null || infos.length == 0) {
            return List.of();
        }
        List<Block> blocks = new ArrayList<>();
        try {
            Method getBlockState = infos.getClass().getComponentType().getMethod("getBlockState");
            for (Object info : infos) {
                BlockState state = info == null ? null : (BlockState) getBlockState.invoke(info);
                if (state != null && !state.isAir()) {
                    blocks.add(state.getBlock());
                }
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not read the blocks of a multiblock pattern", e);
        }
        return blocks;
    }

    static boolean isPart(List<Block> candidates) {
        return !candidates.isEmpty() && candidates.get(0) instanceof IMachineBlock;
    }

    static boolean isDynamo(Block block) {
        return DYNAMOS.stream().anyMatch(kind -> kind.isApplicable(block));
    }

    static boolean isEnergyHatch(Block block) {
        return PartAbility.INPUT_ENERGY.isApplicable(block) || PartAbility.INPUT_LASER.isApplicable(block);
    }

    /** Hatches come in a tier each, so they go by their kind; anything else by its first candidate. */
    static Component label(List<Block> candidates) {
        if (candidates.isEmpty()) {
            return Component.translatable("frequencylens.multiblock.something");
        }
        Component first = candidates.get(0).getName();
        PartAbility kind = candidates.size() > 1 && isPart(candidates) ? kind(candidates) : null;
        return kind == null ? first
                : Component.translatableWithFallback("frequencylens.part." + kind.getName(), first.getString());
    }

    /** The narrowest kind that all the blocks belong to. */
    private static PartAbility kind(List<Block> blocks) {
        PartAbility narrowest = null;
        for (PartAbility ability : ABILITIES) {
            if ((narrowest == null || ability.getAllBlocks().size() < narrowest.getAllBlocks().size())
                    && ability.getAllBlocks().containsAll(blocks)) {
                narrowest = ability;
            }
        }
        return narrowest;
    }

    private static List<PartAbility> abilities() {
        List<PartAbility> abilities = new ArrayList<>();
        for (Field field : PartAbility.class.getFields()) {
            if (Modifier.isStatic(field.getModifiers()) && field.getType() == PartAbility.class) {
                try {
                    abilities.add((PartAbility) field.get(null));
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException(e);
                }
            }
        }
        return abilities;
    }
}
