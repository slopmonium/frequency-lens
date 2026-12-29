package net.blumonium.frequencylens.network;

import net.blumonium.frequencylens.client.ClientPacketHandler;
import net.blumonium.frequencylens.multiblock.StructureReport;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/** Server -> client: the blocks of an incomplete multiblock to highlight, or null to clear them. */
public record StructurePacket(@Nullable StructureReport report) {
    public static final StructurePacket CLEAR = new StructurePacket(null);

    public static void encode(StructurePacket packet, FriendlyByteBuf buf) {
        buf.writeNullable(packet.report, (b, report) -> report.write(b));
    }

    public static StructurePacket decode(FriendlyByteBuf buf) {
        return new StructurePacket(buf.readNullable(StructureReport::read));
    }

    public static void handle(StructurePacket packet, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        if (FMLEnvironment.dist.isClient()) {
            context.enqueueWork(() -> ClientPacketHandler.handleStructure(packet));
        }
        context.setPacketHandled(true);
    }
}
