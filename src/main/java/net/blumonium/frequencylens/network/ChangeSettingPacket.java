package net.blumonium.frequencylens.network;

import net.blumonium.frequencylens.menu.LensMenu;
import net.blumonium.frequencylens.settings.LensSetting;
import net.blumonium.frequencylens.settings.LensSettings;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Client -> server: set a lens setting (see {@link LensSetting}) on the lens whose menu is open. */
public record ChangeSettingPacket(int containerId, String setting, int value) {
    private static final int MAX_ID_LENGTH = 64;

    public static void encode(ChangeSettingPacket packet, FriendlyByteBuf buf) {
        buf.writeVarInt(packet.containerId);
        buf.writeUtf(packet.setting, MAX_ID_LENGTH);
        buf.writeVarInt(packet.value);
    }

    public static ChangeSettingPacket decode(FriendlyByteBuf buf) {
        return new ChangeSettingPacket(buf.readVarInt(), buf.readUtf(MAX_ID_LENGTH), buf.readVarInt());
    }

    public static void handle(ChangeSettingPacket packet, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        ServerPlayer player = context.getSender();
        context.enqueueWork(() -> {
            LensSetting setting = LensSettings.byId(packet.setting);
            // Only for the lens menu the player really has open, and only for settings that exist here.
            if (player != null && setting != null && setting.isAvailable()
                    && player.containerMenu instanceof LensMenu menu
                    && menu.containerId == packet.containerId && menu.stillValid(player)) {
                menu.changeSetting(setting, packet.value);
                menu.broadcastChanges();
            }
        });
        context.setPacketHandled(true);
    }
}
