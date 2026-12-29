package dev.modernarsenal.optics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.modernarsenal.offset.client.AdjusterClient;
import dev.modernarsenal.offset.client.Painted;
import dev.modernarsenal.optics.laser.LaserReceiverBlockEntity;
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

/** Draws the receiver's block model moved and turned by its offset, over its material when it has one. */
public class LaserReceiverRenderer implements BlockEntityRenderer<LaserReceiverBlockEntity> {

    public LaserReceiverRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(LaserReceiverBlockEntity receiver, float partialTick, PoseStack poseStack, MultiBufferSource buffers,
                       int light, int overlay) {
        Vec3 offset = AdjusterClient.offset(receiver, partialTick);
        BlockState state = receiver.getBlockState();
        BlockRenderDispatcher dispatcher = Minecraft.getInstance().getBlockRenderer();
        BakedModel model = dispatcher.getBlockModel(state);
        poseStack.pushPose();
        poseStack.translate(offset.x + 0.5, offset.y + 0.5, offset.z + 0.5);
        poseStack.mulPose(AdjusterClient.turn(receiver, partialTick));
        poseStack.translate(-0.5, -0.5, -0.5);
        if (!Painted.render(receiver, state, model, poseStack.last(), buffers.getBuffer(RenderType.cutout()), light, overlay)) {
            dispatcher.getModelRenderer().renderModel(poseStack.last(),
                    buffers.getBuffer(ItemBlockRenderTypes.getRenderType(state, false)), state, model, 1F, 1F, 1F, light, overlay);
        }
        poseStack.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(LaserReceiverBlockEntity receiver) {
        return new AABB(receiver.getBlockPos()).move(AdjusterClient.offset(receiver)).inflate(0.5);
    }

    @Override
    public boolean shouldRenderOffScreen(LaserReceiverBlockEntity receiver) {
        return true;
    }
}
