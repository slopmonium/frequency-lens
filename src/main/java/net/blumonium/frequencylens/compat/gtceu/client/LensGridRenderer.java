package net.blumonium.frequencylens.compat.gtceu.client;

import com.gregtechceu.gtceu.api.capability.ICoverable;
import com.gregtechceu.gtceu.api.cover.CoverBehavior;
import com.gregtechceu.gtceu.common.cover.ender.AbstractEnderLinkCover;
import com.gregtechceu.gtceu.common.cover.ender.EnderFluidLinkCover;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.blumonium.frequencylens.FrequencyLens;
import net.blumonium.frequencylens.client.LensRenderTypes;
import net.blumonium.frequencylens.compat.gtceu.GtceuEnderLinks;
import net.blumonium.frequencylens.item.FrequencyLensItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderHighlightEvent;
import net.minecraftforge.common.MinecraftForge;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.lang.reflect.Field;

/**
 * Draws GregTech's tool grid on the targeted face of any cover-capable GregTech block while the lens is in
 * the main hand, the way a wrench does. Grid cells pick faces exactly as a click does (the centre is the
 * face itself, the edges its neighbours, the corners the back face), and every cell whose face carries an
 * Ender Item or Fluid Link shows that link's icon in its channel colour; the cell under the crosshair is
 * drawn bright, the rest dim.
 */
public final class LensGridRenderer {
    private static final ResourceLocation ITEM_ICON = FrequencyLens.id("textures/misc/grid_item_link.png");
    private static final ResourceLocation FLUID_ICON = FrequencyLens.id("textures/misc/grid_fluid_link.png");
    /** Grid lines sit this far off the face, so they don't z-fight with it. */
    private static final double LIFT = 0.01D;
    /** Grid lines are inset this far from the face edges, as in GregTech. */
    private static final double INSET = 0.25D;
    /** Icon edge length; GregTech's grid icons are a quarter block less a small margin. */
    private static final double ICON_SIZE = 0.21D;
    private static final int DIM_ALPHA = 0x90;

    @Nullable
    private static Field colorField;
    private static boolean colorFieldFailed;

    private LensGridRenderer() {
    }

    public static void register() {
        MinecraftForge.EVENT_BUS.addListener(LensGridRenderer::onHighlight);
    }

