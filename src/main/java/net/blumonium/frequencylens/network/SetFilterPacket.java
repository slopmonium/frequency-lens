package net.blumonium.frequencylens.network;

import net.blumonium.frequencylens.menu.LensMenu;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Client -> server: set the phantom filter slot of the lens menu that is currently open. Sent when an
 * item is dropped onto the slot from a recipe viewer (EMI), which holds no real item to click with.
 */
public record SetFilterPacket(int containerId, ItemStack stack) {

    public static void encode(SetFilterPacket packet, FriendlyByteBuf buf) {
        buf.writeVarInt(packet.containerId);
        buf.writeItem(packet.stack);
    }

    public static SetFilterPacket decode(FriendlyByteBuf buf) {
        return new SetFilterPacket(buf.readVarInt(), buf.readItem());
    }

    public static void handle(SetFilterPacket packet, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        ServerPlayer player = context.getSender();
        context.enqueueWork(() -> {
            // Only accept it for the lens menu the player really has open.
            if (player != null && player.containerMenu instanceof LensMenu menu
                    && menu.containerId == packet.containerId && menu.stillValid(player)) {
                menu.applyFilter(packet.stack);
                menu.broadcastChanges();
            }
        });
        context.setPacketHandled(true);
    }
}
