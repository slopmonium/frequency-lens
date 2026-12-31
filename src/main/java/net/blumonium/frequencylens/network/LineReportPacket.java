package net.blumonium.frequencylens.network;

import net.blumonium.frequencylens.client.ClientPacketHandler;
import net.blumonium.frequencylens.line.LineReport;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server -> client: what is known about a line by now. More follow every second until the client sends a
 * {@link StopWatchPacket}.
 *
 * @param watch   which watch this belongs to
 * @param seconds how long that has taken so far; 0 opens the screen, and later ones only update it
 * @param over    whether the watch ended by itself, so no more will come
 */
public record LineReportPacket(LineReport report, int watch, int seconds, boolean over) {

    public static void encode(LineReportPacket packet, FriendlyByteBuf buf) {
        packet.report.write(buf);
        buf.writeVarInt(packet.watch);
        buf.writeVarInt(packet.seconds);
        buf.writeBoolean(packet.over);
    }

    public static LineReportPacket decode(FriendlyByteBuf buf) {
        return new LineReportPacket(LineReport.read(buf), buf.readVarInt(), buf.readVarInt(), buf.readBoolean());
    }

    public static void handle(LineReportPacket packet, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        if (FMLEnvironment.dist.isClient()) {
            context.enqueueWork(() -> ClientPacketHandler.handleLineReport(packet));
        }
        context.setPacketHandled(true);
    }
}
