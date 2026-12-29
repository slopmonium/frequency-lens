package net.blumonium.frequencylens.client.multiblock;

import net.blumonium.frequencylens.item.MultiblockLensItem;
import net.blumonium.frequencylens.multiblock.StructureReport;
import net.blumonium.frequencylens.network.HighlightTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** The incomplete multiblock last checked with the Multiblock Lens. Shown only while the lens is held. */
public final class StructureState {
    /** Highlight groups, which are also the indices into {@link #COLOURS}. */
    public static final int MISSING = 0;
    public static final int WRONG = 1;
    public static final int OPTION = 2;
    public static final int[] COLOURS = {0xFFC72E, 0xFF4A4A, 0x4FA8FF};

    @Nullable
    private static StructureReport report;
    @Nullable
    private static ResourceKey<Level> dimension;
    private static List<HighlightTarget> targets = List.of();

    private StructureState() {
    }

    public static void set(ResourceKey<Level> level, @Nullable StructureReport newReport) {
        report = newReport;
        dimension = level;
        targets = List.of();
        if (newReport == null) {
            return;
        }
        List<HighlightTarget> list = new ArrayList<>();
        for (StructureReport.Fix fix : newReport.fixes()) {
            list.add(new HighlightTarget(fix.pos(), null, group(fix)));
        }
        for (BlockPos pos : newReport.options()) {
            list.add(new HighlightTarget(pos, null, OPTION));
        }
        targets = List.copyOf(list);
    }

    public static void clear() {
        report = null;
        dimension = null;
        targets = List.of();
    }

    public static int group(StructureReport.Fix fix) {
        return fix.kind() == StructureReport.Kind.MISSING ? MISSING : WRONG;
    }

    /** What to show right now, or null. */
    @Nullable
    public static StructureReport visible() {
        Minecraft minecraft = Minecraft.getInstance();
        return report != null && minecraft.player != null && minecraft.level != null
                && minecraft.level.dimension().equals(dimension) && MultiblockLensItem.isHeldBy(minecraft.player)
                ? report : null;
    }

    public static List<HighlightTarget> visibleTargets() {
        return visible() == null ? List.of() : targets;
    }
}
