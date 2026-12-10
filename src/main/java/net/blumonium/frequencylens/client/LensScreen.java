package net.blumonium.frequencylens.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.blumonium.frequencylens.FrequencyLens;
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
 * of the search, and a row of toggles choosing which storage kinds the search covers.
 */
public class LensScreen extends AbstractContainerScreen<LensMenu> {
    private static final ResourceLocation PANEL =
            FrequencyLens.id("textures/gui/frequency_lens.png");
    /** Vanilla chest texture; its bottom 96 rows are the standard player-inventory section. */
    private static final ResourceLocation VANILLA_INVENTORY =
            FrequencyLens.id("minecraft", "textures/gui/container/generic_54.png");
    private static final int INVENTORY_SECTION_V = 126;
    private static final int INVENTORY_SECTION_HEIGHT = 96;

    // Source toggles, in the tray at the bottom of the panel (see tools/gen_gui_texture.py).
    private static final int TOGGLE_SIZE = 20;
    private static final int TOGGLE_GAP = 2;
    private static final int TOGGLE_Y = 89;
    private static final int TOGGLE_RIGHT = 10;
    private static final int TOGGLE_V = 128;
    private static final int TOGGLE_ON_U = 0;
    private static final int TOGGLE_OFF_U = 20;
    private static final int TOGGLE_HOVER_U = 40;
    private static final int CROSS_U = 60;
    private static final int CROSS_SIZE = 9;

    private static final int TITLE_COLOR = 0xEAD9FF;
    private static final int STATUS_COLOR = 0xFFD45A;
    private static final int STATUS_Y = 66;
    private static final int LEGEND_MAX_LINES = 12;
    private static final int DIM_COLOR = 0xB49AD6;

    private final List<SourceType> toggles = SourceType.available();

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

        SourceType toggle = toggleAt(mouseX, mouseY);
        List<Component> legend = isStatusHovered(mouseX, mouseY) ? legendTooltip() : null;
        if (toggle != null) {
            graphics.renderComponentTooltip(font, toggleTooltip(toggle), mouseX, mouseY);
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

        SourceType hovered = toggleAt(mouseX, mouseY);
        for (int i = 0; i < toggles.size(); i++) {
            SourceType type = toggles.get(i);
            boolean on = menu.isSearched(type);
            int x = leftPos + toggleX(i);
            int y = topPos + TOGGLE_Y;
            graphics.blit(PANEL, x, y, on ? TOGGLE_ON_U : TOGGLE_OFF_U, TOGGLE_V, TOGGLE_SIZE, TOGGLE_SIZE);
            graphics.renderItem(type.icon(), x + 2, y + 2);
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 200); // above the item
            if (!on) {
                graphics.fill(x + 2, y + 2, x + 18, y + 18, 0xA0140A22);
                graphics.blit(PANEL, x + TOGGLE_SIZE - CROSS_SIZE - 1, y + TOGGLE_SIZE - CROSS_SIZE - 1,
                        CROSS_U, TOGGLE_V, CROSS_SIZE, CROSS_SIZE);
            }
            if (type == hovered) {
                graphics.blit(PANEL, x, y, TOGGLE_HOVER_U, TOGGLE_V, TOGGLE_SIZE, TOGGLE_SIZE);
            }
            graphics.pose().popPose();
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

        Component label = Component.translatable("gui.frequencylens.search_in");
        graphics.drawString(font, label, 10, TOGGLE_Y + (TOGGLE_SIZE - 8) / 2, DIM_COLOR, false);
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
            return Component.translatable("gui.frequencylens.found",
                    LensData.count("places", entry.targets().size()),
                    LensData.count("frequencies", entry.groups()));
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

    private List<Component> toggleTooltip(SourceType type) {
        List<Component> lines = new ArrayList<>();
        lines.add(type.displayName());
        lines.add(Component.translatable(type.holdsFluids() ? "gui.frequencylens.source.fluids"
                : "gui.frequencylens.source.items").withStyle(ChatFormatting.GRAY));
        lines.add(menu.isSearched(type)
                ? Component.translatable("gui.frequencylens.source.on").withStyle(ChatFormatting.GREEN)
                : Component.translatable("gui.frequencylens.source.off").withStyle(ChatFormatting.RED));
        return lines;
    }

    // ---- input -----------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        SourceType toggle = button == 0 ? toggleAt(mouseX, mouseY) : null;
        if (toggle != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
            toggleSource(toggle);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    /** Switches a storage kind on or off for this lens's searches (a vanilla menu-button click). */
    public void toggleSource(SourceType type) {
        menu.clickMenuButton(minecraft.player, type.ordinal()); // immediate feedback; the server's copy is synced back
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, type.ordinal());
    }

    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY, int left, int top, int button) {
        return toggleAt(mouseX, mouseY) == null && super.hasClickedOutside(mouseX, mouseY, left, top, button);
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

    private int toggleX(int index) {
        int width = toggles.size() * (TOGGLE_SIZE + TOGGLE_GAP) - TOGGLE_GAP;
        return imageWidth - TOGGLE_RIGHT - width + index * (TOGGLE_SIZE + TOGGLE_GAP);
    }

    /** Screen-space position of a toggle, for tests and tooling. */
    public int[] toggleCenter(SourceType type) {
        int index = toggles.indexOf(type);
        return new int[]{leftPos + toggleX(index) + TOGGLE_SIZE / 2, topPos + TOGGLE_Y + TOGGLE_SIZE / 2};
    }

    @Nullable
    private SourceType toggleAt(double mouseX, double mouseY) {
        double y = mouseY - topPos - TOGGLE_Y;
        if (y < 0 || y >= TOGGLE_SIZE) {
            return null;
        }
        for (int i = 0; i < toggles.size(); i++) {
            double x = mouseX - leftPos - toggleX(i);
            if (x >= 0 && x < TOGGLE_SIZE) {
                return toggles.get(i);
            }
        }
        return null;
    }

    private void centered(GuiGraphics graphics, Component text, int y, int color) {
        graphics.drawString(font, text, (imageWidth - font.width(text)) / 2, y, color, false);
    }
}
