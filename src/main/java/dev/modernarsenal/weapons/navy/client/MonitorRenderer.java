package dev.modernarsenal.weapons.navy.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.offset.client.AdjusterClient;
import dev.modernarsenal.offset.client.Painted;
import dev.modernarsenal.offset.client.PartRenderer;
import dev.modernarsenal.weapons.navy.MonitorBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ModelEvent;

import java.util.List;
import java.util.stream.IntStream;

/** A monitor with its part of the screen's picture on the glass. */
public final class MonitorRenderer extends PartRenderer<MonitorBlockEntity> {

    /** The frame around the glass of the model facing north, and the glass with a hair to spare. */
    static final float FRAME = 1.5f / 16, GLASS = 3.05f / 16;

    /** Parts of a screen of many blocks, by the sides joined to others; made by scripts/monitor_frames.py. */
    private static final List<ModelResourceLocation> PARTS = IntStream.range(1, 16)
            .mapToObj(joined -> ModelResourceLocation.standalone(ModernArsenal.id("block/monitor_" + joined))).toList();

    MonitorRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    static void register(ModelEvent.RegisterAdditional event) {
        PARTS.forEach(event::register);
    }

    @Override
    public void render(MonitorBlockEntity monitor, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        int joined = monitor.joined();
        if (joined == 0) super.render(monitor, partialTick, pose, buffers, light, overlay);
        ResourceLocation picture = Monitors.texture(monitor);
        if (joined == 0 && picture == null) return;
        Vec3 offset = AdjusterClient.offset(monitor, partialTick);
        pose.pushPose();
        pose.translate(offset.x + 0.5, offset.y + 0.5, offset.z + 0.5);
        pose.mulPose(AdjusterClient.turn(monitor, partialTick));
        pose.mulPose(Axis.YP.rotationDegrees(180 - monitor.facing().toYRot()));
        pose.translate(-0.5, -0.5, -0.5);
        if (joined != 0) frame(monitor, joined, pose, buffers, light, overlay);
        if (picture != null) glass(monitor, picture, pose, buffers);
        pose.popPose();
    }

    private static void frame(MonitorBlockEntity monitor, int joined, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Minecraft mc = Minecraft.getInstance();
        BlockState state = monitor.getBlockState();
        BakedModel model = mc.getModelManager().getModel(PARTS.get(joined - 1));
        VertexConsumer out = buffers.getBuffer(RenderType.cutout());
        if (Painted.render(monitor, state, model, pose.last(), out, light, overlay)) return;
        mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(), out, state, model, 1, 1, 1, light, overlay);
    }

    private static void glass(MonitorBlockEntity monitor, ResourceLocation picture, PoseStack pose, MultiBufferSource buffers) {
        float left = monitor.cellX() == 0 ? FRAME : 0, right = monitor.cellX() == monitor.wide() - 1 ? 1 - FRAME : 1;
        float low = monitor.cellY() == 0 ? FRAME : 0, high = monitor.cellY() == monitor.high() - 1 ? 1 - FRAME : 1;
        VertexConsumer glass = buffers.getBuffer(RenderType.text(picture));
        corner(glass, pose, monitor, left, high);
        corner(glass, pose, monitor, left, low);
        corner(glass, pose, monitor, right, low);
        corner(glass, pose, monitor, right, high);
    }

    private static void corner(VertexConsumer out, PoseStack pose, MonitorBlockEntity monitor, float x, float y) {
        out.addVertex(pose.last(), x, y, GLASS).setColor(0xFFFFFFFF)
                .setUv((monitor.cellX() + x - FRAME) / (monitor.wide() - 2 * FRAME), (monitor.cellY() + y - FRAME) / (monitor.high() - 2 * FRAME))
                .setLight(LightTexture.FULL_BRIGHT);
    }
}
