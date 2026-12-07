package net.blumonium.frequencylens.network;

import net.blumonium.frequencylens.menu.LensMenu;
import net.blumonium.frequencylens.scan.LensFilter;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/**
 * Client -> server: set the phantom filter of the lens menu that is currently open. Sent when an item or
 * fluid is dropped onto the slot from a recipe viewer (EMI), which holds nothing real to click with.
 */
public record SetFilterPacket(int containerId, @Nullable LensFilter filter) {

    public static void encode(SetFilterPacket packet, FriendlyByteBuf buf) {
        buf.writeVarInt(packet.containerId);
        buf.writeNullable(packet.filter, (b, filter) -> filter.write(b));
    }

    public static SetFilterPacket decode(FriendlyByteBuf buf) {
        return new SetFilterPacket(buf.readVarInt(), buf.readNullable(LensFilter::read));
    }

    public static void handle(SetFilterPacket packet, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        ServerPlayer player = context.getSender();
        context.enqueueWork(() -> {
            // Only accept it for the lens menu the player really has open. applyFilter ignores ids that
            // don't name a real item or fluid.
            if (player != null && player.containerMenu instanceof LensMenu menu
                    && menu.containerId == packet.containerId && menu.stillValid(player)) {
                menu.applyFilter(packet.filter);
                menu.broadcastChanges();
            }
        });
        context.setPacketHandled(true);
    }
}
