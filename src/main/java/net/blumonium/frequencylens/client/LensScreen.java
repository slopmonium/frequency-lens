package net.blumonium.frequencylens.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.blumonium.frequencylens.FrequencyLens;
import net.blumonium.frequencylens.client.settings.LensSettingsScreen;
import net.blumonium.frequencylens.item.LensData;
import net.blumonium.frequencylens.menu.LensMenu;
import net.blumonium.frequencylens.network.HighlightChannel;
import net.blumonium.frequencylens.network.LensNetwork;
import net.blumonium.frequencylens.network.SetFilterPacket;
import net.blumonium.frequencylens.scan.Frequencies;
import net.blumonium.frequencylens.scan.LensFilter;
import net.blumonium.frequencylens.scan.SourceType;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions;
import net.minecraftforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Themed search panel on top, vanilla player-inventory section below. The lower half is drawn
 * straight from Minecraft's own container texture, so it matches vanilla and any resource pack.
 *
 * <p>The panel holds the phantom filter slot (an item, or a fluid drawn from its texture), the status
 * of the search, and a tray summarising which storage kinds are searched, with a gear button that opens
 * the {@link LensSettingsScreen}.
 */
public class LensScreen extends AbstractContainerScreen<LensMenu> {
    /** The panel, plus button sprites shared with the settings screen (see tools/gen_gui_texture.py). */
    public static final ResourceLocation PANEL =
            FrequencyLens.id("textures/gui/frequency_lens.png");
    public static final int BUTTONS_V = 128;
    public static final int HOVER_U = 40;
    public static final int GEAR_U = 80;
    public static final int BACK_U = 100;
    /** Vanilla chest texture; its bottom 96 rows are the standard player-inventory section. */
    private static final ResourceLocation VANILLA_INVENTORY =
            FrequencyLens.id("minecraft", "textures/gui/container/generic_54.png");
    private static final int INVENTORY_SECTION_V = 126;
    private static final int INVENTORY_SECTION_HEIGHT = 96;

    // The tray at the bottom of the panel: a summary of the searched kinds, and the settings button.
    private static final int TRAY_Y = 89;
    private static final int BUTTON_SIZE = 20;
    private static final int GEAR_X = 176 - 10 - BUTTON_SIZE;

    private static final int TITLE_COLOR = 0xEAD9FF;
    private static final int STATUS_COLOR = 0xFFD45A;
    private static final int STATUS_Y = 66;
    private static final int LEGEND_MAX_LINES = 12;
    private static final int DIM_COLOR = 0xB49AD6;

    public LensScreen(LensMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = 176;
        this.imageHeight = LensMenu.PANEL_HEIGHT + INVENTORY_SECTION_HEIGHT;
        this.inventoryLabelY = this.imageHeight - 94;
    }

    @Override
    protected void init() {
        super.init();
        this.titleLabelX = (this.imageWidth - this.font.width(this.title)) / 2;
    }

    // ---- rendering -------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);

        List<Component> legend = isStatusHovered(mouseX, mouseY) ? legendTooltip() : null;
        if (isOverGear(mouseX, mouseY)) {
            graphics.renderComponentTooltip(font, List.of(Component.translatable("gui.frequencylens.settings"),
                    Component.translatable("gui.frequencylens.settings.hint").withStyle(ChatFormatting.GRAY)),
                    mouseX, mouseY);
        } else if (isOverSearchSummary(mouseX, mouseY)) {
            graphics.renderComponentTooltip(font, searchSummaryTooltip(), mouseX, mouseY);
        } else if (legend != null) {
            graphics.renderComponentTooltip(font, legend, mouseX, mouseY);
        } else if (hoveredSlot != null && hoveredSlot.index == LensMenu.FILTER_SLOT && menu.getCarried().isEmpty()) {
            LensFilter filter = menu.getFilter();
            if (filter != null && filter.kind() == LensFilter.Kind.FLUID) {
                graphics.renderComponentTooltip(font, List.of(filter.displayName(),
                        Component.translatable("gui.frequencylens.fluid").withStyle(ChatFormatting.GRAY)),
                        mouseX, mouseY);
            } else if (filter == null) {
                graphics.renderComponentTooltip(font, List.of(
                        Component.translatable("gui.frequencylens.filter_hint"),
                        Component.translatable("gui.frequencylens.filter_hint_fluid").withStyle(ChatFormatting.GRAY)),
                        mouseX, mouseY);
            }
        }
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.blit(PANEL, leftPos, topPos, 0, 0, imageWidth, LensMenu.PANEL_HEIGHT);
        graphics.blit(VANILLA_INVENTORY, leftPos, topPos + LensMenu.PANEL_HEIGHT, 0, INVENTORY_SECTION_V,
                imageWidth, INVENTORY_SECTION_HEIGHT);

