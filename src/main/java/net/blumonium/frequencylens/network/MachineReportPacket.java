package net.blumonium.frequencylens.network;

import net.blumonium.frequencylens.client.ClientPacketHandler;
import net.blumonium.frequencylens.multiblock.MachineReport;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server -> client: open the screen saying why a multiblock isn't running. */
public record MachineReportPacket(MachineReport report) {

    public static void encode(MachineReportPacket packet, FriendlyByteBuf buf) {
        packet.report.write(buf);
    }

    public static MachineReportPacket decode(FriendlyByteBuf buf) {
        return new MachineReportPacket(MachineReport.read(buf));
    }

    public static void handle(MachineReportPacket packet, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        if (FMLEnvironment.dist.isClient()) {
            context.enqueueWork(() -> ClientPacketHandler.handleMachineReport(packet));
        }
        context.setPacketHandled(true);
    }
}
