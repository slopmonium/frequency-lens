package net.blumonium.frequencylens.client;

import net.blumonium.frequencylens.network.HighlightDrawersPacket;
import net.minecraft.client.Minecraft;

/** Client-only entry points; only ever class-loaded on the physical client. */
public final class ClientPacketHandler {
    private ClientPacketHandler() {
    }

    public static void handleHighlight(HighlightDrawersPacket packet) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null) {
            HighlightState.apply(minecraft.level.dimension(), packet);
        }
    }
}
