package net.blumonium.frequencylens.network;

import net.blumonium.frequencylens.line.LineWatcher;
import net.blumonium.frequencylens.multiblock.MachineWatcher;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Client -> server: the player closed the screen of this watch. */
public record StopWatchPacket(int watch) {

    public static void encode(StopWatchPacket packet, FriendlyByteBuf buf) {
        buf.writeVarInt(packet.watch);
    }

    public static StopWatchPacket decode(FriendlyByteBuf buf) {
        return new StopWatchPacket(buf.readVarInt());
    }

    public static void handle(StopWatchPacket packet, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        ServerPlayer player = context.getSender();
        context.enqueueWork(() -> {
            if (player != null) {
                // Their numbers never overlap, so only one of these knows it.
                MachineWatcher.stop(player, packet.watch);
                LineWatcher.stop(player, packet.watch);
            }
        });
        context.setPacketHandled(true);
    }
}
