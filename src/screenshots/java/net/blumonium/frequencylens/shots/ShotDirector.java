package net.blumonium.frequencylens.shots;

import com.buuz135.functionalstorage.block.tile.EnderDrawerTile;
import com.mojang.logging.LogUtils;
import net.blumonium.frequencylens.FrequencyLens;
import net.blumonium.frequencylens.client.HighlightRenderer;
import net.blumonium.frequencylens.network.HighlightChannel;
import net.blumonium.frequencylens.client.settings.LensSettingsScreen;
import net.blumonium.frequencylens.scan.LensFilter;
import net.blumonium.frequencylens.scan.SourceType;
import net.blumonium.frequencylens.settings.LensSettings;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.flat.FlatLayerInfo;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.material.Fluids;
import net.blumonium.frequencylens.activity.ActivityTracker;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * Development-only harness: creates a world, builds a scene full of Ender Drawers and GregTech Ender
 * Item/Fluid Link covers, uses the
 * Frequency Lens through the real client interaction path, and saves screenshots.
 * Only active when the {@code frequencylens.shots} system property is set.
 */
@Mod("frequencylens_shots")
public final class ShotDirector {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String WORLD = "frequency_lens_demo";
    private static final long SEED = 8675309L;

    private final Deque<Step> steps = new ArrayDeque<>();
    private long stepStarted = -1;

    /** Scene anchor (player standing position) in world coordinates. */
    private BlockPos anchor;
    private BlockPos clicked;
    private BlockPos craftingTable;
    /** GregTech hull with an Ender Item Link (white channel) on its north face. */
    private BlockPos hullA;
    /** Super tank with an Ender Fluid Link on its north face and an Ender Item Link on top (both white). */
    private BlockPos hullB;
    /** Cable bus with an ME P2P tunnel on frequency 1A2B (north face) and one on 7777 (top face). */
    private BlockPos p2pA;
    /** Cable bus with an ME P2P tunnel that has no frequency yet (north face). */
    private BlockPos p2pUnset;
    /** Activity scene: drawers fed by a hopper (in), emptied by one (out), both, and idle. */
    private BlockPos actIn;
    private BlockPos actOut;
    private BlockPos actBoth;
    private BlockPos actIdle;
    /** Two Ender Drawers on one frequency; a hopper feeds the first. */
    private BlockPos actEnderFed;
    private BlockPos actEnderIdle;
    /** A storage controller (fed by a hopper) linked to one Ender Drawer; another drawer on that frequency isn't linked. */
    private BlockPos actController;
    private BlockPos actLinked;
    private BlockPos actUnlinked;
    private String actEnderFrequency;
    /** Two GregTech tanks on one Ender Fluid Link channel: the first pushes water in, the second pulls it out. */
    private BlockPos actTankIn;
    private BlockPos actTankOut;

    public ShotDirector() {
        if (System.getProperty("frequencylens.shots") == null) {
            return;
        }
        MinecraftForge.EVENT_BUS.addListener(this::onClientTick);
        plan();
    }

    private record Step(String name, long minDelayMs, BooleanSupplier action) {
    }

    void step(String name, long minDelayMs, Runnable action) {
        steps.add(new Step(name, minDelayMs, () -> {
            action.run();
            return true;
        }));
    }

    void waitUntil(String name, long minDelayMs, BooleanSupplier condition) {
        steps.add(new Step(name, minDelayMs, condition));
    }

    /**
     * Waits until {@code condition} holds (or {@code timeoutMs} passes), then logs it as a check. Scans and
     * server round-trips take longer while the dev client is busy, so checks wait for the result.
     */
    void check(String name, long timeoutMs, BooleanSupplier condition) {
        long[] start = {-1};
        steps.add(new Step("check: " + name, 0, () -> {
            long now = Util.getMillis();
            if (start[0] < 0) {
                start[0] = now;
            }
            boolean ok = condition.getAsBoolean();
            if (!ok && now - start[0] < timeoutMs) {
                return false;
            }
            verify(name + " (" + (now - start[0]) + " ms)", ok);
            return true;
        }));
    }

    /** EMI ignores drops while it is still loading recipes, which takes a while with GregTech installed. */
    private void waitForEmi() {
        waitUntil("emi loaded", 0, dev.emi.emi.runtime.EmiReloadManager::isLoaded);
    }

    /** The chunks around a place the player was just teleported to have to arrive and be drawn. */
    void waitForWorld() {
        waitUntil("world drawn", 1500, () -> Minecraft.getInstance().levelRenderer.hasRenderedAllChunks()
                || Util.getMillis() - stepStarted > 15000);
    }

