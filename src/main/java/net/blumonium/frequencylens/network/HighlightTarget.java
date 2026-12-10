package net.blumonium.frequencylens.network;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import org.jetbrains.annotations.Nullable;

/**
 * Something to outline: a whole block, or a cover on one face of it.
 *
 * @param group index into the packet's frequency list: which frequency this storage is on
 */
public record HighlightTarget(BlockPos pos, @Nullable Direction face, int group) {

    public static void write(FriendlyByteBuf buf, HighlightTarget target) {
        buf.writeBlockPos(target.pos);
        buf.writeByte(target.face == null ? -1 : target.face.get3DDataValue());
        buf.writeVarInt(target.group);
    }

    public static HighlightTarget read(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        int face = buf.readByte();
        int group = buf.readVarInt();
        return new HighlightTarget(pos, face < 0 || face > 5 ? null : Direction.from3DDataValue(face), group);
    }
}
