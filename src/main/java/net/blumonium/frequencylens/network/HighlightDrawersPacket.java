package net.blumonium.frequencylens.network;

import net.blumonium.frequencylens.client.ClientPacketHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;

import java.util.List;
import java.util.function.Supplier;

/**
 * Server -> client: an update for one highlight channel.
 *
 * @param key       the frequency (FREQUENCY) or the filter item's registry id (ITEM_SEARCH)
 * @param groups    number of distinct frequencies among {@code positions}
 * @param positions drawer positions to outline
 */
public record HighlightDrawersPacket(HighlightChannel channel, Status status, String key, int groups,
                                     List<BlockPos> positions) {
    /** Hard cap so a pathological world can't produce an oversized packet. */
    public static final int MAX_POSITIONS = 4096;

    public enum Status {
        SEARCHING,
        RESULT,
        CLEAR
    }

    public static HighlightDrawersPacket searching(HighlightChannel channel, String key) {
        return new HighlightDrawersPacket(channel, Status.SEARCHING, key, 0, List.of());
    }

    public static HighlightDrawersPacket clear(HighlightChannel channel) {
        return new HighlightDrawersPacket(channel, Status.CLEAR, "", 0, List.of());
    }

    public static void encode(HighlightDrawersPacket packet, FriendlyByteBuf buf) {
        buf.writeEnum(packet.channel);
        buf.writeEnum(packet.status);
        buf.writeUtf(packet.key);
        buf.writeVarInt(packet.groups);
        buf.writeCollection(packet.positions, FriendlyByteBuf::writeBlockPos);
    }

    public static HighlightDrawersPacket decode(FriendlyByteBuf buf) {
        HighlightChannel channel = buf.readEnum(HighlightChannel.class);
        Status status = buf.readEnum(Status.class);
        String key = buf.readUtf();
        int groups = buf.readVarInt();
        List<BlockPos> positions = buf.readList(FriendlyByteBuf::readBlockPos);
        return new HighlightDrawersPacket(channel, status, key, groups, positions);
    }

    public static void handle(HighlightDrawersPacket packet, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        if (FMLEnvironment.dist.isClient()) {
            context.enqueueWork(() -> ClientPacketHandler.handleHighlight(packet));
        }
        context.setPacketHandled(true);
    }
}
