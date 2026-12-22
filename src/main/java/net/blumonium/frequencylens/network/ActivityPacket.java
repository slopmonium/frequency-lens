package net.blumonium.frequencylens.network;

import net.blumonium.frequencylens.client.ClientPacketHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Supplier;

/**
 * Server -> client: the highlighted storages with recent activity, replacing the previous list. Storages not
 * listed have had none.
 */
public record ActivityPacket(List<Entry> entries) {

    /**
     * @param face  for a cover, the face it is on; null for a whole block
     * @param flags {@code ActivityTracker.IN} and/or {@code ActivityTracker.OUT}
     */
    public record Entry(BlockPos pos, @Nullable Direction face, int flags) {
        static void write(FriendlyByteBuf buf, Entry entry) {
            buf.writeBlockPos(entry.pos);
            buf.writeByte(entry.face == null ? -1 : entry.face.get3DDataValue());
            buf.writeByte(entry.flags);
        }

        static Entry read(FriendlyByteBuf buf) {
            BlockPos pos = buf.readBlockPos();
            int face = buf.readByte();
            int flags = buf.readByte();
            return new Entry(pos, face < 0 || face > 5 ? null : Direction.from3DDataValue(face), flags);
        }
    }

    public static void encode(ActivityPacket packet, FriendlyByteBuf buf) {
        buf.writeCollection(packet.entries, Entry::write);
    }

    public static ActivityPacket decode(FriendlyByteBuf buf) {
        return new ActivityPacket(buf.readList(Entry::read));
    }

    public static void handle(ActivityPacket packet, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        if (FMLEnvironment.dist.isClient()) {
            context.enqueueWork(() -> ClientPacketHandler.handleActivity(packet));
        }
        context.setPacketHandled(true);
    }
}
