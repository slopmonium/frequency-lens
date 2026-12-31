package net.blumonium.frequencylens.client.multiblock;

import net.blumonium.frequencylens.item.LineLensItem;
import net.blumonium.frequencylens.network.HighlightTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** The blocks that hold back the line last watched with the Line Lens. Shown only while the lens is held. */
public final class LineState {
    public static final int COLOUR = 0xFF4A4A;

    @Nullable
    private static ResourceKey<Level> dimension;
    private static List<HighlightTarget> targets = List.of();

    private LineState() {
    }

    static void set(ResourceKey<Level> level, List<BlockPos> culprits) {
        dimension = level;
        targets = culprits.stream().distinct().map(pos -> new HighlightTarget(pos, null, 0)).toList();
    }

    public static void clear() {
        dimension = null;
        targets = List.of();
    }

    public static List<HighlightTarget> visibleTargets() {
        Minecraft minecraft = Minecraft.getInstance();
        return !targets.isEmpty() && minecraft.player != null && minecraft.level != null
                && minecraft.level.dimension().equals(dimension) && LineLensItem.isHeldBy(minecraft.player)
                ? targets : List.of();
    }
}
