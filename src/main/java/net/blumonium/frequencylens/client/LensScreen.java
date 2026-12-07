package net.blumonium.frequencylens.client;

import net.blumonium.frequencylens.FrequencyLens;
import net.blumonium.frequencylens.item.LensData;
import net.blumonium.frequencylens.menu.LensMenu;
import net.blumonium.frequencylens.network.HighlightChannel;
import net.blumonium.frequencylens.network.LensNetwork;
import net.blumonium.frequencylens.network.SetFilterPacket;
import net.blumonium.frequencylens.scan.ScanManager;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * Themed filter panel on top, vanilla player-inventory section below. The lower half is drawn
 * straight from Minecraft's own container texture, so it matches vanilla and any resource pack.
 */
public class LensScreen extends AbstractContainerScreen<LensMenu> {
    private static final ResourceLocation PANEL =
            FrequencyLens.id("textures/gui/frequency_lens.png");
    /** Vanilla chest texture; its bottom 96 rows are the standard player-inventory section. */
    private static final ResourceLocation VANILLA_INVENTORY =
            FrequencyLens.id("minecraft", "textures/gui/container/generic_54.png");
    private static final int INVENTORY_SECTION_V = 126;
    private static final int INVENTORY_SECTION_HEIGHT = 96;

    private static final int TITLE_COLOR = 0xEAD9FF;
    private static final int STATUS_COLOR = 0xFFD45A;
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

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
        if (hoveredSlot != null && hoveredSlot.index == LensMenu.FILTER_SLOT && !hoveredSlot.hasItem()
                && menu.getCarried().isEmpty()) {
            graphics.renderTooltip(font, Component.translatable("gui.frequencylens.filter_hint"), mouseX, mouseY);
        }
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.blit(PANEL, leftPos, topPos, 0, 0, imageWidth, LensMenu.PANEL_HEIGHT);
        graphics.blit(VANILLA_INVENTORY, leftPos, topPos + LensMenu.PANEL_HEIGHT, 0, INVENTORY_SECTION_V,
                imageWidth, INVENTORY_SECTION_HEIGHT);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(font, title, titleLabelX, titleLabelY, TITLE_COLOR, false);
        graphics.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, 0x404040, false);

        centered(graphics, statusLine(), 66, STATUS_COLOR);
        String frequency = LensData.getFrequency(minecraft.player.getItemInHand(menu.getHand()));
        Component linked = frequency == null
                ? Component.translatable("gui.frequencylens.unlinked")
                : Component.translatable("gui.frequencylens.linked", LensData.shortFrequency(frequency));
        centered(graphics, linked, 77, DIM_COLOR);
    }

    private Component statusLine() {
        ItemStack filter = menu.getFilter();
        if (filter.isEmpty()) {
            return Component.translatable("gui.frequencylens.insert");
        }
        HighlightState.Entry entry = HighlightState.get(HighlightChannel.ITEM_SEARCH);
        if (!entry.key().equals(ScanManager.itemKey(filter.getItem()))
                || entry.status() == HighlightState.Status.SEARCHING) {
            int dots = (int) (Util.getMillis() / 350L % 4L);
            return Component.translatable("gui.frequencylens.searching", ".".repeat(dots));
        }
        if (entry.status() == HighlightState.Status.RESULT && !entry.positions().isEmpty()) {
            return Component.translatable("gui.frequencylens.found",
                    LensData.count("drawers", entry.positions().size()),
                    LensData.count("frequencies", entry.groups()));
        }
        return Component.translatable("gui.frequencylens.not_found");
    }

    /**
     * Asks the server to set the phantom slot. Used by recipe-viewer drag and drop (EMI), where the
     * dropped stack is not a real item that could be clicked into the slot.
     */
    public void requestFilter(ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        ItemStack filter = LensData.filterOf(stack);
        menu.applyFilter(filter); // immediate client-side feedback; the server's copy is authoritative
        LensNetwork.sendToServer(new SetFilterPacket(menu.containerId, filter));
    }

    private void centered(GuiGraphics graphics, Component text, int y, int color) {
        graphics.drawString(font, text, (imageWidth - font.width(text)) / 2, y, color, false);
    }
}
