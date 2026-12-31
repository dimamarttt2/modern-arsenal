package dev.modernarsenal.weapons.navy.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.modernarsenal.offset.client.AdjusterClient;
import dev.modernarsenal.offset.client.PartRenderer;
import dev.modernarsenal.weapons.navy.MonitorBlockEntity;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** A monitor with its station's picture on the glass. */
public final class MonitorRenderer extends PartRenderer<MonitorBlockEntity> {

    /** The glass of the model facing north: its left, right, bottom and top, and its depth with a hair to spare. */
    private static final float LEFT = 1.5f / 16, RIGHT = 14.5f / 16, LOW = 1.5f / 16, HIGH = 14.5f / 16, GLASS = 3.05f / 16;

    MonitorRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(MonitorBlockEntity monitor, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        super.render(monitor, partialTick, pose, buffers, light, overlay);
        if (monitor.station() == null) return;
        ResourceLocation picture = monitor.getLevel() instanceof ClientLevel ? Monitors.texture(monitor.station()) : Monitors.sample();
        if (picture == null) return;
        Vec3 offset = AdjusterClient.offset(monitor, partialTick);
        pose.pushPose();
        pose.translate(offset.x + 0.5, offset.y + 0.5, offset.z + 0.5);
        pose.mulPose(AdjusterClient.turn(monitor, partialTick));
        pose.mulPose(Axis.YP.rotationDegrees(180 - monitor.facing().toYRot()));
        pose.translate(-0.5, -0.5, -0.5);
        VertexConsumer glass = buffers.getBuffer(RenderType.text(picture));
        corner(glass, pose, LEFT, HIGH, 0, 1);
        corner(glass, pose, LEFT, LOW, 0, 0);
        corner(glass, pose, RIGHT, LOW, 1, 0);
        corner(glass, pose, RIGHT, HIGH, 1, 1);
        pose.popPose();
    }

    private static void corner(VertexConsumer out, PoseStack pose, float x, float y, float u, float v) {
        out.addVertex(pose.last(), x, y, GLASS).setColor(0xFFFFFFFF).setUv(u, v).setLight(LightTexture.FULL_BRIGHT);
    }
}
