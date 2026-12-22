package net.blumonium.frequencylens.client;

import net.blumonium.frequencylens.network.ActivityPacket;
import net.blumonium.frequencylens.network.HighlightPacket;
import net.minecraft.client.Minecraft;

/** Client-only entry points; only ever class-loaded on the physical client. */
public final class ClientPacketHandler {
    private ClientPacketHandler() {
    }

    public static void handleHighlight(HighlightPacket packet) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null) {
            HighlightState.apply(minecraft.level.dimension(), packet);
        }
    }

    public static void handleActivity(ActivityPacket packet) {
        ActivityState.apply(packet);
    }
}
