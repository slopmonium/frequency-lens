package net.blumonium.frequencylens.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.blumonium.frequencylens.FrequencyLens;
import net.blumonium.frequencylens.LensConfig;
import net.blumonium.frequencylens.item.LensData;
import net.blumonium.frequencylens.network.HighlightChannel;
import net.blumonium.frequencylens.scan.ScanManager;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.List;

/** Draws highlighted drawers on top of the world, ignoring depth. */
@Mod.EventBusSubscriber(modid = FrequencyLens.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class HighlightRenderer {
    /** Ender purple: drawers on the lens's linked frequency. */
    private static final float[] FREQUENCY_COLOR = {0.80F, 0.35F, 1.00F};
    /** Gold: drawers whose frequency contains the filter item. */
    private static final float[] ITEM_COLOR = {1.00F, 0.78F, 0.18F};

    private HighlightRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return;
        }
        List<BlockPos> frequencyDrawers = visiblePositions(HighlightChannel.FREQUENCY);
        List<BlockPos> itemDrawers = visiblePositions(HighlightChannel.ITEM_SEARCH);
        if (frequencyDrawers.isEmpty() && itemDrawers.isEmpty()) {
            return;
        }

        Vec3 camera = event.getCamera().getPosition();
        double maxDistance = minecraft.options.getEffectiveRenderDistance() * 16.0D + 16.0D;
        double maxDistanceSq = maxDistance * maxDistance;
        float pulse = 0.75F + 0.25F * Mth.sin(Util.getMillis() / 180.0F);
        float fillAlpha = 0.20F * pulse;

        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        poseStack.translate(-camera.x, -camera.y, -camera.z);
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();

        if (LensConfig.FILL_BOXES.get()) {
            VertexConsumer fill = buffers.getBuffer(LensRenderTypes.FILL_THROUGH_WALLS);
            Matrix4f matrix = poseStack.last().pose();
            addFills(fill, matrix, frequencyDrawers, camera, maxDistanceSq, FREQUENCY_COLOR, 0.004D, fillAlpha);
            addFills(fill, matrix, itemDrawers, camera, maxDistanceSq, ITEM_COLOR, 0.012D, fillAlpha);
            buffers.endBatch(LensRenderTypes.FILL_THROUGH_WALLS);
        }

        VertexConsumer lines = buffers.getBuffer(LensRenderTypes.OUTLINE_THROUGH_WALLS);
        addOutlines(poseStack, lines, frequencyDrawers, camera, maxDistanceSq, FREQUENCY_COLOR, 0.006D);
        // Item matches are drawn slightly larger so both outlines stay visible on the same drawer.
        addOutlines(poseStack, lines, itemDrawers, camera, maxDistanceSq, ITEM_COLOR, 0.05D);
        buffers.endBatch(LensRenderTypes.OUTLINE_THROUGH_WALLS);

        poseStack.popPose();
    }

    /**
     * The drawers to outline for a channel right now. A channel is only drawn while the player holds
     * (in either hand) a lens that matches it: linked to that frequency, or with that item as its filter.
     */
    public static List<BlockPos> visiblePositions(HighlightChannel channel) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return List.of();
        }
        HighlightState.Entry entry = HighlightState.get(channel);
        if (entry.status() != HighlightState.Status.RESULT
                || !minecraft.level.dimension().equals(entry.dimension())) {
            return List.of();
        }
        String heldKey = switch (channel) {
            case FREQUENCY -> LensData.heldFrequency(minecraft.player);
            case ITEM_SEARCH -> {
                ItemStack filter = LensData.heldFilter(minecraft.player);
                yield filter.isEmpty() ? null : ScanManager.itemKey(filter.getItem());
            }
        };
        return entry.key().equals(heldKey) ? entry.positions() : List.of();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        HighlightState.clearAll();
    }

    private static void addOutlines(PoseStack poseStack, VertexConsumer lines, List<BlockPos> positions, Vec3 camera,
                                    double maxDistanceSq, float[] c, double inflate) {
        for (BlockPos pos : positions) {
            if (pos.distToCenterSqr(camera) <= maxDistanceSq) {
                LevelRenderer.renderLineBox(poseStack, lines, new AABB(pos).inflate(inflate), c[0], c[1], c[2], 1.0F);
            }
        }
    }

    private static void addFills(VertexConsumer buffer, Matrix4f matrix, List<BlockPos> positions, Vec3 camera,
                                 double maxDistanceSq, float[] c, double inflate, float alpha) {
        for (BlockPos pos : positions) {
            if (pos.distToCenterSqr(camera) <= maxDistanceSq) {
                addFilledBox(buffer, matrix, new AABB(pos).inflate(inflate), c[0], c[1], c[2], alpha);
            }
        }
    }

    private static void addFilledBox(VertexConsumer buffer, Matrix4f m, AABB box, float r, float g, float b, float a) {
        float x0 = (float) box.minX, y0 = (float) box.minY, z0 = (float) box.minZ;
        float x1 = (float) box.maxX, y1 = (float) box.maxY, z1 = (float) box.maxZ;
        quad(buffer, m, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, r, g, b, a);
        quad(buffer, m, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, r, g, b, a);
        quad(buffer, m, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0, r, g, b, a);
        quad(buffer, m, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, r, g, b, a);
        quad(buffer, m, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, r, g, b, a);
        quad(buffer, m, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1, r, g, b, a);
    }

    private static void quad(VertexConsumer buffer, Matrix4f m,
                             float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz,
                             float r, float g, float b, float a) {
        buffer.vertex(m, ax, ay, az).color(r, g, b, a).endVertex();
        buffer.vertex(m, bx, by, bz).color(r, g, b, a).endVertex();
        buffer.vertex(m, cx, cy, cz).color(r, g, b, a).endVertex();
        buffer.vertex(m, dx, dy, dz).color(r, g, b, a).endVertex();
    }
}
