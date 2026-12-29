package dev.modernarsenal.optics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.modernarsenal.offset.client.AdjusterClient;
import dev.modernarsenal.offset.client.Painted;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/**
 * Draws the module's block model moved by its offset (while the adjuster drags it, by the preview offset), over its
 * material when it has one.
 */
public class OpticsModuleRenderer implements BlockEntityRenderer<OpticsModuleBlockEntity> {

    public OpticsModuleRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(OpticsModuleBlockEntity module, float partialTick, PoseStack poseStack, MultiBufferSource buffers,
                       int light, int overlay) {
        Vec3 offset = AdjusterClient.offset(module, partialTick);
        BlockState state = module.getBlockState();
        BlockRenderDispatcher dispatcher = Minecraft.getInstance().getBlockRenderer();
        poseStack.pushPose();
        poseStack.translate(offset.x, offset.y, offset.z);
        poseStack.translate(0.5, 0.5, 0.5);
        poseStack.mulPose(AdjusterClient.turn(module, partialTick));
        if (module.panoramic()) {
            // the head turned from its facing, about the lens centre
            Quaternionf head = module.view(partialTick).mul(module.view(0, 0, partialTick).conjugate());
            poseStack.mulPose(module.turn(partialTick).conjugate().mul(head).mul(module.turn(partialTick)));
        }
        poseStack.translate(-0.5, -0.5, -0.5);
        BakedModel model = dispatcher.getBlockModel(state);
        if (!Painted.render(module, state, model, poseStack.last(), buffers.getBuffer(RenderType.cutout()), light,
                overlay)) {
            dispatcher.getModelRenderer().renderModel(poseStack.last(),
                    buffers.getBuffer(ItemBlockRenderTypes.getRenderType(state, false)), state, model, 1F, 1F, 1F,
                    light, overlay);
        }
        poseStack.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(OpticsModuleBlockEntity module) {
        return new AABB(module.getBlockPos()).move(AdjusterClient.offset(module)).inflate(0.5);
    }

    @Override
    public boolean shouldRenderOffScreen(OpticsModuleBlockEntity module) {
        return true;
    }
}
