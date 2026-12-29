package net.blumonium.frequencylens.multiblock;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * What stops a multiblock from forming.
 *
 * @param controller  the controller block
 * @param name        the multiblock's name
 * @param total       how many blocks need fixing; {@code fixes} may hold fewer (see {@link #MAX_FIXES})
 * @param expected    what belongs somewhere, referenced by index from the fixes
 * @param reasons     why a block breaks a rule, referenced by index from the fixes
 * @param fixes       the blocks to fix, nearest to the player first
 * @param options     blocks that could hold a missing part, when every block is otherwise right
 * @param optionLabel what the options could be replaced with; null without options
 * @param notes       problems with no single block to point at, such as a missing hatch
 */
public record StructureReport(BlockPos controller, Component name, int total, List<Expected> expected,
                              List<Component> reasons, List<Fix> fixes, List<BlockPos> options,
                              @Nullable Component optionLabel, List<Component> notes) {
    /** Keeps the packet small for huge multiblocks; the nearest blocks are sent and refreshed as they are fixed. */
    public static final int MAX_FIXES = 2048;

    public enum Kind {
        /** Nothing is there, but something should be. */
        MISSING,
        /** Another block is there. */
        WRONG,
        /** A block is where there should be air. */
        NOT_EMPTY,
        /** A fitting block that breaks a rule, such as mixed coils or one hatch too many. */
        RULE;

        private static final Kind[] VALUES = values();
    }

    /**
     * @param icon  a block that fits, or empty when unknown
     * @param label its name, with a hint when other blocks fit too
     * @param part  whether a hatch or bus fits as well
     */
    public record Expected(ItemStack icon, Component label, boolean part) {
    }

    /** One block to fix; {@code expected} and {@code reason} are indices into the report's lists, or -1. */
    public record Fix(BlockPos pos, Kind kind, int expected, int reason) {
    }

    @Nullable
    public Expected expected(Fix fix) {
        return fix.expected < 0 || fix.expected >= expected.size() ? null : expected.get(fix.expected);
    }

    @Nullable
    public Component reason(Fix fix) {
        return fix.reason < 0 || fix.reason >= reasons.size() ? null : reasons.get(fix.reason);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeBlockPos(controller);
        buf.writeComponent(name);
        buf.writeVarInt(total);
        buf.writeCollection(expected, (b, e) -> {
            b.writeItem(e.icon);
            b.writeComponent(e.label);
            b.writeBoolean(e.part);
        });
        buf.writeCollection(reasons, FriendlyByteBuf::writeComponent);
        buf.writeCollection(fixes, (b, f) -> {
            b.writeBlockPos(f.pos);
            b.writeByte(f.kind.ordinal());
            b.writeVarInt(f.expected + 1);
            b.writeVarInt(f.reason + 1);
        });
        buf.writeCollection(options, FriendlyByteBuf::writeBlockPos);
        buf.writeNullable(optionLabel, FriendlyByteBuf::writeComponent);
        buf.writeCollection(notes, FriendlyByteBuf::writeComponent);
    }

    public static StructureReport read(FriendlyByteBuf buf) {
        return new StructureReport(buf.readBlockPos(), buf.readComponent(), buf.readVarInt(),
                buf.readList(b -> new Expected(b.readItem(), b.readComponent(), b.readBoolean())),
                buf.readList(FriendlyByteBuf::readComponent),
                buf.readList(b -> new Fix(b.readBlockPos(), Kind.VALUES[Math.floorMod(b.readByte(), Kind.VALUES.length)],
                        b.readVarInt() - 1, b.readVarInt() - 1)),
                buf.readList(FriendlyByteBuf::readBlockPos),
                buf.readNullable(FriendlyByteBuf::readComponent),
                buf.readList(FriendlyByteBuf::readComponent));
    }
}