        LensFilter filter = menu.getFilter();
        Fluid fluid = filter == null ? null : filter.asFluid();
        if (fluid != null) {
            renderFluid(graphics, fluid, leftPos + LensMenu.FILTER_X, topPos + LensMenu.FILTER_Y);
        }

        graphics.blit(PANEL, leftPos + GEAR_X, topPos + TRAY_Y, GEAR_U, BUTTONS_V, BUTTON_SIZE, BUTTON_SIZE);
        if (isOverGear(mouseX, mouseY)) {
            graphics.blit(PANEL, leftPos + GEAR_X, topPos + TRAY_Y, HOVER_U, BUTTONS_V, BUTTON_SIZE, BUTTON_SIZE);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(font, title, titleLabelX, titleLabelY, TITLE_COLOR, false);
        graphics.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, 0x404040, false);

        centered(graphics, statusLine(), STATUS_Y, STATUS_COLOR);
        String frequency = LensData.getFrequency(minecraft.player.getItemInHand(menu.getHand()));
        Component linked = frequency == null
                ? Component.translatable("gui.frequencylens.unlinked")
                : Component.translatable("gui.frequencylens.linked", Frequencies.describe(frequency));
        centered(graphics, linked, 77, DIM_COLOR);

        graphics.drawString(font, searchSummary(), 10, TRAY_Y + (BUTTON_SIZE - 8) / 2, DIM_COLOR, false);
    }

    /** Draws a fluid's still texture, tinted, as a 16x16 icon. */
    private void renderFluid(GuiGraphics graphics, Fluid fluid, int x, int y) {
        FluidStack stack = new FluidStack(fluid, 1000);
        IClientFluidTypeExtensions extensions = IClientFluidTypeExtensions.of(fluid);
        ResourceLocation still = extensions.getStillTexture(stack);
        if (still == null) {
            return;
        }
        TextureAtlasSprite sprite = minecraft.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(still);
        int tint = extensions.getTintColor(stack);
        RenderSystem.setShaderColor((tint >> 16 & 0xFF) / 255.0F, (tint >> 8 & 0xFF) / 255.0F,
                (tint & 0xFF) / 255.0F, 1.0F);
        graphics.blit(x, y, 0, 16, 16, sprite);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    private Component statusLine() {
        LensFilter filter = menu.getFilter();
        if (filter == null) {
            return Component.translatable("gui.frequencylens.insert");
        }
        if (!SourceType.anyCanHold(menu.getSources(), filter.kind())) {
            return Component.translatable(filter.kind() == LensFilter.Kind.FLUID
                    ? "gui.frequencylens.no_sources.fluid" : "gui.frequencylens.no_sources.item");
        }
        HighlightState.Entry entry = HighlightState.get(HighlightChannel.SEARCH);
        if (!entry.key().equals(LensData.searchKey(filter, menu.getSources()))
                || entry.status() == HighlightState.Status.SEARCHING) {
            int dots = (int) (Util.getMillis() / 350L % 4L);
            return Component.translatable("gui.frequencylens.searching", ".".repeat(dots));
        }
        if (entry.status() == HighlightState.Status.RESULT && !entry.targets().isEmpty()) {
            int frequencies = Frequencies.countFrequencies(entry.frequencies());
            return frequencies == 0
                    ? LensData.count("places", entry.targets().size())
                    : Component.translatable("gui.frequencylens.found",
                            LensData.count("places", entry.targets().size()),
                            LensData.count("frequencies", frequencies));
        }
        return Component.translatable("gui.frequencylens.not_found");
    }

    /** Screen coordinates of the middle of the status line (used by the dev screenshot harness). */
    public int[] statusCenter() {
        return new int[] {leftPos + imageWidth / 2, topPos + STATUS_Y + font.lineHeight / 2};
    }

    private boolean isStatusHovered(int mouseX, int mouseY) {
        int width = font.width(statusLine());
        int x = leftPos + (imageWidth - width) / 2;
        int y = topPos + STATUS_Y;
        return mouseX >= x - 2 && mouseX < x + width + 2 && mouseY >= y - 2 && mouseY < y + font.lineHeight + 1;
    }

    /**
     * The search result's colour key: one line per frequency, most places first, each with a swatch in the
     * colour its storages are outlined in. Null when there is no result to explain.
     */
    @Nullable
    public List<Component> legendTooltip() {
        LensFilter filter = menu.getFilter();
        HighlightState.Entry entry = HighlightState.get(HighlightChannel.SEARCH);
        if (filter == null || entry.status() != HighlightState.Status.RESULT || entry.targets().isEmpty()
                || !entry.key().equals(LensData.searchKey(filter, menu.getSources()))) {
            return null;
        }
        List<Integer> groups = new ArrayList<>();
        for (int i = 0; i < entry.groups(); i++) {
            groups.add(i);
        }
        groups.sort((a, b) -> entry.counts()[b] != entry.counts()[a]
                ? Integer.compare(entry.counts()[b], entry.counts()[a])
                : entry.frequencies().get(a).compareTo(entry.frequencies().get(b)));

        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("gui.frequencylens.legend", filter.displayName()));
        int shown = Math.min(groups.size(), LEGEND_MAX_LINES);
        for (int i = 0; i < shown; i++) {
            int group = groups.get(i);
            int color = entry.color(group, 0xFFFFFF);
            lines.add(Component.literal("\u25A0 ").withStyle(style -> style.withColor(color))
                    .append(Frequencies.describe(entry.frequencies().get(group)).copy()
                            .withStyle(style -> style.withColor(color)))
                    .append(Component.literal("  ").append(LensData.count("places", entry.counts()[group]))
                            .withStyle(ChatFormatting.GRAY)));
        }
        if (groups.size() > shown) {
            lines.add(Component.translatable("gui.frequencylens.legend_more", groups.size() - shown)
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        return lines;
    }

    /** "Searching all kinds", or how many of them, for the tray. */
    private Component searchSummary() {
        List<SourceType> available = SourceType.searchable();
        int searched = 0;
        for (SourceType type : available) {
            if (menu.isSearched(type)) {
                searched++;
            }
        }
        return searched == available.size()
                ? Component.translatable("gui.frequencylens.searching_all")
                : Component.translatable("gui.frequencylens.searching_some", searched, available.size());
    }

    private List<Component> searchSummaryTooltip() {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("gui.frequencylens.setting.search_in"));
        for (SourceType type : SourceType.searchable()) {
            boolean on = menu.isSearched(type);
            lines.add(Component.literal(on ? "\u2714 " : "\u2718 ").withStyle(on ? ChatFormatting.GREEN : ChatFormatting.RED)
                    .append(type.displayName().copy().withStyle(on ? ChatFormatting.WHITE : ChatFormatting.GRAY)));
        }
        lines.add(Component.translatable("gui.frequencylens.searching_change").withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }

    // ---- input -----------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && isOverGear(mouseX, mouseY)) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
            openSettings();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    /** Opens the lens settings over this menu; the menu stays open underneath. */
    public void openSettings() {
        minecraft.setScreen(new LensSettingsScreen(this));
    }

    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY, int left, int top, int button) {
        return !isOverGear(mouseX, mouseY) && super.hasClickedOutside(mouseX, mouseY, left, top, button);
    }

    /**
     * Asks the server to set the phantom slot. Used by recipe-viewer drag and drop (EMI), where the
     * dropped stack is not a real item that could be clicked into the slot.
     */
    public void requestFilter(@Nullable LensFilter filter) {
        if (filter == null || !filter.isValid()) {
            return;
        }
        menu.applyFilter(filter); // immediate client-side feedback; the server's copy is authoritative
        LensNetwork.sendToServer(new SetFilterPacket(menu.containerId, filter));
    }

    /** Convenience for item stacks (EMI item drops). */
    public void requestFilter(ItemStack stack) {
        requestFilter(LensFilter.item(stack));
    }

    // ---- layout ----------------------------------------------------------------------------------

    /** Screen-space position of the settings button, for tests and tooling. */
    public int[] settingsButtonCenter() {
        return new int[] {leftPos + GEAR_X + BUTTON_SIZE / 2, topPos + TRAY_Y + BUTTON_SIZE / 2};
    }

    private boolean isOverGear(double mouseX, double mouseY) {
        double x = mouseX - leftPos - GEAR_X;
        double y = mouseY - topPos - TRAY_Y;
        return x >= 0 && x < BUTTON_SIZE && y >= 0 && y < BUTTON_SIZE;
    }

    private boolean isOverSearchSummary(double mouseX, double mouseY) {
        double x = mouseX - leftPos - 10;
        double y = mouseY - topPos - TRAY_Y;
        return x >= 0 && x < font.width(searchSummary()) && y >= 0 && y < BUTTON_SIZE;
    }

    private void centered(GuiGraphics graphics, Component text, int y, int color) {
        graphics.drawString(font, text, (imageWidth - font.width(text)) / 2, y, color, false);
    }
}
