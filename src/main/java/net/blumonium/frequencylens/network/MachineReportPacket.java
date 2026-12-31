package net.blumonium.frequencylens.network;

import net.blumonium.frequencylens.client.ClientPacketHandler;
import net.blumonium.frequencylens.multiblock.MachineReport;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server -> client: a report on a multiblock. One of a machine that isn't running opens the screen and is done. For
 * a running one, more follow every second until the client sends a {@link StopWatchPacket}.
 *
 * @param watch   which watch this belongs to, or 0 for none
 * @param seconds how long that has taken so far; 0 opens the screen, and later ones only update it
 * @param over    whether the watch ended by itself, so no more will come
 */
public record MachineReportPacket(MachineReport report, int watch, int seconds, boolean over) {

    /** A report that stands by itself. */
    public MachineReportPacket(MachineReport report) {
        this(report, 0, 0, true);
    }

    public static void encode(MachineReportPacket packet, FriendlyByteBuf buf) {
        packet.report.write(buf);
        buf.writeVarInt(packet.watch);
        buf.writeVarInt(packet.seconds);
        buf.writeBoolean(packet.over);
    }

    public static MachineReportPacket decode(FriendlyByteBuf buf) {
        return new MachineReportPacket(MachineReport.read(buf), buf.readVarInt(), buf.readVarInt(), buf.readBoolean());
    }

    public static void handle(MachineReportPacket packet, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        if (FMLEnvironment.dist.isClient()) {
            context.enqueueWork(() -> ClientPacketHandler.handleMachineReport(packet));
        }
        context.setPacketHandled(true);
    }
}
