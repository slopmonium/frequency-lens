package net.blumonium.frequencylens.line;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** What moves things between nodes: a network of pipes, or a block that hands them to the one next to it. */
public final class LineLink {
    public final ItemStack icon;
    public final Component name;
    public final boolean piped;
    public final List<Ending> endings = new ArrayList<>();

    LineLink(ItemStack icon, Component name, boolean piped) {
        this.icon = icon;
        this.name = name;
        this.piped = piped;
    }

    /**
     * Where a link meets a node.
     *
     * @param at     the block that does the moving there
     * @param source whether the node gives to the link, rather than getting from it
     * @param limit  the most that can be moved there, in items or millibuckets a second; 0 when not known
     * @param against what moved there the other way than {@code source} says, as some blocks do so whatever the
     *                pipe's setting is; null where that can't be
     */
    public record Ending(LineNode node, BlockPos at, boolean source, boolean fluid, double limit, @Nullable Tally against) {
        Ending(LineNode node, BlockPos at, boolean source, boolean fluid, double limit) {
            this(node, at, source, fluid, limit, null);
        }

        /** Whether things really went both ways. */
        boolean isBothWays() {
            return against != null && against.of(stuff -> stuff.isFluid() == fluid) > 0;
        }
    }
}
