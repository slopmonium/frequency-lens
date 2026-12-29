package net.blumonium.frequencylens.compat.gtceu.multiblock;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** The size of a multiblock that GregTech measures in the world, as it is being built. */
interface SizePlan {
    /** GregTech's pattern for that size. */
    StructureCheck.Layout layout();

    /** What is wrong with the size itself. */
    List<Component> notes();

    /** A block that makes GregTech measure some other size. */
    @Nullable
    BlockPos falseFloor();
}
