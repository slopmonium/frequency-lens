package net.blumonium.frequencylens.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.blumonium.frequencylens.FrequencyLens;
import net.blumonium.frequencylens.LensConfig;
import net.blumonium.frequencylens.activity.ActivityTracker;
import net.blumonium.frequencylens.client.multiblock.LineState;
import net.blumonium.frequencylens.client.multiblock.StructureState;
import net.blumonium.frequencylens.item.LensData;
import net.blumonium.frequencylens.network.HighlightChannel;
import net.blumonium.frequencylens.network.HighlightTarget;
import net.blumonium.frequencylens.settings.LensSettings;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntFunction;

/**
 * Draws highlighted storages (whole blocks, or covers on a block face) and the blocks to fix in a multiblock
 * on top of the world, ignoring depth.
 */
@Mod.EventBusSubscriber(modid = FrequencyLens.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class HighlightRenderer {
    /** Ender purple: storages on the lens's linked frequency. */
    private static final float[] FREQUENCY_COLOR = {0.80F, 0.35F, 1.00F};
    /**
     * Search matches get one colour per frequency (see {@link FrequencyColors}); gold is the fallback.
     */
    private static final int SEARCH_FALLBACK_COLOR = 0xFFC72E;
    /** Thickness of the box drawn for a cover; GregTech covers are thin plates on a block face. */
    private static final double COVER_DEPTH = 0.125D;

    private static final ResourceLocation ARROW_IN = FrequencyLens.id("textures/misc/activity_in.png");
    private static final ResourceLocation ARROW_OUT = FrequencyLens.id("textures/misc/activity_out.png");
    private static final ResourceLocation ARROW_BOTH = FrequencyLens.id("textures/misc/activity_both.png");

    /** Tracer lines drawn in the last frame (for tests). */
    private static int lastTracerCount;
    /** Activity arrows drawn in the last frame (for tests). */
    private static int lastArrowCount;

    private HighlightRenderer() {
    }

    /** How many tracer lines the last frame drew. */
    public static int lastTracerCount() {
        return lastTracerCount;
    }

    /** How many activity arrows the last frame drew. */
    public static int lastArrowCount() {
        return lastArrowCount;
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        lastTracerCount = 0;
        lastArrowCount = 0;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return;
        }
        List<HighlightTarget> frequencyDrawers = visibleTargets(HighlightChannel.FREQUENCY);
        List<HighlightTarget> itemDrawers = visibleTargets(HighlightChannel.SEARCH);
        List<HighlightTarget> structure = StructureState.visibleTargets();
        List<HighlightTarget> line = LineState.visibleTargets();
        if (frequencyDrawers.isEmpty() && itemDrawers.isEmpty() && structure.isEmpty() && line.isEmpty()) {
            return;
        }

        Vec3 camera = event.getCamera().getPosition();
        double maxDistance = minecraft.options.getEffectiveRenderDistance() * 16.0D + 16.0D;
        double maxDistanceSq = maxDistance * maxDistance;
        float pulse = 0.75F + 0.25F * Mth.sin(Util.getMillis() / 180.0F);
        float fillAlpha = 0.20F * pulse;
        IntFunction<float[]> frequencyColors = group -> FREQUENCY_COLOR;
        IntFunction<float[]> searchColors = searchColors();
        IntFunction<float[]> structureColors = group -> rgb(StructureState.COLOURS[group]);
        IntFunction<float[]> lineColors = group -> rgb(LineState.COLOUR);

        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        poseStack.translate(-camera.x, -camera.y, -camera.z);
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();

        if (LensConfig.FILL_BOXES.get()) {
            VertexConsumer fill = buffers.getBuffer(LensRenderTypes.FILL_THROUGH_WALLS);
            Matrix4f matrix = poseStack.last().pose();
            addFills(fill, matrix, frequencyDrawers, camera, maxDistanceSq, frequencyColors, 0.004D, fillAlpha);
            addFills(fill, matrix, itemDrawers, camera, maxDistanceSq, searchColors, 0.012D, fillAlpha);
            addFills(fill, matrix, structure, camera, maxDistanceSq, structureColors, 0.004D, fillAlpha);
            addFills(fill, matrix, line, camera, maxDistanceSq, lineColors, 0.004D, fillAlpha);
            buffers.endBatch(LensRenderTypes.FILL_THROUGH_WALLS);
        }

        VertexConsumer lines = buffers.getBuffer(LensRenderTypes.OUTLINE_THROUGH_WALLS);
        addOutlines(poseStack, lines, frequencyDrawers, camera, maxDistanceSq, frequencyColors, 0.006D);
        // Search matches are drawn slightly larger so both outlines stay visible on the same storage.
        addOutlines(poseStack, lines, itemDrawers, camera, maxDistanceSq, searchColors, 0.05D);
        addOutlines(poseStack, lines, structure, camera, maxDistanceSq, structureColors, 0.006D);
        addOutlines(poseStack, lines, line, camera, maxDistanceSq, lineColors, 0.006D);
        buffers.endBatch(LensRenderTypes.OUTLINE_THROUGH_WALLS);

        if (LensSettings.TRACERS.isOnForHeldLens(minecraft.player)) {
            Vec3 feet = minecraft.player.getPosition(event.getPartialTick());
            VertexConsumer tracers = buffers.getBuffer(LensRenderTypes.TRACER_THROUGH_WALLS);
            // Search lines last, so they show on top where a storage is in both channels.
            lastTracerCount = addTracers(poseStack.last(), tracers, feet, frequencyDrawers, camera, maxDistanceSq,
                    frequencyColors)
                    + addTracers(poseStack.last(), tracers, feet, itemDrawers, camera, maxDistanceSq, searchColors);
            buffers.endBatch(LensRenderTypes.TRACER_THROUGH_WALLS);
        }

        if (!ActivityState.isEmpty() && LensSettings.ACTIVITY.isOnForHeldLens(minecraft.player)) {
            lastArrowCount = addArrows(poseStack.last(), buffers, event.getCamera(), itemDrawers, searchColors,
                    frequencyDrawers, frequencyColors, maxDistanceSq);
            buffers.endBatch(LensRenderTypes.iconThroughWalls(ARROW_IN));
            buffers.endBatch(LensRenderTypes.iconThroughWalls(ARROW_OUT));
            buffers.endBatch(LensRenderTypes.iconThroughWalls(ARROW_BOTH));
        }

        poseStack.popPose();
    }

    /**
     * An arrow facing the camera in the middle of each highlighted storage with recent activity, in its highlight colour:
     * up when things went in, down when they came out, both ways for both. A storage in both channels gets
     * one arrow, in its search colour. Returns how many were drawn.
     */
    private static int addArrows(PoseStack.Pose pose, MultiBufferSource buffers, Camera camera,
                                 List<HighlightTarget> searchTargets, IntFunction<float[]> searchColors,
                                 List<HighlightTarget> frequencyTargets, IntFunction<float[]> frequencyColors,
                                 double maxDistanceSq) {
        Vec3 cameraPos = camera.getPosition();
        Vec3 right = new Vec3(camera.getLeftVector()).scale(-1.0D);
        Vec3 up = new Vec3(camera.getUpVector());
        Set<HighlightTarget> drawn = new HashSet<>();
        int count = 0;
        for (int channel = 0; channel < 2; channel++) {
            List<HighlightTarget> targets = channel == 0 ? searchTargets : frequencyTargets;
            IntFunction<float[]> colors = channel == 0 ? searchColors : frequencyColors;
            for (HighlightTarget target : targets) {
                int flags = ActivityState.flags(target.pos(), target.face());
                if (flags == 0 || target.pos().distToCenterSqr(cameraPos) > maxDistanceSq
                        || !drawn.add(new HighlightTarget(target.pos(), target.face(), 0))) {
                    continue;
                }
                ResourceLocation texture = flags == (ActivityTracker.IN | ActivityTracker.OUT) ? ARROW_BOTH
                        : flags == ActivityTracker.IN ? ARROW_IN : ARROW_OUT;
                // In the middle of the highlighted cube (or cover plate). It fills most of a block up close and
                // grows with distance, so far-off arrows stay readable.
                Vec3 center = box(target).getCenter();
                double size = Mth.clamp(0.7D + Math.sqrt(center.distanceToSqr(cameraPos)) * 0.02D, 0.7D, 2.5D);
                float[] c = colors.apply(target.group());
                int argb = 0xFF000000 | (int) (c[0] * 255) << 16 | (int) (c[1] * 255) << 8 | (int) (c[2] * 255);
                icon(pose.pose(), buffers.getBuffer(LensRenderTypes.iconThroughWalls(texture)), center,
                        right.scale(size / 2.0D), up.scale(size / 2.0D), argb);
                count++;
            }
        }
        return count;
    }

    private static void icon(Matrix4f matrix, VertexConsumer buffer, Vec3 center, Vec3 r, Vec3 u, int argb) {
        iconVertex(buffer, matrix, center.subtract(r).subtract(u), argb, 0, 1);
        iconVertex(buffer, matrix, center.add(r).subtract(u), argb, 1, 1);
        iconVertex(buffer, matrix, center.add(r).add(u), argb, 1, 0);
        iconVertex(buffer, matrix, center.subtract(r).add(u), argb, 0, 0);
    }

    private static void iconVertex(VertexConsumer buffer, Matrix4f matrix, Vec3 point, int argb, float u, float v) {
        buffer.vertex(matrix, (float) point.x, (float) point.y, (float) point.z)
                .color(argb)
                .uv(u, v)
                .uv2(LightTexture.FULL_BRIGHT)
                .endVertex();
    }

    /**
     * What to outline for a channel right now. A channel is only drawn while the player holds (in either
     * hand) a lens that matches it: linked to that frequency, or set up for that exact search.
     */
    public static List<HighlightTarget> visibleTargets(HighlightChannel channel) {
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
            case SEARCH -> LensData.heldSearchKey(minecraft.player);
        };
        return entry.key().equals(heldKey) ? entry.targets() : List.of();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        HighlightState.clearAll();
        ActivityState.clear();
        StructureState.clear();
        LineState.clear();
    }

    /** Each search match's frequency colour, as {r, g, b}. */
    private static IntFunction<float[]> searchColors() {
        HighlightState.Entry entry = HighlightState.get(HighlightChannel.SEARCH);
        float[][] cache = new float[entry.groups()][];
        return group -> {
            if (group < 0 || group >= cache.length) {
                return rgb(SEARCH_FALLBACK_COLOR);
            }
            if (cache[group] == null) {
                cache[group] = rgb(entry.color(group, SEARCH_FALLBACK_COLOR));
            }
            return cache[group];
        };
    }

    private static float[] rgb(int color) {
        return new float[] {(color >> 16 & 0xFF) / 255.0F, (color >> 8 & 0xFF) / 255.0F, (color & 0xFF) / 255.0F};
    }

    private static void addOutlines(PoseStack poseStack, VertexConsumer lines, List<HighlightTarget> targets,
                                    Vec3 camera, double maxDistanceSq, IntFunction<float[]> colors, double inflate) {
        for (HighlightTarget target : targets) {
            if (target.pos().distToCenterSqr(camera) <= maxDistanceSq) {
                float[] c = colors.apply(target.group());
                LevelRenderer.renderLineBox(poseStack, lines, box(target).inflate(inflate), c[0], c[1], c[2], 1.0F);
            }
        }
    }

    /** One line from {@code from} to the centre of each target's box; returns how many were drawn. */
    private static int addTracers(PoseStack.Pose pose, VertexConsumer lines, Vec3 from, List<HighlightTarget> targets,
                                  Vec3 camera, double maxDistanceSq, IntFunction<float[]> colors) {
        int count = 0;
        for (HighlightTarget target : targets) {
            if (target.pos().distToCenterSqr(camera) > maxDistanceSq) {
                continue;
            }
            Vec3 to = box(target).getCenter();
            Vec3 normal = to.subtract(from).normalize();
            float[] c = colors.apply(target.group());
            lines.vertex(pose.pose(), (float) from.x, (float) from.y, (float) from.z).color(c[0], c[1], c[2], 0.9F)
                    .normal(pose.normal(), (float) normal.x, (float) normal.y, (float) normal.z).endVertex();
            lines.vertex(pose.pose(), (float) to.x, (float) to.y, (float) to.z).color(c[0], c[1], c[2], 0.9F)
                    .normal(pose.normal(), (float) normal.x, (float) normal.y, (float) normal.z).endVertex();
            count++;
        }
        return count;
    }

    private static void addFills(VertexConsumer buffer, Matrix4f matrix, List<HighlightTarget> targets, Vec3 camera,
                                 double maxDistanceSq, IntFunction<float[]> colors, double inflate, float alpha) {
        for (HighlightTarget target : targets) {
            if (target.pos().distToCenterSqr(camera) <= maxDistanceSq) {
                float[] c = colors.apply(target.group());
                addFilledBox(buffer, matrix, box(target).inflate(inflate), c[0], c[1], c[2], alpha);
            }
        }
    }

    /** The whole block, or for a cover a thin plate against the face it is attached to. */
    static AABB box(HighlightTarget target) {
        AABB block = new AABB(target.pos());
        Direction face = target.face();
        if (face == null) {
            return block;
        }
        double d = 1.0D - COVER_DEPTH;
        return switch (face) {
            case DOWN -> block.contract(0, d, 0);
            case UP -> block.contract(0, -d, 0);
            case NORTH -> block.contract(0, 0, d);
            case SOUTH -> block.contract(0, 0, -d);
            case WEST -> block.contract(d, 0, 0);
            case EAST -> block.contract(-d, 0, 0);
        };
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
