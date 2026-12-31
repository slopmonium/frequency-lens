package net.blumonium.frequencylens.network;

import net.blumonium.frequencylens.FrequencyLens;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;

public final class LensNetwork {
    private static final String PROTOCOL = "9";

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            FrequencyLens.id("main"),
            () -> PROTOCOL,
            PROTOCOL::equals,
            PROTOCOL::equals);

    private static boolean registered;

    private LensNetwork() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        CHANNEL.registerMessage(0, HighlightPacket.class,
                HighlightPacket::encode,
                HighlightPacket::decode,
                HighlightPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(1, SetFilterPacket.class,
                SetFilterPacket::encode,
                SetFilterPacket::decode,
                SetFilterPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(2, ChangeSettingPacket.class,
                ChangeSettingPacket::encode,
                ChangeSettingPacket::decode,
                ChangeSettingPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(3, ActivityPacket.class,
                ActivityPacket::encode,
                ActivityPacket::decode,
                ActivityPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(4, StructurePacket.class,
                StructurePacket::encode,
                StructurePacket::decode,
                StructurePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(5, MachineReportPacket.class,
                MachineReportPacket::encode,
                MachineReportPacket::decode,
                MachineReportPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(6, StopWatchPacket.class,
                StopWatchPacket::encode,
                StopWatchPacket::decode,
                StopWatchPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(7, LineReportPacket.class,
                LineReportPacket::encode,
                LineReportPacket::decode,
                LineReportPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void sendToServer(Object packet) {
        CHANNEL.sendToServer(packet);
    }

    public static void sendTo(ServerPlayer player, Object packet) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }
}
