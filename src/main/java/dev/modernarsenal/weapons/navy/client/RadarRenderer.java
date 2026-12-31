package dev.modernarsenal.weapons.navy.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.offset.client.AdjusterClient;
import dev.modernarsenal.offset.client.PartRenderer;
import dev.modernarsenal.weapons.navy.Navy;
import dev.modernarsenal.weapons.navy.RadarBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;

/** A radar; the search one's antenna turns on top while it radiates. */
public final class RadarRenderer extends PartRenderer<RadarBlockEntity> {

    private static final ModelResourceLocation ANTENNA = ModelResourceLocation.standalone(ModernArsenal.id("block/radar_search_antenna"));

    private RadarRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    public static void init(IEventBus modBus) {
        Monitors.init();
        modBus.addListener((ModelEvent.RegisterAdditional e) -> e.register(ANTENNA));
        modBus.addListener(MonitorRenderer::register);
        modBus.addListener((EntityRenderersEvent.RegisterRenderers e) -> {
            e.registerBlockEntityRenderer(Navy.SONAR_BE.get(), PartRenderer::new);
            e.registerBlockEntityRenderer(Navy.WARNER_BE.get(), PartRenderer::new);
            e.registerBlockEntityRenderer(Navy.RADAR_BE.get(), RadarRenderer::new);
            e.registerBlockEntityRenderer(Navy.MONITOR_BE.get(), MonitorRenderer::new);
        });
    }

    @Override
    public void render(RadarBlockEntity radar, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        super.render(radar, partialTick, pose, buffers, light, overlay);
        if (!radar.getBlockState().is(Navy.RADAR_SEARCH.get()) || radar.getLevel() == null) return;
        Vec3 offset = AdjusterClient.offset(radar, partialTick);
        float angle = radar.on() ? RadarBlockEntity.beam(radar.getLevel().getGameTime() + (double) partialTick) : radar.facing().toYRot() + 180;
        pose.pushPose();
        pose.translate(offset.x + 0.5, offset.y + 0.5, offset.z + 0.5);
        pose.mulPose(AdjusterClient.turn(radar, partialTick));
        pose.mulPose(Axis.YP.rotationDegrees(-angle));
        pose.translate(-0.5, -0.5, -0.5);
        Minecraft mc = Minecraft.getInstance();
        mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(), buffers.getBuffer(RenderType.cutout()), radar.getBlockState(),
                mc.getModelManager().getModel(ANTENNA), 1, 1, 1, light, overlay);
        pose.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(RadarBlockEntity radar) {
        return super.getRenderBoundingBox(radar).inflate(0.5);
    }
}