    private void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || steps.isEmpty()) {
            return;
        }
        // Recipe unlocks and the like, which would cover part of a screenshot.
        Minecraft.getInstance().getToasts().clear();
        long now = Util.getMillis();
        if (stepStarted < 0) {
            stepStarted = now;
        }
        Step current = steps.peek();
        if (now - stepStarted < current.minDelayMs()) {
            return;
        }
        boolean done;
        try {
            done = current.action().getAsBoolean();
        } catch (Throwable t) {
            LOG.error("[shots] CHECK FAIL: step \'{}\' failed", current.name(), t);
            done = true;
        }
        if (done) {
            LOG.info("[shots] completed step '{}'", current.name());
            steps.poll();
            stepStarted = -1;
        }
    }

    // ------------------------------------------------------------------------------------------

    private void plan() {
        Minecraft mc = Minecraft.getInstance();

        waitUntil("title screen", 1000, () -> mc.screen instanceof TitleScreen);
        step("create world", 500, this::createWorld);
        waitUntil("joined world", 1000, () -> mc.level != null && mc.player != null && mc.screen == null
                && mc.getSingleplayerServer() != null);
        step("build scene", 4000, this::buildScene);
        if ("multiblock".equals(System.getProperty("frequencylens.shots"))) {
            // -Pshots=multiblock: just the Multiblock Lens part, for a quicker run.
            new MultiblockShots(this).plan();
            step("quit", 1500, mc::stop);
            return;
        }
        if ("audit".equals(System.getProperty("frequencylens.shots"))) {
            // -Pshots=audit: just what GregTech's machines and hatches need besides blocks and ingredients.
            new MultiblockShots(this).planAudit();
            step("quit", 1500, mc::stop);
            return;
        }
        if ("bottleneck".equals(System.getProperty("frequencylens.shots"))) {
            // -Pshots=bottleneck: just running machines with something that limits them.
            new MultiblockShots(this).planBottleneck();
            step("quit", 1500, mc::stop);
            return;
        }
        if ("line".equals(System.getProperty("frequencylens.shots"))) {
            // -Pshots=line: just small lines of machines.
            new MultiblockShots(this).planLine();
            step("quit", 1500, mc::stop);
            return;
        }
        if ("platline".equals(System.getProperty("frequencylens.shots"))) {
            // -Pshots=platline: just a platinum line.
            new MultiblockShots(this).planPlatline();
            step("quit", 1500, mc::stop);
            return;
        }
        if ("bigline".equals(System.getProperty("frequencylens.shots"))) {
            // -Pshots=bigline: just lines with very many machines.
            new MultiblockShots(this).planBigLine();
            step("quit", 1500, mc::stop);
            return;
        }
        if ("voidline".equals(System.getProperty("frequencylens.shots"))) {
            // -Pshots=voidline -Pstart_pack=<path>: just void miners, with the scripts of the Star Technology modpack.
            new MultiblockShots(this).planVoidLine();
            step("quit", 1500, mc::stop);
            return;
        }
        step("aim at scene", 3000, () -> look(anchor, 0.0F, 22.0F));
        waitForWorld();
        step("shot: before", 500, () -> shot("01_before.png"));
        step("link lens to drawer", 500, this::useLens);
        step("shot: linked", 1500, () -> shot("02_linked_holding_lens.png"));
        step("fly up", 1500, () -> teleport(anchor.offset(0, 22, -8), 0.0F, 48.0F));
        waitForWorld();
        step("shot: overview linked", 1500, () -> shot("03_overview_linked_frequency.png"));
        step("open lens menu", 500, () -> mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND));
        step("park mouse", 1500, () -> setMouse(mc.mouseHandler, 0, 0));
        step("shot: menu empty", 800, () -> shot("04_menu_empty.png"));
        step("pick up diamonds", 500, () -> click(1));
        step("click phantom slot", 400, () -> click(0));
        step("put diamonds back", 400, () -> click(1));
        step("shot: menu searching", 50, () -> shot("05_menu_searching.png"));
        step("shot: menu result", 2500, () -> shot("06_menu_result.png"));
        step("close menu", 500, () -> mc.player.closeContainer());
        step("shot: overview both", 2500, () -> shot("07_overview_frequency_and_item_search.png"));
        // Lens in the offhand (torch in the main hand): both channels must still show.
        step("swap lens to offhand", 300, this::swapOffhand);
        step("hold torch in main hand", 300, () -> mc.player.getInventory().selected = 2);
        step("shot: offhand", 2500, () -> shot("08_overview_lens_in_offhand.png"));
        step("verify offhand", 10, () -> {
            verify("offhand lens shows linked frequency (clicked + 8 linked = 9)", visible(HighlightChannel.FREQUENCY) == 9);
            verify("offhand lens shows item search (6 drawers + 3 item links = 9)", visible(HighlightChannel.SEARCH) == 9);
        });
        // Lens put away: nothing may show.
        step("lens back to main hand", 300, () -> mc.player.getInventory().selected = 0);
        step("swap back", 300, this::swapOffhand);
        step("select empty slot", 500, () -> mc.player.getInventory().selected = 1);
        step("shot: stowed", 2500, () -> shot("09_overview_lens_stowed.png"));
        step("verify stowed", 10, () -> {
            verify("stowed lens hides linked frequency", visible(HighlightChannel.FREQUENCY) == 0);
            verify("stowed lens hides item search", visible(HighlightChannel.SEARCH) == 0);
        });
        step("back to ground", 300, () -> {
            mc.player.getInventory().selected = 0;
            teleport(anchor, 0.0F, 18.0F);
        });
        waitForWorld();
        step("shot: ground both", 1500, () -> shot("10_ground_level_both.png"));
        step("open crafting", 500, this::openCraftingWithRecipe);
        step("park mouse 2", 2500, () -> setMouse(mc.mouseHandler, 0, 0));
        step("shot: recipe", 1500, () -> shot("11_crafting_recipe.png"));
        step("hover lens", 500, this::hoverHotbarLens);
        step("shot: tooltip", 1500, () -> shot("12_tooltip.png"));
        // --- behaviour checks (logged, no screenshots) ---
        step("close crafting", 1000, () -> mc.player.closeContainer());
        step("check: reopen lens menu", 800, () -> mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND));
        step("check: clear with empty hand", 1500, () -> click(0));
        step("verify cleared", 1500, () -> verify("empty-hand click clears filter + item highlights",
                lensFilter() == null && net.blumonium.frequencylens.client.HighlightState.get(
                        net.blumonium.frequencylens.network.HighlightChannel.SEARCH).status()
                        == net.blumonium.frequencylens.client.HighlightState.Status.NONE));
        step("check: shift-click diamonds", 300, () -> mc.gameMode.handleInventoryMouseClick(
                mc.player.containerMenu.containerId, 1, 0, net.minecraft.world.inventory.ClickType.QUICK_MOVE, mc.player));
        step("verify shift-click", 1500, () -> verify("shift-click copies item into phantom slot without moving it",
                isItemFilter(Items.DIAMOND) && mc.player.getInventory().getItem(9).getCount() == 5));
        step("check: number-key swap onto lens slot", 300, () -> mc.gameMode.handleInventoryMouseClick(
                mc.player.containerMenu.containerId, 2, 0, net.minecraft.world.inventory.ClickType.SWAP, mc.player));
        step("verify locked", 800, () -> verify("number-key swap cannot move the open lens",
                mc.player.getInventory().getItem(0).is(FrequencyLens.FREQUENCY_LENS.get())));
        step("verify search re-ran", 2500, () -> verify("item search active after shift-click",
                net.blumonium.frequencylens.client.HighlightState.get(
                        net.blumonium.frequencylens.network.HighlightChannel.SEARCH).targets().size() == 9));
        // --- source selector: skip Ender Item Links, then search them again ---
        step("sources: diamonds again", 300, () -> mc.gameMode.handleInventoryMouseClick(
                mc.player.containerMenu.containerId, 1, 0, net.minecraft.world.inventory.ClickType.QUICK_MOVE, mc.player));
        check("diamond search covers drawers and item links (9)", 15000, () -> visible(HighlightChannel.SEARCH) == 9);
        step("settings: hover gear", 300, () -> hover(lensScreen().settingsButtonCenter()));
        step("shot: gear button", 300, () -> shot("15a_menu_settings_button.png"));
        step("settings: click gear", 300, () -> clickAt(lensScreen().settingsButtonCenter()));
        check("the gear opens the settings over the still-open lens menu", 3000,
                () -> mc.screen instanceof LensSettingsScreen
                        && mc.player.containerMenu instanceof net.blumonium.frequencylens.menu.LensMenu);
        step("sources: click item link toggle", 300,
                () -> clickAt(settingsScreen().toggleCenter(SourceType.ENDER_ITEM_LINK)));
        check("skipping Ender Item Links leaves only drawers (6)", 15000, () -> visible(HighlightChannel.SEARCH) == 6);
        check("lens remembers skipped kind", 5000, () -> (net.blumonium.frequencylens.item.LensData.enabledSources(
                serverLens()) & SourceType.ENDER_ITEM_LINK.bit()) == 0);
        step("shot: item links skipped", 300, () -> shot("15_settings_item_links_skipped.png"));
        step("settings: click back", 300, () -> clickAt(settingsScreen().backButtonCenter()));
        check("back returns to the lens menu, which kept its container", 3000,
                () -> mc.screen instanceof net.blumonium.frequencylens.client.LensScreen screen
                        && screen.getMenu() == mc.player.containerMenu);
        step("settings: hover summary", 300, () -> hover(new int[] {lensScreen().getGuiLeft() + 20,
                lensScreen().getGuiTop() + 98}));
        step("shot: search summary", 300, () -> shot("15c_menu_search_summary.png"));
        step("settings: reopen", 300, () -> lensScreen().openSettings());
        step("sources: search item links again", 300, () -> settingsScreen().toggleSource(SourceType.ENDER_ITEM_LINK));
        check("re-enabling Ender Item Links finds them again (9)", 15000, () -> visible(HighlightChannel.SEARCH) == 9);
        step("settings: inventory key goes back", 300, () -> settingsScreen().keyPressed(
                mc.options.keyInventory.getKey().getValue(), 0, 0));
        check("the inventory key returns to the lens menu too", 3000,
                () -> mc.screen instanceof net.blumonium.frequencylens.client.LensScreen);
        step("settings: park mouse", 10, () -> setMouse(mc.mouseHandler, 0, 0));
        // --- one colour per frequency in a search result ---
        check("diamond result spans several frequencies, each with its own colour", 1000, () -> {
            var entry = net.blumonium.frequencylens.client.HighlightState.get(HighlightChannel.SEARCH);
            long distinct = java.util.Arrays.stream(entry.colors()).distinct().count();
            LOG.info("[shots] diamond frequencies {} colours {}", entry.frequencies(),
                    java.util.Arrays.stream(entry.colors()).mapToObj(c -> String.format("%06X", c)).toList());
            return entry.groups() >= 2 && distinct == entry.groups();
        });
        check("every target on one frequency shares that frequency's group", 1000, () -> {
            var entry = net.blumonium.frequencylens.client.HighlightState.get(HighlightChannel.SEARCH);
            return entry.targets().stream().allMatch(t -> t.group() >= 0 && t.group() < entry.groups())
                    && java.util.Arrays.stream(entry.counts()).sum() == entry.targets().size();
        });
        step("legend: hover status line", 300, this::hoverStatus);
        check("hovering the status line shows a colour key line per frequency", 3000, () -> {
            var legend = lensScreen().legendTooltip();
            var entry = net.blumonium.frequencylens.client.HighlightState.get(HighlightChannel.SEARCH);
            return legend != null && legend.size() == entry.groups() + 1;
        });
        step("shot: legend", 500, () -> shot("15b_menu_frequency_legend.png"));
        step("legend: park mouse", 10, () -> setMouse(mc.mouseHandler, 0, 0));
        // --- tracer lines: switched on in the settings, drawn from the feet to every highlight ---
        step("tracers: open settings", 300, () -> lensScreen().openSettings());
        check("tracer lines start off", 1000, () -> !LensSettings.TRACERS.isOn(serverLens())
                && ((net.blumonium.frequencylens.menu.LensMenu) mc.player.containerMenu)
                        .getSetting(LensSettings.TRACERS) == 0);
        step("tracers: click switch", 300, () -> clickAt(settingsScreen().switchCenter(LensSettings.TRACERS)));
        check("the switch turns tracer lines on, on the lens itself", 5000,
                () -> LensSettings.TRACERS.isOn(serverLens())
                        && LensSettings.TRACERS.isOn(mc.player.getInventory().getItem(0)));
        check("turning tracers on keeps the search (9)", 1000, () -> visible(HighlightChannel.SEARCH) == 9);
        step("tracers: hover label", 300, () -> hover(new int[] {settingsScreen().switchCenter(LensSettings.TRACERS)[0]
                - 110, settingsScreen().switchCenter(LensSettings.TRACERS)[1]}));
        step("shot: settings tracer tooltip", 300, () -> shot("23a_settings_tracers_tooltip.png"));
        step("tracers: park mouse in settings", 10, () -> setMouse(mc.mouseHandler, 0, 0));
        step("shot: settings tracers on", 300, () -> shot("23_settings_tracers_on.png"));
        step("tracers: close menu", 500, () -> mc.player.closeContainer());
        step("tracers: third person behind and above", 300, () -> {
            mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
            teleport(anchor.offset(0, 5, -7), 0.0F, 30.0F);
        });
        check("one tracer line per highlighted storage, in both channels", 15000, () -> {
            int expected = visible(HighlightChannel.FREQUENCY) + visible(HighlightChannel.SEARCH);
            LOG.info("[shots] tracers drawn {} expected {}", HighlightRenderer.lastTracerCount(), expected);
            return expected > 9 && HighlightRenderer.lastTracerCount() == expected;
        });
        waitForWorld();
        step("shot: tracers third person", 1500, () -> shot("24_tracers_third_person.png"));
        step("tracers: first person overview", 300, () -> {
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            teleport(anchor.offset(0, 22, -8), 0.0F, 48.0F);
        });
        waitForWorld();
        step("shot: tracers overview", 1500, () -> shot("25_tracers_overview.png"));
        step("tracers: stow lens", 300, () -> mc.player.getInventory().selected = 1);
        check("no tracer lines while the lens is put away", 3000, () -> HighlightRenderer.lastTracerCount() == 0);
        step("tracers: back to ground", 300, () -> {
            mc.player.getInventory().selected = 0;
            teleport(anchor, 0.0F, 18.0F);
        });
        step("tracers: reopen lens menu", 1500, () -> mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND));
        step("tracers: reopen settings", 800, () -> lensScreen().openSettings());
        step("tracers: switch off", 300, () -> clickAt(settingsScreen().switchCenter(LensSettings.TRACERS)));
        check("the switch turns tracer lines off again", 5000, () -> !LensSettings.TRACERS.isOn(serverLens())
                && HighlightRenderer.lastTracerCount() == 0);
        step("tracers: back", 300, () -> clickAt(settingsScreen().backButtonCenter()));
        check("back on the lens menu after the tracer checks", 3000,
                () -> mc.screen instanceof net.blumonium.frequencylens.client.LensScreen);
        step("tracers: park mouse", 10, () -> setMouse(mc.mouseHandler, 0, 0));
        // --- fluid search: right-click the phantom slot with a lava bucket ---
        step("fluid: pick up lava bucket", 300, () -> click(2));
        step("fluid: right-click phantom slot", 300, () -> mc.gameMode.handleInventoryMouseClick(
                mc.player.containerMenu.containerId, 0, 1, net.minecraft.world.inventory.ClickType.PICKUP, mc.player));
        step("fluid: put bucket back", 300, () -> click(2));
        step("fluid: park mouse", 10, () -> setMouse(mc.mouseHandler, 0, 0));
        check("right-click with a lava bucket sets a lava fluid filter (bucket kept)", 5000,
                () -> isFluidFilter(Fluids.LAVA) && mc.player.getInventory().getItem(10).is(Items.LAVA_BUCKET));
        check("lava search finds the two white Ender Fluid Links", 15000, () -> visible(HighlightChannel.SEARCH) == 2);
        step("shot: fluid search", 300, () -> shot("16_menu_fluid_search.png"));
        step("fluid: open settings", 300, () -> lensScreen().openSettings());
        step("fluid: skip fluid links", 300, () -> settingsScreen().toggleSource(SourceType.ENDER_FLUID_LINK));
        step("fluid: back to menu", 300, () -> settingsScreen().onClose());
        check("skipping Ender Fluid Links leaves nothing to search", 15000, () -> visible(HighlightChannel.SEARCH) == 0
                && lensScreen().getMenu().getSources() == (SourceType.searchableMask() & ~SourceType.ENDER_FLUID_LINK.bit()));
        step("shot: no fluid source", 300, () -> shot("17_menu_no_fluid_source.png"));
        step("fluid: reopen settings", 300, () -> lensScreen().openSettings());
        step("fluid: search fluid links again", 300, () -> settingsScreen().toggleSource(SourceType.ENDER_FLUID_LINK));
        step("fluid: escape back", 300, () -> settingsScreen().keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0));
        check("re-enabling Ender Fluid Links finds lava again (2)", 15000, () -> visible(HighlightChannel.SEARCH) == 2);
        // --- link the lens to a GregTech Ender Item Link cover ---
        step("gt: close menu", 300, () -> mc.player.closeContainer());
        step("gt: stand by hull", 1000, () -> teleport(anchor, 0.0F, 18.0F));
        step("gt: link lens to item link cover", 1500, this::useLensOnHull);
        check("lens links to the cover's channel gt_item:public:FFFFFFFF", 5000, () -> "gt_item:public:FFFFFFFF"
                .equals(net.blumonium.frequencylens.item.LensData.getFrequency(serverLens())));
        check("linked GregTech channel highlights its 3 Ender Item Link covers", 15000,
                () -> visible(HighlightChannel.FREQUENCY) == 3);
        check("cover highlights are face plates, not whole blocks", 1000,
                () -> net.blumonium.frequencylens.client.HighlightRenderer.visibleTargets(HighlightChannel.FREQUENCY)
                        .stream().allMatch(t -> t.face() != null));
        step("shot: gt ground", 500, () -> shot("19_gt_links_ground.png"));
        step("gt: fly up", 300, () -> teleport(anchor.offset(0, 22, -8), 0.0F, 48.0F));
        waitForWorld();
        step("shot: gt overview", 1500, () -> shot("20_gt_links_overview.png"));
        // --- GregTech face grid: the clicked grid cell picks the face, as with a wrench ---
        step("grid: stand north of tank", 300, () -> teleport(hullB.north(2), 0.0F, 30.0F));
        step("grid: aim at face centre", 1500, () -> aimAt(faceCell(hullB, 0.64, 0.38)));
        check("crosshair targets the tank's north face", 3000, () -> mc.hitResult instanceof BlockHitResult hit
                && hit.getBlockPos().equals(hullB) && hit.getDirection() == Direction.NORTH);
        step("shot: grid centre", 800, () -> shot("21_gt_face_grid.png"));
        step("grid: aim at top edge", 300, () -> aimAt(faceCell(hullB, 0.64, 0.88)));
        step("shot: grid top edge", 800, () -> shot("22_gt_face_grid_top_edge.png"));
        step("grid: click top edge", 300, () -> clickFace(hullB, 0.5, 0.88));
        check("top edge cell links the Ender Item Link on top (gt_item:public:FFFFFFFF)", 5000,
                () -> "gt_item:public:FFFFFFFF".equals(lensFrequency()));
        step("grid: click centre", 300, () -> clickFace(hullB, 0.5, 0.5));
        check("centre cell links the Ender Fluid Link on that face (gt_fluid:public:FFFFFFFF)", 5000,
                () -> "gt_fluid:public:FFFFFFFF".equals(lensFrequency()));
        step("grid: clear action bar", 10, () -> mc.gui.setOverlayMessage(Component.empty(), false));
        step("grid: click west edge", 300, () -> clickFace(hullB, 0.1, 0.5));
        check("a cell whose face has no link explains why", 5000,
                () -> actionBar().contains("No Ender Item or Fluid Link on the west side"));
        check("...keeps the lens's frequency and doesn't open the tank", 1000,
                () -> "gt_fluid:public:FFFFFFFF".equals(lensFrequency()) && mc.screen == null);
        // --- a drawer locked to an item still counts with 0 of it stored ---
        step("locked: search for emeralds", 300, () -> mc.getSingleplayerServer().executeBlocking(() ->
                net.blumonium.frequencylens.item.LensData.setFilter(serverLens(), LensFilter.item(Items.EMERALD))));
        check("emerald search finds the locked empty drawer, not the unlocked one (1)", 15000,
                () -> isItemFilter(Items.EMERALD) && visible(HighlightChannel.SEARCH) == 1);
        // --- normal drawers: searched alongside ender storage, grouped as one "Drawers" entry ---
        step("drawers: clear action bar", 300, () -> mc.gui.setOverlayMessage(Component.empty(), false));
        step("drawers: search for redstone", 300, () -> mc.getSingleplayerServer().executeBlocking(() ->
                net.blumonium.frequencylens.item.LensData.setFilter(serverLens(), LensFilter.item(Items.REDSTONE))));
        check("redstone search finds 2 normal drawers and 1 ender drawer (3), not the cobblestone drawer", 15000,
                () -> isItemFilter(Items.REDSTONE) && visible(HighlightChannel.SEARCH) == 3);
        check("normal drawers share one \"Drawers\" group, the ender drawer has its own frequency", 1000, () -> {
            var entry = net.blumonium.frequencylens.client.HighlightState.get(HighlightChannel.SEARCH);
            int drawers = entry.frequencies().indexOf(net.blumonium.frequencylens.scan.Frequencies.DRAWERS_GROUP);
            LOG.info("[shots] redstone groups {} counts {}", entry.frequencies(), java.util.Arrays.toString(entry.counts()));
            return entry.groups() == 2 && drawers >= 0 && entry.counts()[drawers] == 2;
        });
        check("the result message counts only real frequencies (3 places on 1 frequency)", 5000,
                () -> actionBar().contains("found in 3 places on 1 frequency"));
        step("drawers: stand back", 300, () -> teleport(anchor.offset(-4, 18, 0), 0.0F, 62.0F));
        waitForWorld();
        step("shot: drawers search", 1500, () -> shot("28_normal_drawers_search.png"));
        step("drawers: open lens menu", 800, () -> mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND));
        step("drawers: hover status line", 800, this::hoverStatus);
        check("the colour key lists the drawers as one line", 3000, () -> {
            var legend = lensScreen().legendTooltip();
            return legend != null && legend.size() == 3
                    && legend.stream().anyMatch(line -> line.getString().contains("Drawers (no frequency)"));
        });
        step("shot: drawers legend", 500, () -> shot("29_normal_drawers_legend.png"));
        step("drawers: close menu", 300, () -> mc.player.closeContainer());
        step("drawers: skip Drawers", 300, () -> mc.getSingleplayerServer().executeBlocking(() ->
                net.blumonium.frequencylens.item.LensData.setSourceEnabled(serverLens(), SourceType.DRAWER, false)));
        check("skipping Drawers leaves only the ender drawer (1)", 15000,
                () -> visible(HighlightChannel.SEARCH) == 1 && !net.blumonium.frequencylens.client.HighlightState
                        .get(HighlightChannel.SEARCH).frequencies()
                        .contains(net.blumonium.frequencylens.scan.Frequencies.DRAWERS_GROUP));
        step("drawers: search Drawers again", 300, () -> mc.getSingleplayerServer().executeBlocking(() ->
                net.blumonium.frequencylens.item.LensData.setSourceEnabled(serverLens(), SourceType.DRAWER, true)));
        check("searching Drawers again finds all 3", 15000, () -> visible(HighlightChannel.SEARCH) == 3);
        step("drawers: search for lapis", 300, () -> mc.getSingleplayerServer().executeBlocking(() ->
                net.blumonium.frequencylens.item.LensData.setFilter(serverLens(), LensFilter.item(Items.LAPIS_LAZULI))));
        check("lapis search finds the locked empty standard and compacting drawers, not the unlocked one (2)",
                15000, () -> isItemFilter(Items.LAPIS_LAZULI) && visible(HighlightChannel.SEARCH) == 2);
        // --- AE2 P2P tunnels: the linked frequency highlights every tunnel on it ---
        check("P2P tunnels are a frequency kind, not a search kind", 1000,
                () -> SourceType.available().contains(SourceType.P2P_TUNNEL)
                        && !SourceType.searchable().contains(SourceType.P2P_TUNNEL)
                        && (net.blumonium.frequencylens.item.LensData.enabledSources(serverLens())
                        & SourceType.P2P_TUNNEL.bit()) == 0);
        step("p2p: stand north of the tunnels", 300, () -> teleport(p2pA.north(3), 0.0F, 25.0F));
        step("p2p: aim at the tunnel", 1500, () -> aimAt(faceCell(p2pA, 0.5, 0.5)));
        step("p2p: click the top tunnel", 300, () -> clickSide(p2pA, Direction.UP));
        check("clicking the top tunnel links its frequency (ae2_p2p:7777)", 5000,
                () -> "ae2_p2p:7777".equals(lensFrequency()));
        check("...which is on that one tunnel only", 15000, () -> visible(HighlightChannel.FREQUENCY) == 1);
        step("p2p: click the north tunnel", 300, () -> clickFace(p2pA, 0.5, 0.5));
        check("clicking the north tunnel of the same cable bus links 1A2B instead", 5000,
                () -> "ae2_p2p:1A2B".equals(lensFrequency()));
        check("1A2B highlights its 3 tunnels, buried ones included", 15000,
                () -> visible(HighlightChannel.FREQUENCY) == 3);
        check("tunnel highlights are face plates on the tunnel's side", 1000,
                () -> net.blumonium.frequencylens.client.HighlightRenderer.visibleTargets(HighlightChannel.FREQUENCY)
                        .stream().allMatch(t -> t.face() != null)
                        && net.blumonium.frequencylens.client.HighlightRenderer.visibleTargets(HighlightChannel.FREQUENCY)
                        .stream().anyMatch(t -> t.pos().equals(p2pA) && t.face() == Direction.NORTH));
        check("the frequency reads like AE2's (P2P 1A2B)", 1000, () -> "P2P 1A2B".equals(
                net.blumonium.frequencylens.scan.Frequencies.describe(lensFrequency()).getString()));
        step("shot: p2p linked", 1500, () -> shot("26_ae2_p2p_linked.png"));
        step("p2p: fly up", 300, () -> teleport(anchor.offset(0, 18, -6), 0.0F, 50.0F));
        waitForWorld();
        step("shot: p2p overview", 1500, () -> shot("27_ae2_p2p_overview.png"));
        step("p2p: back down", 300, () -> teleport(p2pUnset.north(2), 0.0F, 30.0F));
        step("p2p: clear action bar", 300, () -> mc.gui.setOverlayMessage(Component.empty(), false));
        step("p2p: click the unset tunnel", 300, () -> clickFace(p2pUnset, 0.5, 0.5));
        check("a tunnel without a frequency explains why", 5000,
                () -> actionBar().contains("no frequency yet"));
        check("...keeps the lens's frequency and opens nothing", 1000,
                () -> "ae2_p2p:1A2B".equals(lensFrequency()) && mc.screen == null);
        // --- activity arrows: up where things go in, down where they come out, per block ---
        step("activity: build scene", 300, () -> mc.getSingleplayerServer().executeBlocking(() ->
                buildActivity(mc.getSingleplayerServer().overworld())));
        step("activity: stand by the scene", 300, () -> teleport(anchor.offset(2, 2, -19), 0.0F, 20.0F));
        step("activity: open lens menu", 1500, () -> mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND));
        step("activity: open settings", 800, () -> lensScreen().openSettings());
        check("activity arrows start off", 1000, () -> !LensSettings.ACTIVITY.isOn(serverLens()));
        step("activity: click switch", 300, () -> clickAt(settingsScreen().switchCenter(LensSettings.ACTIVITY)));
        check("the switch turns activity arrows on, on the lens itself", 5000,
                () -> LensSettings.ACTIVITY.isOn(serverLens())
                        && LensSettings.ACTIVITY.isOn(mc.player.getInventory().getItem(0)));
        step("activity: hover label", 300, () -> hover(new int[] {settingsScreen().switchCenter(LensSettings.ACTIVITY)[0]
                - 110, settingsScreen().switchCenter(LensSettings.ACTIVITY)[1]}));
        step("shot: settings activity tooltip", 300, () -> shot("30_settings_activity.png"));
        step("activity: park mouse", 10, () -> setMouse(mc.mouseHandler, 0, 0));
        step("shot: settings activity on", 300, () -> shot("30b_settings_activity_on.png"));
        step("activity: close menu", 500, () -> mc.player.closeContainer());
        step("activity: search for copper", 300, () -> mc.getSingleplayerServer().executeBlocking(() ->
                net.blumonium.frequencylens.item.LensData.setFilter(serverLens(), LensFilter.item(Items.COPPER_INGOT))));
        check("copper search finds the 4 drawers and 4 Ender Drawers", 15000,
                () -> isItemFilter(Items.COPPER_INGOT) && visible(HighlightChannel.SEARCH) == 8);
        check("a drawer a hopper fills shows the up arrow (in)", 10000,
                () -> activity(actIn, null) == ActivityTracker.IN);
        check("a drawer a hopper empties shows the down arrow (out)", 3000,
                () -> activity(actOut, null) == ActivityTracker.OUT);
        check("a drawer filled and emptied at once shows both", 3000,
                () -> activity(actBoth, null) == (ActivityTracker.IN | ActivityTracker.OUT));
        check("an idle drawer shows no arrow", 1000, () -> activity(actIdle, null) == 0);
        check("Ender Drawers: only the one the hopper feeds shows in, not the other on its frequency", 3000,
                () -> activity(actEnderFed, null) == ActivityTracker.IN && activity(actEnderIdle, null) == 0);
        check("...and the hopper really fills the shared inventory through it", 3000, () -> {
            int[] count = new int[1];
            mc.getSingleplayerServer().executeBlocking(() -> {
                if (mc.getSingleplayerServer().overworld().getBlockEntity(actEnderIdle) instanceof EnderDrawerTile tile) {
                    count[0] = tile.getStorage().getStackInSlot(0).getCount();
                }
            });
            return count[0] > 64;
        });
        check("through a storage controller, the linked Ender Drawer shows in, the unlinked one doesn't", 5000,
                () -> activity(actLinked, null) == ActivityTracker.IN && activity(actUnlinked, null) == 0);
        step("activity: stand back", 300, () -> teleport(anchor.offset(2, 7, -21), 0.0F, 30.0F));
        check("one arrow per active storage is drawn (5)", 5000, () -> {
            LOG.info("[shots] arrows drawn {}", HighlightRenderer.lastArrowCount());
            return HighlightRenderer.lastArrowCount() == 5;
        });
        step("shot: activity arrows", 2000, () -> shot("31_activity_arrows.png"));
        step("activity: remove the hopper feeding the first drawer", 300, () -> mc.getSingleplayerServer().executeBlocking(() ->
                mc.getSingleplayerServer().overworld().setBlock(actIn.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL)));
        check("its arrow goes away a few seconds after things stop moving", 8000,
                () -> activity(actIn, null) == 0 && activity(actOut, null) == ActivityTracker.OUT);
        step("activity: link the lens to the tanks' channel and start the links", 300, () ->
                mc.getSingleplayerServer().executeBlocking(() -> {
                    net.blumonium.frequencylens.item.LensData.setFrequency(serverLens(), "gt_fluid:public:" + GtScene.GREEN);
                    ServerLevel level = mc.getSingleplayerServer().overworld();
                    GtScene.setLinkWorking(level, actTankIn, Direction.NORTH, true);
                    GtScene.setLinkWorking(level, actTankOut, Direction.NORTH, true);
                }));
        check("the linked channel highlights its 2 Ender Fluid Links", 15000,
                () -> visible(HighlightChannel.FREQUENCY) == 2);
        step("activity: log tanks", 2000, () -> logTanks("linked"));
        step("activity: log tanks again", 300, () -> logTanks("2s later"));
        check("the link pushing water into the channel shows in, the one pulling it out shows out", 10000,
                () -> {
                    LOG.info("[shots] tank flags in {} out {}", activity(actTankIn, Direction.NORTH),
                            activity(actTankOut, Direction.NORTH));
                    return activity(actTankIn, Direction.NORTH) == ActivityTracker.IN
                            && activity(actTankOut, Direction.NORTH) == ActivityTracker.OUT;
                });
        step("activity: stand by the tanks", 300, () -> teleport(actTankIn.offset(1, 0, -4), 0.0F, 15.0F));
        step("shot: activity on GregTech links", 2500, () -> shot("32_activity_gregtech.png"));
        step("activity: switch off", 300, () -> mc.getSingleplayerServer().executeBlocking(() ->
                LensSettings.ACTIVITY.write(serverLens(), 0)));
        check("switching the setting off removes the arrows", 5000,
                () -> HighlightRenderer.lastArrowCount() == 0
                        && net.blumonium.frequencylens.client.ActivityState.isEmpty());
        new MultiblockShots(this).plan();
        // Last, because EMI takes minutes to read some versions of GregTech and can do so during all of the above.
        waitForEmi();
        step("emi: back to the scene", 300, () -> {
            mc.setScreen(null);
            mc.player.getInventory().selected = 0;
            teleport(anchor, 0.0F, 18.0F);
        });
        step("emi: open the lens menu", 2000, () -> mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND));
        check("the lens menu opens for EMI", 10000, () -> mc.screen instanceof net.blumonium.frequencylens.client.LensScreen);
        // --- EMI drag and drop: a real EMI drag of a gold ingot released over the phantom slot ---
        step("emi: start drag", 1000, this::startEmiDrag);
        step("shot: emi dragging", 1500, () -> shot("13_emi_dragging_onto_slot.png"));
        step("emi: release", 10, this::releaseEmiDrag);
        check("EMI drop sets the phantom slot (gold ingot)", 5000,
                () -> isItemFilter(Items.GOLD_INGOT) && mc.player.getInventory().countItem(Items.GOLD_INGOT) == 0);
        check("EMI-set filter searches (1 gold drawer)", 15000, () -> visible(HighlightChannel.SEARCH) == 1);
        step("emi: park mouse", 10, () -> setMouse(mc.mouseHandler, 0, 0));
        step("shot: emi result", 800, () -> shot("14_emi_drop_result.png"));
        // --- EMI fluid drag: water from EMI onto the slot ---
        step("emi fluid: remove the activity scene's tanks, which hold water too", 300, () -> mc.getSingleplayerServer()
                .executeBlocking(() -> List.of(actTankIn, actTankOut).forEach(pos -> mc.getSingleplayerServer().overworld()
                        .setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL))));
        step("emi fluid: start drag", 500, () -> startEmiDrag(dev.emi.emi.api.stack.EmiStack.of(Fluids.WATER)));
        step("emi fluid: release", 500, this::releaseEmiDrag);
        step("emi fluid: park mouse", 10, () -> setMouse(mc.mouseHandler, 0, 0));
        check("EMI fluid drop sets a water filter", 5000, () -> isFluidFilter(Fluids.WATER));
        check("water search finds the blue Ender Fluid Link (1)", 15000, () -> isFluidFilter(Fluids.WATER)
                && visible(HighlightChannel.SEARCH) == 1);
        step("shot: emi fluid result", 300, () -> shot("18_emi_fluid_drop.png"));
        step("quit", 1500, mc::stop);
    }

    BlockPos anchor() {
        return anchor;
    }

    private void createWorld() {
        Minecraft mc = Minecraft.getInstance();
        // createFreshLevel reuses an existing folder's chunks, which would leave a previous run's scene in place.
        java.nio.file.Path old = mc.gameDirectory.toPath().resolve("saves").resolve(WORLD);
        try {
            if (java.nio.file.Files.exists(old)) {
                org.apache.commons.io.FileUtils.deleteDirectory(old.toFile());
            }
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        LevelSettings settings = new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                rules, WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(SEED, false, false),
                Boolean.getBoolean("frequencylens.scenery") ? WorldPresets::createNormalWorldDimensions : ShotDirector::flat);
    }

    /** Flat at the usual height, with room to bury things: made in no time, unlike hills and caves. */
    private static WorldDimensions flat(RegistryAccess registries) {
        FlatLevelGeneratorSettings settings = FlatLevelGeneratorSettings.getDefault(registries.lookupOrThrow(Registries.BIOME),
                registries.lookupOrThrow(Registries.STRUCTURE_SET), registries.lookupOrThrow(Registries.PLACED_FEATURE));
        settings.getLayersInfo().clear();
        settings.getLayersInfo().add(new FlatLayerInfo(1, Blocks.BEDROCK));
        settings.getLayersInfo().add(new FlatLayerInfo(123, Blocks.STONE));
        settings.getLayersInfo().add(new FlatLayerInfo(3, Blocks.DIRT));
        settings.getLayersInfo().add(new FlatLayerInfo(1, Blocks.GRASS_BLOCK));
        settings.updateLayers();
        return WorldPresets.createNormalWorldDimensions(registries)
                .replaceOverworldGenerator(registries, new FlatLevelSource(settings));
    }

    private void buildScene() {
        Minecraft mc = Minecraft.getInstance();
        ServerPlayer player = mc.getSingleplayerServer().getPlayerList().getPlayers().get(0);
        ServerLevel level = player.serverLevel();
        mc.getSingleplayerServer().executeBlocking(() -> {
            level.setDayTime(6000);
            level.setWeatherParameters(100000, 0, false, false);

            BlockPos spawn = player.blockPosition();
            anchor = surface(level, spawn.getX(), spawn.getZ());

            String linked = UUID.randomUUID().toString();
            String decoy = UUID.randomUUID().toString();
            BlockPos decoyPos;

            // Clear a small viewing area in front of the player so nothing blocks the first drawer.
            for (int x = -6; x <= 6; x++) {
                for (int z = -1; z <= 6; z++) {
                    BlockPos ground = surface(level, anchor.getX() + x, anchor.getZ() + z);
                    for (int y = 0; y < 8; y++) {
                        level.setBlock(ground.above(y), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    }
                }
            }

            // Drawer you click (on the surface, facing the player).
            clicked = placeDrawerAtSurface(level, 0, 3, 0, linked);
            // Decoy right next to it on a different frequency: must NOT be highlighted.
            decoyPos = placeDrawerAtSurface(level, 2, 3, 0, decoy);
            placeDrawerAtSurface(level, -2, 3, 0, decoy);

            // Linked drawers hidden in the level geometry.
            placeDrawerAtSurface(level, 6, 12, -5, linked);    // buried
            placeDrawerAtSurface(level, -7, 18, -8, linked);   // buried deeper
            placeDrawerAtSurface(level, 3, 25, -14, linked);   // deep underground
            placeDrawerAtSurface(level, 12, 30, -3, linked);   // buried, further away
            placeDrawerAtSurface(level, -16, 34, 0, linked);   // on the surface, far away
            placeDrawerAtSurface(level, 18, 44, -6, linked);   // far and underground

            // A sealed stone hut with a linked drawer inside it.
            BlockPos hutBase = surface(level, anchor.getX() - 7, anchor.getZ() + 8);
            for (int x = -2; x <= 2; x++) {
                for (int z = -2; z <= 2; z++) {
                    for (int y = 0; y <= 4; y++) {
                        boolean shell = Math.abs(x) == 2 || Math.abs(z) == 2 || y == 0 || y == 4;
                        level.setBlock(hutBase.offset(x, y, z),
                                shell ? Blocks.STONE_BRICKS.defaultBlockState() : Blocks.AIR.defaultBlockState(),
                                Block.UPDATE_ALL);
                    }
                }
            }
            placeDrawer(level, hutBase.above(), linked);

            // A drawer on top of a stone pillar.
            BlockPos pillar = surface(level, anchor.getX() + 8, anchor.getZ() + 9);
            for (int y = 0; y < 5; y++) {
                level.setBlock(pillar.above(y), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
            }
            placeDrawer(level, pillar.above(5), linked);

            // Decoys underground (same scene, different frequency).
            placeDrawerAtSurface(level, -3, 14, -4, decoy);
            placeDrawerAtSurface(level, 9, 20, -6, decoy);

            // A third frequency that also holds diamonds, and a fourth that holds gold.
            String moreDiamonds = UUID.randomUUID().toString();
            String gold = UUID.randomUUID().toString();
            BlockPos diamondsC = placeDrawerAtSurface(level, -11, 22, -3, moreDiamonds);
            placeDrawerAtSurface(level, 14, 13, -2, moreDiamonds);
            BlockPos goldD = placeDrawerAtSurface(level, 4, 16, -3, gold);
            if (level.getBlockEntity(diamondsC) instanceof EnderDrawerTile tile) {
                tile.getStorage().insertItem(0, new ItemStack(Items.DIAMOND, 12), false);
            }
            if (level.getBlockEntity(goldD) instanceof EnderDrawerTile tile) {
                tile.getStorage().insertItem(0, new ItemStack(Items.GOLD_INGOT, 32), false);
            }

            // Emerald drawers, both emptied: one locked to emeralds (still a place for them), one not
            // (it forgets the item once empty, so it must not match).
            BlockPos lockedEmpty = placeDrawerAtSurface(level, -6, 16, -3, UUID.randomUUID().toString());
            BlockPos unlockedEmpty = placeDrawerAtSurface(level, 7, 18, -3, UUID.randomUUID().toString());
            for (BlockPos pos : List.of(lockedEmpty, unlockedEmpty)) {
                if (level.getBlockEntity(pos) instanceof EnderDrawerTile tile) {
                    tile.getStorage().insertItem(0, new ItemStack(Items.EMERALD, 5), false);
                    if (pos.equals(lockedEmpty)) {
                        tile.setLocked(true);
                    }
                    tile.getStorage().extractItem(0, 5, false);
                    LOG.info("[shots] emerald drawer {} locked={} left={}", pos, pos.equals(lockedEmpty),
                            tile.getStorage().getStackInSlot(0));
                }
            }

            // Put something in each shared inventory so the linked drawers visibly match.
            if (level.getBlockEntity(clicked) instanceof EnderDrawerTile tile) {
                tile.getStorage().insertItem(0, new ItemStack(Items.ENDER_PEARL, 64), false);
            }
            // (decoyPos is where the drawer actually went: the surface beside the clicked one can be higher or lower.)
            if (level.getBlockEntity(decoyPos) instanceof EnderDrawerTile tile) {
                tile.getStorage().insertItem(0, new ItemStack(Items.DIAMOND, 64), false);
            }

            buildNormalDrawers(level);
            buildGregTech(level, player);
            buildAe2(level, player);

            player.getInventory().setItem(0, new ItemStack(FrequencyLens.FREQUENCY_LENS.get()));
            player.getInventory().setItem(10, new ItemStack(Items.LAVA_BUCKET));
            player.getInventory().setItem(9, new ItemStack(Items.DIAMOND, 5));
            player.getInventory().setItem(2, new ItemStack(Items.TORCH, 16));
            player.getInventory().selected = 0;
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            player.teleportTo(level, anchor.getX() + 0.5, anchor.getY(), anchor.getZ() + 0.5, 0.0F, 22.0F);
            LOG.info("[shots] scene anchor {} clicked drawer {}", anchor, clicked);
        });
    }

    /**
     * AE2 P2P tunnels. Frequency 1A2B: three tunnels (one by the player, two buried). 7777: a decoy on
     * the top of the first cable bus. One more tunnel has no frequency.
     */
    private void buildAe2(ServerLevel level, ServerPlayer player) {
        p2pA = surface(level, anchor.getX() + 5, anchor.getZ() + 1);
        Ae2Scene.tunnel(level, player, p2pA, Direction.NORTH, 0x1A2B);
        Ae2Scene.tunnel(level, player, p2pA, Direction.UP, 0x7777);
        Ae2Scene.tunnel(level, player, surface(level, anchor.getX() - 8, anchor.getZ() + 6).below(3), Direction.UP,
                0x1A2B);
        Ae2Scene.tunnel(level, player, surface(level, anchor.getX() + 3, anchor.getZ() + 24).below(5),
                Direction.NORTH, 0x1A2B);
        p2pUnset = surface(level, anchor.getX() - 5, anchor.getZ() + 1);
        Ae2Scene.tunnel(level, player, p2pUnset, Direction.NORTH, 0);
    }

    /**
     * GregTech Ender Links. White item channel (diamonds): 3 covers. White fluid channel (lava): 2 covers.
     * Blue fluid channel (water): 1 cover. Shared contents are filled first, so placing or re-channelling a
     * cover never finds an empty entry to delete.
     */
    private void buildGregTech(ServerLevel level, ServerPlayer player) {
        GtScene.fillItems(GtScene.WHITE, new ItemStack(Items.DIAMOND, 16));
        GtScene.fillFluid(GtScene.WHITE, Fluids.LAVA, 16000);
        GtScene.fillFluid(GtScene.BLUE, Fluids.WATER, 8000);

        hullA = surface(level, anchor.getX() + 4, anchor.getZ() + 4);
        GtScene.hull(level, hullA);
        GtScene.itemLink(level, player, hullA, Direction.NORTH, GtScene.WHITE);

        hullB = surface(level, anchor.getX() - 4, anchor.getZ() + 4);
        GtScene.tank(level, hullB);
        GtScene.fluidLink(level, player, hullB, Direction.NORTH, GtScene.WHITE);
        GtScene.itemLink(level, player, hullB, Direction.UP, GtScene.WHITE);
        // The face-grid shots look at this tank from two blocks north; keep trees out of that view.
        for (int north = 1; north <= 2; north++) {
            for (int up = 0; up <= 2; up++) {
                level.setBlock(hullB.north(north).above(up), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
        }

        BlockPos hullC = surface(level, anchor.getX() + 10, anchor.getZ() + 20).below(3);
        GtScene.hull(level, hullC);
        GtScene.itemLink(level, player, hullC, Direction.UP, GtScene.WHITE);

        BlockPos hullD = surface(level, anchor.getX() - 9, anchor.getZ() + 12).below(2);
        GtScene.tank(level, hullD);
        GtScene.fluidLink(level, player, hullD, Direction.UP, GtScene.WHITE);

        BlockPos hullE = surface(level, anchor.getX() + 7, anchor.getZ() + 9);
        GtScene.tank(level, hullE);
        GtScene.fluidLink(level, player, hullE, Direction.NORTH, GtScene.BLUE);
        LOG.info("[shots] GregTech hulls A {} B {} C {} D {} E {}", hullA, hullB, hullC, hullD, hullE);
    }

    private void useLensOnHull() {
        Minecraft mc = Minecraft.getInstance();
        mc.player.getInventory().selected = 0;
        Vec3 hit = new Vec3(hullA.getX() + 0.5, hullA.getY() + 0.5, hullA.getZ());
        BlockHitResult result = new BlockHitResult(hit, Direction.NORTH, hullA, false);
        LOG.info("[shots] useItemOn hull result: {}", mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, result));
    }

    /** A point on the north face of {@code pos}, {@code x} from its west edge and {@code y} up from its bottom. */
    private static Vec3 faceCell(BlockPos pos, double x, double y) {
        return new Vec3(pos.getX() + x, pos.getY() + y, pos.getZ());
    }

    void aimAt(Vec3 target) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 eye = mc.player.getEyePosition();
        Vec3 d = target.subtract(eye);
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
        look(null, yaw, pitch);
    }

    private void clickFace(BlockPos pos, double x, double y) {
        Minecraft mc = Minecraft.getInstance();
        mc.player.getInventory().selected = 0;
        BlockHitResult result = new BlockHitResult(faceCell(pos, x, y), Direction.NORTH, pos, false);
        LOG.info("[shots] useItemOn face ({}, {}): {}", x, y,
                mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, result));
    }

    /** Right-clicks the middle of a block's {@code side} face with the lens. */
    private void clickSide(BlockPos pos, Direction side) {
        Minecraft mc = Minecraft.getInstance();
        mc.player.getInventory().selected = 0;
        Vec3 hit = Vec3.atCenterOf(pos).add(side.getStepX() * 0.5, side.getStepY() * 0.5, side.getStepZ() * 0.5);
        LOG.info("[shots] useItemOn {} side: {}", side,
                mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(hit, side, pos, false)));
    }

    @org.jetbrains.annotations.Nullable
    private String lensFrequency() {
        return net.blumonium.frequencylens.item.LensData.getFrequency(serverLens());
    }

    String actionBar() {
        try {
            java.lang.reflect.Field field = net.minecraft.client.gui.Gui.class.getDeclaredField("overlayMessageString");
            field.setAccessible(true);
            Component message = (Component) field.get(Minecraft.getInstance().gui);
            return message == null ? "" : message.getString();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private net.blumonium.frequencylens.client.LensScreen lensScreen() {
        return (net.blumonium.frequencylens.client.LensScreen) Minecraft.getInstance().screen;
    }

    private void hoverStatus() {
        Minecraft mc = Minecraft.getInstance();
        int[] c = lensScreen().statusCenter();
        double scale = mc.getWindow().getGuiScale();
        setMouse(mc.mouseHandler, c[0] * scale, c[1] * scale);
    }

    private LensSettingsScreen settingsScreen() {
        return (LensSettingsScreen) Minecraft.getInstance().screen;
    }

    /** Moves the mouse to a GUI-space point. */
    void hover(int[] c) {
        Minecraft mc = Minecraft.getInstance();
        double scale = mc.getWindow().getGuiScale();
        setMouse(mc.mouseHandler, c[0] * scale, c[1] * scale);
    }

    /** Moves the mouse to a GUI-space point and left-clicks there through the open screen's input handling. */
    void clickAt(int[] c) {
        hover(c);
        Minecraft.getInstance().screen.mouseClicked(c[0], c[1], 0);
    }

    private ItemStack serverLens() {
        return Minecraft.getInstance().getSingleplayerServer().getPlayerList().getPlayers().get(0)
                .getInventory().getItem(0);
    }

    private boolean isItemFilter(net.minecraft.world.item.Item item) {
        LensFilter filter = lensFilter();
        return filter != null && filter.asItem() == item;
    }

    private boolean isFluidFilter(net.minecraft.world.level.material.Fluid fluid) {
        LensFilter filter = lensFilter();
        return filter != null && filter.asFluid() == fluid;
    }

    BlockPos surface(ServerLevel level, int x, int z) {
        level.getChunk(x >> 4, z >> 4);
        return new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
    }

    private BlockPos placeDrawerAtSurface(ServerLevel level, int dx, int dz, int dy, String frequency) {
        BlockPos pos = surface(level, anchor.getX() + dx, anchor.getZ() + dz).above(dy);
        if (dy >= 0) {
            // Make sure nothing (e.g. a tree trunk) sits in the drawer's spot.
            level.setBlock(pos.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        return placeDrawer(level, pos, frequency);
    }

    /**
     * Normal (non-ender) drawers for the redstone search: a standard drawer by the spawn and a buried
     * compacting drawer holding redstone, an oak 2x2 holding cobblestone (must not match), and an Ender
     * Drawer with redstone on its own frequency.
     */
    private void buildNormalDrawers(ServerLevel level) {
        BlockPos oak = surface(level, anchor.getX() - 1, anchor.getZ() + 6);
        level.setBlock(oak.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        placeNormalDrawer(level, oak, "oak_1", new ItemStack(Items.REDSTONE, 64));
        placeNormalDrawer(level, surface(level, anchor.getX() + 3, anchor.getZ() + 12).below(3), "compacting_drawer",
                new ItemStack(Items.REDSTONE, 90));
        BlockPos decoy = surface(level, anchor.getX() + 1, anchor.getZ() + 6);
        level.setBlock(decoy.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        placeNormalDrawer(level, decoy, "oak_2", new ItemStack(Items.COBBLESTONE, 64));
        // Emptied of lapis: a standard and a compacting drawer locked to it (still places for it), and an
        // unlocked standard drawer (forgets the item once empty, so it must not match).
        emptiedDrawer(level, surface(level, anchor.getX() - 3, anchor.getZ() + 14).below(2), "oak_1", true);
        emptiedDrawer(level, surface(level, anchor.getX() + 5, anchor.getZ() + 15).below(2), "compacting_drawer", true);
        emptiedDrawer(level, surface(level, anchor.getX(), anchor.getZ() + 16).below(2), "oak_1", false);
        BlockPos ender = placeDrawerAtSurface(level, -10, 9, 0, UUID.randomUUID().toString());
        if (level.getBlockEntity(ender) instanceof EnderDrawerTile tile) {
            tile.getStorage().insertItem(0, new ItemStack(Items.REDSTONE, 16), false);
        }
    }

    private int activity(BlockPos pos, Direction face) {
        return net.blumonium.frequencylens.client.ActivityState.flags(pos, face);
    }

    /**
     * The activity scene, north of the spawn, all holding copper: a drawer a hopper fills, one a hopper below
     * empties, one with both, an idle one; two Ender Drawers on one frequency with a hopper on the first; and
     * a storage controller, fed by a hopper, linked to one of two Ender Drawers on another frequency. Plus two
     * GregTech tanks on one Ender Fluid Link channel, the first pushing water in, the second pulling it out.
     */
    private void buildActivity(ServerLevel level) {
        int z = anchor.getZ() - 10;
        int tankZ = z - 4;
        // A flat, cleared patch so every block in the scene sits on the same floor.
        for (int x = anchor.getX() - 8; x <= anchor.getX() + 13; x++) {
            for (int zz = tankZ - 1; zz <= z + 1; zz++) {
                level.setBlock(new BlockPos(x, anchor.getY() - 1, zz), Blocks.GRASS_BLOCK.defaultBlockState(),
                        Block.UPDATE_ALL);
                for (int up = 0; up <= 7; up++) {
                    level.setBlock(new BlockPos(x, anchor.getY() + up, zz), Blocks.AIR.defaultBlockState(),
                            Block.UPDATE_ALL);
                }
            }
        }
        actIn = activitySpot(-6, z, 0);
        placeNormalDrawer(level, actIn, "oak_1", new ItemStack(Items.COPPER_INGOT, 64));
        hopper(level, actIn.above());
        actOut = activitySpot(-4, z, 1);
        placeNormalDrawer(level, actOut, "oak_1", new ItemStack(Items.COPPER_INGOT, 64 * 30));
        hopper(level, actOut.below()).clearContent();
        actBoth = activitySpot(-2, z, 1);
        placeNormalDrawer(level, actBoth, "oak_1", new ItemStack(Items.COPPER_INGOT, 64));
        hopper(level, actBoth.above());
        hopper(level, actBoth.below()).clearContent();
        actIdle = activitySpot(0, z, 0);
        placeNormalDrawer(level, actIdle, "oak_1", new ItemStack(Items.COPPER_INGOT, 64));

        actEnderFrequency = UUID.randomUUID().toString();
        actEnderFed = placeDrawer(level, activitySpot(2, z, 0), actEnderFrequency);
        actEnderIdle = placeDrawer(level, activitySpot(4, z, 0), actEnderFrequency);
        if (level.getBlockEntity(actEnderFed) instanceof EnderDrawerTile tile) {
            tile.getStorage().insertItem(0, new ItemStack(Items.COPPER_INGOT, 64), false);
        }
        hopper(level, actEnderFed.above());

        String linkedFrequency = UUID.randomUUID().toString();
        actController = activitySpot(7, z, 0);
        actLinked = placeDrawer(level, activitySpot(8, z, 0), linkedFrequency);
        actUnlinked = placeDrawer(level, activitySpot(11, z, 0), linkedFrequency);
        if (level.getBlockEntity(actLinked) instanceof EnderDrawerTile tile) {
            tile.getStorage().insertItem(0, new ItemStack(Items.COPPER_INGOT, 64), false);
        }
        Block controller = ForgeRegistries.BLOCKS.getValue(FrequencyLens.id("functionalstorage", "storage_controller"));
        level.setBlock(actController, facing(controller.defaultBlockState(), Direction.NORTH), Block.UPDATE_ALL);
        if (level.getBlockEntity(actController) instanceof com.buuz135.functionalstorage.block.tile.StorageControllerTile<?> tile) {
            tile.addConnectedDrawers(com.buuz135.functionalstorage.item.LinkingToolItem.ActionMode.ADD, actLinked);
        }
        hopper(level, actController.above());
        LOG.info("[shots] activity scene in {} out {} both {} idle {} ender {}/{} controller {} linked {} unlinked {}",
                actIn, actOut, actBoth, actIdle, actEnderFed, actEnderIdle, actController, actLinked, actUnlinked);

        ServerPlayer player = level.getServer().getPlayerList().getPlayers().get(0);
        GtScene.fillFluid(GtScene.GREEN, Fluids.WATER, 1000);
        actTankIn = activitySpot(3, tankZ, 0);
        actTankOut = activitySpot(5, tankZ, 0);
        GtScene.tank(level, actTankIn);
        GtScene.tank(level, actTankOut);
        GtScene.fill(level, actTankIn, Fluids.WATER, 1_000_000);
        GtScene.activeFluidLink(level, player, actTankIn, Direction.NORTH, GtScene.GREEN, true);
        GtScene.activeFluidLink(level, player, actTankOut, Direction.NORTH, GtScene.GREEN, false);
        LOG.info("[shots] activity tanks in {} out {}", actTankIn, actTankOut);
    }

    /** A spot on the activity floor, {@code dx} from the anchor on row {@code z}, {@code dy} above the floor. */
    private BlockPos activitySpot(int dx, int z, int dy) {
        return new BlockPos(anchor.getX() + dx, anchor.getY() + dy, z);
    }

    private void logTanks(String when) {
        mc().getSingleplayerServer().executeBlocking(() -> GtScene.logActivityTanks(
                mc().getSingleplayerServer().overworld(), when, actTankIn, actTankOut));
    }

    private static Minecraft mc() {
        return Minecraft.getInstance();
    }

    /** A hopper (pointing down) holding 5 stacks of copper. */
    private static net.minecraft.world.level.block.entity.HopperBlockEntity hopper(ServerLevel level, BlockPos pos) {
        level.setBlock(pos, Blocks.HOPPER.defaultBlockState(), Block.UPDATE_ALL);
        var hopper = (net.minecraft.world.level.block.entity.HopperBlockEntity) level.getBlockEntity(pos);
        for (int slot = 0; slot < hopper.getContainerSize(); slot++) {
            hopper.setItem(slot, new ItemStack(Items.COPPER_INGOT, 64));
        }
        return hopper;
    }

    private void emptiedDrawer(ServerLevel level, BlockPos pos, String blockId, boolean locked) {
        placeNormalDrawer(level, pos, blockId, new ItemStack(Items.LAPIS_LAZULI, 18));
        if (level.getBlockEntity(pos) instanceof com.buuz135.functionalstorage.block.tile.ItemControllableDrawerTile<?> tile) {
            tile.setLocked(locked);
            net.minecraftforge.items.IItemHandler storage = tile.getStorage();
            for (int slot = 0; slot < storage.getSlots(); slot++) {
                for (int i = 0; i < 100 && !storage.getStackInSlot(slot).isEmpty(); i++) {
                    storage.extractItem(slot, 64, false);
                }
            }
            List<String> slots = new java.util.ArrayList<>();
            for (int slot = 0; slot < storage.getSlots(); slot++) {
                slots.add(storage.getStackInSlot(slot).toString());
            }
            LOG.info("[shots] emptied {} at {} locked={} now {}", blockId, pos, locked, slots);
        }
    }

    private void placeNormalDrawer(ServerLevel level, BlockPos pos, String blockId, ItemStack contents) {
        Block block = ForgeRegistries.BLOCKS.getValue(FrequencyLens.id("functionalstorage", blockId));
        level.setBlock(pos, facing(block.defaultBlockState(), Direction.NORTH), Block.UPDATE_ALL);
        if (level.getBlockEntity(pos) instanceof com.buuz135.functionalstorage.block.tile.ItemControllableDrawerTile<?> tile) {
            net.minecraftforge.items.IItemHandler storage = tile.getStorage();
            if (storage instanceof com.buuz135.functionalstorage.inventory.CompactingInventoryHandler compacting
                    && !compacting.isSetup()) {
                // A compacting drawer only accepts items once it knows its recipe chain; the tile
                // does this on the first right-click, so mirror it here.
                com.buuz135.functionalstorage.util.CompactingUtil util =
                        new com.buuz135.functionalstorage.util.CompactingUtil(level, blockId.contains("simple") ? 2 : 3);
                util.setup(contents.copyWithCount(1));
                compacting.setup(util);
            }
            ItemStack rest = contents.copy();
            for (int slot = 0; slot < storage.getSlots() && !rest.isEmpty(); slot++) {
                rest = storage.insertItem(slot, rest, false);
            }
            List<String> slots = new java.util.ArrayList<>();
            for (int slot = 0; slot < storage.getSlots(); slot++) {
                slots.add(storage.getStackInSlot(slot).toString());
            }
            LOG.info("[shots] {} at {} holds {}", blockId, pos, slots);
        } else {
            LOG.warn("[shots] no drawer block entity for {} at {}", blockId, pos);
        }
    }

    private BlockPos placeDrawer(ServerLevel level, BlockPos pos, String frequency) {
        Block block = ForgeRegistries.BLOCKS.getValue(FrequencyLens.id("functionalstorage", "ender_drawer"));
        BlockState state = facing(block.defaultBlockState(), Direction.NORTH);
        level.setBlock(pos, state, Block.UPDATE_ALL);
        if (level.getBlockEntity(pos) instanceof EnderDrawerTile tile) {
            tile.setFrequency(frequency);
            tile.setChanged();
        } else {
            LOG.warn("[shots] no EnderDrawerTile at {}", pos);
        }
        return pos;
    }

    static BlockState facing(BlockState state, Direction direction) {
        for (Property<?> property : state.getProperties()) {
            if (property instanceof DirectionProperty dir && dir.getPossibleValues().contains(direction)) {
                state = state.setValue(dir, direction);
            }
        }
        return state;
    }

    void teleport(BlockPos pos, float yaw, float pitch) {
        Minecraft mc = Minecraft.getInstance();
        mc.getSingleplayerServer().executeBlocking(() -> {
            ServerPlayer player = mc.getSingleplayerServer().getPlayerList().getPlayers().get(0);
            player.teleportTo(player.serverLevel(), pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, yaw, pitch);
        });
        look(pos, yaw, pitch);
    }

    private void look(BlockPos ignored, float yaw, float pitch) {
        Minecraft mc = Minecraft.getInstance();
        mc.player.setYRot(yaw);
        mc.player.setXRot(pitch);
        mc.player.yRotO = yaw;
        mc.player.xRotO = pitch;
    }

    private void useLens() {
        Minecraft mc = Minecraft.getInstance();
        Vec3 hit = new Vec3(clicked.getX() + 0.5, clicked.getY() + 0.5, clicked.getZ());
        BlockHitResult result = new BlockHitResult(hit, Direction.NORTH, clicked, false);
        var interaction = mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, result);
        if (interaction.shouldSwing()) {
            mc.player.swing(InteractionHand.MAIN_HAND);
        }
        LOG.info("[shots] useItemOn result: {}", interaction);
    }

    private int visible(HighlightChannel channel) {
        return net.blumonium.frequencylens.client.HighlightRenderer.visibleTargets(channel).size();
    }

    /** Presses the swap-offhand key's action (same packet the F key sends). */
    private void swapOffhand() {
        Minecraft mc = Minecraft.getInstance();
        mc.player.connection.send(new net.minecraft.network.protocol.game.ServerboundPlayerActionPacket(
                net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND,
                BlockPos.ZERO, Direction.DOWN));
    }

    private double[] filterSlotGuiCenter() {
        Minecraft mc = Minecraft.getInstance();
        var screen = (net.blumonium.frequencylens.client.LensScreen) mc.screen;
        return new double[]{screen.getGuiLeft() + net.blumonium.frequencylens.menu.LensMenu.FILTER_X + 8,
                screen.getGuiTop() + net.blumonium.frequencylens.menu.LensMenu.FILTER_Y + 8};
    }

    private void startEmiDrag() {
        startEmiDrag(dev.emi.emi.api.stack.EmiStack.of(new ItemStack(Items.GOLD_INGOT)));
    }

    private void startEmiDrag(dev.emi.emi.api.stack.EmiStack gold) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof net.blumonium.frequencylens.client.LensScreen)) {
            LOG.warn("[shots] lens screen not open for EMI test: {}", mc.screen);
            return;
        }
        // EMI sets pressedStack on mouse-down over its item list, then draggedStack once the mouse moves.
        try {
            Field pressed = dev.emi.emi.screen.EmiScreenManager.class.getDeclaredField("pressedStack");
            pressed.setAccessible(true);
            pressed.set(null, gold);
        } catch (ReflectiveOperationException e) {
            LOG.warn("[shots] could not set EMI pressedStack", e);
        }
        dev.emi.emi.screen.EmiScreenManager.draggedStack = gold;
        double[] c = filterSlotGuiCenter();
        double scale = mc.getWindow().getGuiScale();
        setMouse(mc.mouseHandler, c[0] * scale, c[1] * scale);
    }

    private void releaseEmiDrag() {
        double[] c = filterSlotGuiCenter();
        boolean handled = dev.emi.emi.screen.EmiScreenManager.mouseReleased(c[0], c[1], 0);
        LOG.info("[shots] EMI mouseReleased handled={}", handled);
    }

    private LensFilter lensFilter() {
        return net.blumonium.frequencylens.item.LensData.getFilter(serverLens());
    }

    void verify(String name, boolean ok) {
        LOG.info("[shots] CHECK {}: {}", ok ? "PASS" : "FAIL", name);
    }

    private void click(int slot) {
        Minecraft mc = Minecraft.getInstance();
        mc.gameMode.handleInventoryMouseClick(mc.player.containerMenu.containerId, slot, 0,
                net.minecraft.world.inventory.ClickType.PICKUP, mc.player);
    }

    private void openCraftingWithRecipe() {
        Minecraft mc = Minecraft.getInstance();
        // Stand in front of a crafting table, open it and lay out the recipe in the grid.
        mc.getSingleplayerServer().executeBlocking(() -> {
            ServerPlayer player = mc.getSingleplayerServer().getPlayerList().getPlayers().get(0);
            ServerLevel level = player.serverLevel();
            craftingTable = anchor.offset(0, 0, -2);
            level.setBlock(craftingTable, Blocks.CRAFTING_TABLE.defaultBlockState(), Block.UPDATE_ALL);
            player.teleportTo(level, anchor.getX() + 0.5, anchor.getY(), anchor.getZ() + 0.5, 180.0F, 30.0F);
            player.openMenu(Blocks.CRAFTING_TABLE.defaultBlockState().getMenuProvider(level, craftingTable));
            if (player.containerMenu instanceof CraftingMenu menu) {
                ItemStack pane = new ItemStack(Items.GLASS_PANE);
                ItemStack eye = new ItemStack(Items.ENDER_EYE);
                ItemStack stick = new ItemStack(Items.STICK);
                // Grid slots are 1..9 (slot 0 is the result).
                ItemStack[] grid = {
                        ItemStack.EMPTY, pane, ItemStack.EMPTY,
                        pane, eye, pane,
                        stick, ItemStack.EMPTY, ItemStack.EMPTY};
                for (int i = 0; i < 9; i++) {
                    menu.getSlot(1 + i).set(grid[i].copy());
                }
                menu.broadcastChanges();
            }
        });
    }

    private void hoverHotbarLens() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == null) {
            LOG.warn("[shots] crafting screen did not open");
            return;
        }
        int guiW = mc.getWindow().getGuiScaledWidth();
        int guiH = mc.getWindow().getGuiScaledHeight();
        int left = (guiW - 176) / 2;
        int top = (guiH - 166) / 2;
        // First hotbar slot is at (8, 142) in the crafting screen; aim at its centre.
        double guiX = left + 8 + 8;
        double guiY = top + 142 + 8;
        double scale = mc.getWindow().getGuiScale();
        setMouse(mc.mouseHandler, guiX * scale, guiY * scale);
    }

    private static void setMouse(MouseHandler handler, double x, double y) {
        try {
            Field fx = MouseHandler.class.getDeclaredField("xpos");
            Field fy = MouseHandler.class.getDeclaredField("ypos");
            fx.setAccessible(true);
            fy.setAccessible(true);
            fx.setDouble(handler, x);
            fy.setDouble(handler, y);
        } catch (ReflectiveOperationException e) {
            LOG.warn("[shots] could not move mouse", e);
        }
    }

    void shot(String name) {
        Minecraft mc = Minecraft.getInstance();
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(),
                message -> LOG.info("[shots] {}", message.getString()));
    }
}
