package net.blumonium.frequencylens.network;

import net.blumonium.frequencylens.client.ClientPacketHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;

import java.util.List;
import java.util.function.Supplier;

/**
 * Server -> client: an update for one highlight channel.
 *
 * @param key     the frequency key (FREQUENCY) or the search key (SEARCH), see {@code LensData}
 * @param frequencies the distinct frequency keys among {@code targets}; a target's {@code group} indexes this
 * @param targets     blocks and covers to outline
 */
public record HighlightPacket(HighlightChannel channel, Status status, String key, List<String> frequencies,
                              List<HighlightTarget> targets) {
    /** Hard cap so a pathological world can't produce an oversized packet. */
    public static final int MAX_TARGETS = 4096;

    public enum Status {
        SEARCHING,
        RESULT,
        CLEAR
    }

    public static HighlightPacket searching(HighlightChannel channel, String key) {
        return new HighlightPacket(channel, Status.SEARCHING, key, List.of(), List.of());
    }

    public static HighlightPacket clear(HighlightChannel channel) {
        return new HighlightPacket(channel, Status.CLEAR, "", List.of(), List.of());
    }

    public static void encode(HighlightPacket packet, FriendlyByteBuf buf) {
        buf.writeEnum(packet.channel);
        buf.writeEnum(packet.status);
        buf.writeUtf(packet.key);
        buf.writeCollection(packet.frequencies, FriendlyByteBuf::writeUtf);
        buf.writeCollection(packet.targets, HighlightTarget::write);
    }

    public static HighlightPacket decode(FriendlyByteBuf buf) {
        HighlightChannel channel = buf.readEnum(HighlightChannel.class);
        Status status = buf.readEnum(Status.class);
        String key = buf.readUtf();
        List<String> frequencies = buf.readList(FriendlyByteBuf::readUtf);
        List<HighlightTarget> targets = buf.readList(HighlightTarget::read);
        return new HighlightPacket(channel, status, key, frequencies, targets);
    }

    public static void handle(HighlightPacket packet, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        if (FMLEnvironment.dist.isClient()) {
            context.enqueueWork(() -> ClientPacketHandler.handleHighlight(packet));
        }
        context.setPacketHandled(true);
    }
}
