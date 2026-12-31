package net.blumonium.frequencylens.client;

import net.blumonium.frequencylens.client.multiblock.LineReportScreen;
import net.blumonium.frequencylens.client.multiblock.MachineReportScreen;
import net.blumonium.frequencylens.client.multiblock.StructureState;
import net.blumonium.frequencylens.network.ActivityPacket;
import net.blumonium.frequencylens.network.HighlightPacket;
import net.blumonium.frequencylens.network.LineReportPacket;
import net.blumonium.frequencylens.network.MachineReportPacket;
import net.blumonium.frequencylens.network.StructurePacket;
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

    public static void handleStructure(StructurePacket packet) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null) {
            StructureState.set(minecraft.level.dimension(), packet.report());
        }
    }

    public static void handleLineReport(LineReportPacket packet) {
        LineReportScreen.show(packet);
    }

    public static void handleMachineReport(MachineReportPacket packet) {
        MachineReportScreen.show(packet);
    }
}