    private static void onHighlight(RenderHighlightEvent.Block event) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        LocalPlayer player = minecraft.player;
        if (level == null || player == null || !(player.getMainHandItem().getItem() instanceof FrequencyLensItem)) {
            return;
        }
        BlockHitResult hit = event.getTarget();
        ICoverable coverable = GtceuEnderLinks.coverable(level.getBlockEntity(hit.getBlockPos()));
        if (coverable == null) {
            return;
        }
        draw(event.getPoseStack(), event.getMultiBufferSource(), event.getCamera().getPosition(), hit, coverable,
                player);
    }

    private static void draw(PoseStack poseStack, MultiBufferSource buffers, Vec3 camera, BlockHitResult hit,
                             ICoverable coverable, LocalPlayer player) {
        BlockPos pos = hit.getBlockPos();
        Direction front = hit.getDirection();
        Vec3 normal = Vec3.atLowerCornerOf(front.getNormal());
        Vec3 up = faceUp(front, player.getDirection());
        Vec3 right = up.cross(normal); // right as seen looking at the face from outside
        Vec3 blockCenter = Vec3.atCenterOf(pos);

        // Draw on whichever is further out: the block face, or the cover plate that was hit.
        double depth = Math.max(0.5D, hit.getLocation().subtract(blockCenter).dot(normal)) + LIFT;
        Vec3 center = blockCenter.add(normal.scale(depth));

        poseStack.pushPose();
        poseStack.translate(-camera.x, -camera.y, -camera.z);
        PoseStack.Pose pose = poseStack.last();

        float pulse = 0.2F + Mth.sin((float) ((System.currentTimeMillis() % (Math.PI * 800)) / 800)) / 2;
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        for (double offset : new double[] {-INSET, INSET}) {
            line(pose, lines, center.add(right.scale(offset)).add(up.scale(-0.5D)),
                    center.add(right.scale(offset)).add(up.scale(0.5D)), pulse);
            line(pose, lines, center.add(up.scale(offset)).add(right.scale(-0.5D)),
                    center.add(up.scale(offset)).add(right.scale(0.5D)), pulse);
        }

        Direction aimed = ICoverable.traceCoverSide(hit);
        Vec3 faceCenter = blockCenter.add(normal.scale(0.5D));
        double cell = 0.5D - INSET / 2; // centre of an edge cell, from the face centre
        for (int i = -1; i <= 1; i++) {
            for (int j = -1; j <= 1; j++) {
                Vec3 offset = right.scale(i * cell).add(up.scale(j * cell));
                // Ask GregTech which face this cell picks, so the icons always agree with a click.
                Direction side = ICoverable.traceCoverSide(
                        new BlockHitResult(faceCenter.add(offset), front, pos, false));
                CoverBehavior cover = side == null ? null : coverable.getCoverAtSide(side);
                if (!GtceuEnderLinks.isItemOrFluidLink(cover)) {
                    continue;
                }
                ResourceLocation icon = cover instanceof EnderFluidLinkCover ? FLUID_ICON : ITEM_ICON;
                int alpha = side == aimed ? 0xFF : DIM_ALPHA;
                icon(pose, buffers.getBuffer(LensRenderTypes.iconThroughWalls(icon)), center.add(offset), right, up,
                        (alpha << 24) | channelRgb((AbstractEnderLinkCover<?>) cover));
            }
        }
        poseStack.popPose();
    }

    /** The in-face direction drawn as "up": world up on walls, and away from the viewer on floors and ceilings. */
    private static Vec3 faceUp(Direction face, Direction looking) {
        return switch (face) {
            case UP -> Vec3.atLowerCornerOf(looking.getNormal());
            case DOWN -> Vec3.atLowerCornerOf(looking.getOpposite().getNormal());
            default -> new Vec3(0, 1, 0);
        };
    }

    private static void line(PoseStack.Pose pose, VertexConsumer buffer, Vec3 from, Vec3 to, float pulse) {
        Matrix4f matrix = pose.pose();
        Matrix3f normalMatrix = pose.normal();
        Vec3 dir = to.subtract(from).normalize();
        for (Vec3 point : new Vec3[] {from, to}) {
            buffer.vertex(matrix, (float) point.x, (float) point.y, (float) point.z)
                    .color(pulse, pulse, 1.0F, 1.0F)
                    .normal(normalMatrix, (float) dir.x, (float) dir.y, (float) dir.z)
                    .endVertex();
        }
    }

    private static void icon(PoseStack.Pose pose, VertexConsumer buffer, Vec3 center, Vec3 right, Vec3 up, int argb) {
        Matrix4f matrix = pose.pose();
        Vec3 r = right.scale(ICON_SIZE / 2);
        Vec3 u = up.scale(ICON_SIZE / 2);
        vertex(buffer, matrix, center.subtract(r).subtract(u), argb, 0, 1);
        vertex(buffer, matrix, center.add(r).subtract(u), argb, 1, 1);
        vertex(buffer, matrix, center.add(r).add(u), argb, 1, 0);
        vertex(buffer, matrix, center.subtract(r).add(u), argb, 0, 0);
    }

    private static void vertex(VertexConsumer buffer, Matrix4f matrix, Vec3 point, int argb, float u, float v) {
        buffer.vertex(matrix, (float) point.x, (float) point.y, (float) point.z)
                .color(argb)
                .uv(u, v)
                .uv2(LightTexture.FULL_BRIGHT)
                .endVertex();
    }

    /** The cover's channel colour (synced to clients), as 0xRRGGBB; white if it can't be read. */
    private static int channelRgb(AbstractEnderLinkCover<?> cover) {
        Field field = colorField();
        if (field != null) {
            try {
                String color = (String) field.get(cover);
                if (color != null && color.length() >= 6) {
                    return Integer.parseUnsignedInt(color.substring(0, 6), 16);
                }
            } catch (ReflectiveOperationException | ClassCastException | NumberFormatException ignored) {
                // fall through to white
            }
        }
        return 0xFFFFFF;
    }

    @Nullable
    private static Field colorField() {
        if (colorField == null && !colorFieldFailed) {
            try {
                Field field = AbstractEnderLinkCover.class.getDeclaredField("colorStr");
                field.setAccessible(true);
                colorField = field;
            } catch (ReflectiveOperationException | RuntimeException e) {
                colorFieldFailed = true;
                FrequencyLens.LOGGER.warn("Could not read GregTech Ender Link colours; grid icons will be white", e);
            }
        }
        return colorField;
    }
}
