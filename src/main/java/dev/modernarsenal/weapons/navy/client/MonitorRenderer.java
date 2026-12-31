package dev.modernarsenal.weapons.navy.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.modernarsenal.offset.client.AdjusterClient;
import dev.modernarsenal.offset.client.PartRenderer;
import dev.modernarsenal.weapons.navy.MonitorBlockEntity;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** A monitor with its part of the screen's picture on the glass. */
public final class MonitorRenderer extends PartRenderer<MonitorBlockEntity> {

    /** The frame around the glass of the model facing north, and the glass with a hair to spare: on a large screen it covers the frames inside. */
    static final float FRAME = 1.5f / 16;
    private static final float GLASS = 3.05f / 16, FLUSH = 3.55f / 16;

    MonitorRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    static float glass(MonitorBlockEntity monitor) {
        return monitor.wide() * monitor.high() == 1 ? GLASS : FLUSH;
    }

    @Override
    public void render(MonitorBlockEntity monitor, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        super.render(monitor, partialTick, pose, buffers, light, overlay);
        ResourceLocation picture = Monitors.texture(monitor);
        if (picture == null) return;
        Vec3 offset = AdjusterClient.offset(monitor, partialTick);
        pose.pushPose();
        pose.translate(offset.x + 0.5, offset.y + 0.5, offset.z + 0.5);
        pose.mulPose(AdjusterClient.turn(monitor, partialTick));
        pose.mulPose(Axis.YP.rotationDegrees(180 - monitor.facing().toYRot()));
        pose.translate(-0.5, -0.5, -0.5);
        float left = monitor.cellX() == 0 ? FRAME : 0, right = monitor.cellX() == monitor.wide() - 1 ? 1 - FRAME : 1;
        float low = monitor.cellY() == 0 ? FRAME : 0, high = monitor.cellY() == monitor.high() - 1 ? 1 - FRAME : 1;
        VertexConsumer glass = buffers.getBuffer(RenderType.text(picture));
        corner(glass, pose, monitor, left, high);
        corner(glass, pose, monitor, left, low);
        corner(glass, pose, monitor, right, low);
        corner(glass, pose, monitor, right, high);
        pose.popPose();
    }

    private static void corner(VertexConsumer out, PoseStack pose, MonitorBlockEntity monitor, float x, float y) {
        out.addVertex(pose.last(), x, y, glass(monitor)).setColor(0xFFFFFFFF)
                .setUv((monitor.cellX() + x - FRAME) / (monitor.wide() - 2 * FRAME), (monitor.cellY() + y - FRAME) / (monitor.high() - 2 * FRAME))
                .setLight(LightTexture.FULL_BRIGHT);
    }
}
