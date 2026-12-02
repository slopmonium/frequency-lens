package net.blumonium.frequencylens;

import net.blumonium.frequencylens.item.FrequencyLensItem;
import net.blumonium.frequencylens.menu.LensMenu;
import net.blumonium.frequencylens.network.LensNetwork;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Frequency Lens: a small Functional Storage add-on that reveals every Ender Drawer
 * sharing a frequency with the one you right-click.
 */
@Mod(FrequencyLens.MOD_ID)
public final class FrequencyLens {
    public static final String MOD_ID = "frequencylens";

    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MOD_ID);

    public static final RegistryObject<FrequencyLensItem> FREQUENCY_LENS = ITEMS.register("frequency_lens",
            () -> new FrequencyLensItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)));

    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(ForgeRegistries.MENU_TYPES, MOD_ID);

    public static final RegistryObject<MenuType<LensMenu>> LENS_MENU = MENUS.register("frequency_lens",
            () -> IForgeMenuType.create(LensMenu::new));

    /**
     * Builds a ResourceLocation. The (namespace, path) constructor is deprecated in late Forge 47.x builds,
     * but its replacement doesn't exist in early 47.x builds; using it keeps the mod working on every
     * Forge 1.20.1 release.
     */
    @SuppressWarnings("removal")
    public static ResourceLocation id(String namespace, String path) {
        return new ResourceLocation(namespace, path);
    }

    public static ResourceLocation id(String path) {
        return id(MOD_ID, path);
    }

    // FMLJavaModLoadingContext.get() is deprecated in late 47.x but is the only option on early 47.x.
    @SuppressWarnings("removal")
    public FrequencyLens() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        ITEMS.register(modBus);
        MENUS.register(modBus);
        modBus.addListener(this::commonSetup);
        modBus.addListener(this::addCreativeTabItems);
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, LensConfig.CLIENT_SPEC);
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, LensConfig.COMMON_SPEC);
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(LensNetwork::register);
    }

    private void addCreativeTabItems(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(FREQUENCY_LENS);
        }
    }
}
