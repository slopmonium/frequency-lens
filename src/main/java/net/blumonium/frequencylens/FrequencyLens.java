package net.blumonium.frequencylens;

import net.blumonium.frequencylens.item.FrequencyLensItem;
import net.blumonium.frequencylens.item.LineLensItem;
import net.blumonium.frequencylens.item.MultiblockLensItem;
import net.blumonium.frequencylens.menu.LensMenu;
import net.blumonium.frequencylens.multiblock.Multiblocks;
import net.blumonium.frequencylens.network.LensNetwork;
import net.blumonium.frequencylens.scan.Sources;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Frequency Lens: a small Functional Storage add-on that reveals every Ender Drawer sharing a frequency
 * with the one you right-click, and finds the nearby ender storage holding an item or fluid. With
 * GregTech CEu Modern (StarT fork) installed it also covers Ender Item and Ender Fluid Link covers, and the
 * Multiblock Lens finds out why a multiblock won't form or run, and the Line Lens what holds back a line of machines.
 */
@Mod(FrequencyLens.MOD_ID)
public final class FrequencyLens {
    public static final String MOD_ID = "frequencylens";
    public static final Logger LOGGER = LoggerFactory.getLogger("FrequencyLens");

    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MOD_ID);

    public static final RegistryObject<FrequencyLensItem> FREQUENCY_LENS = ITEMS.register("frequency_lens",
            () -> new FrequencyLensItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)));

    /** Always registered, so registries match whether or not GregTech is installed; only useful with it. */
    public static final RegistryObject<MultiblockLensItem> MULTIBLOCK_LENS = ITEMS.register("multiblock_lens",
            () -> new MultiblockLensItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)));

    /** As above. */
    public static final RegistryObject<LineLensItem> LINE_LENS = ITEMS.register("line_lens",
            () -> new LineLensItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)));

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
        event.enqueueWork(() -> {
            LensNetwork.register();
            Sources.init();
            Multiblocks.inspector(); // logs whether this GregTech is supported
        });
    }

    private void addCreativeTabItems(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(FREQUENCY_LENS);
            if (Multiblocks.inspector() != null) {
                event.accept(MULTIBLOCK_LENS);
                event.accept(LINE_LENS);
            }
        }
    }
}
