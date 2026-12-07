package net.blumonium.frequencylens.network;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import org.jetbrains.annotations.Nullable;

/** Something to outline: a whole block, or a cover on one face of it. */
public record HighlightTarget(BlockPos pos, @Nullable Direction face) {

    public static void write(FriendlyByteBuf buf, HighlightTarget target) {
        buf.writeBlockPos(target.pos);
        buf.writeByte(target.face == null ? -1 : target.face.get3DDataValue());
    }

    public static HighlightTarget read(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        int face = buf.readByte();
        return new HighlightTarget(pos, face < 0 || face > 5 ? null : Direction.from3DDataValue(face));
    }
}
