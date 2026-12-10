package net.blumonium.frequencylens.client;

import net.blumonium.frequencylens.FrequencyLens;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = FrequencyLens.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ClientSetup {
    private ClientSetup() {
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> MenuScreens.register(FrequencyLens.LENS_MENU.get(), LensScreen::new));
        if (ModList.get().isLoaded("gtceu")) {
            try {
                net.blumonium.frequencylens.compat.gtceu.client.LensGridRenderer.register();
            } catch (Throwable t) {
                FrequencyLens.LOGGER.error("Could not enable the GregTech face grid", t);
            }
        }
    }
}
