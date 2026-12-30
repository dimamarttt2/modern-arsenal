package dev.modernarsenal.offset.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.modernarsenal.offset.OffsetBlockEntity;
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

/** Draws a part's block model moved and turned by its offset, over its material when it has one. */
public class PartRenderer<T extends OffsetBlockEntity> implements BlockEntityRenderer<T> {

    public PartRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(T part, float partialTick, PoseStack poseStack, MultiBufferSource buffers,
                       int light, int overlay) {
        Vec3 offset = AdjusterClient.offset(part, partialTick);
        BlockState state = part.getBlockState();
        BlockRenderDispatcher dispatcher = Minecraft.getInstance().getBlockRenderer();
        BakedModel model = dispatcher.getBlockModel(state);
        poseStack.pushPose();
        poseStack.translate(offset.x + 0.5, offset.y + 0.5, offset.z + 0.5);
        poseStack.mulPose(AdjusterClient.turn(part, partialTick));
        poseStack.translate(-0.5, -0.5, -0.5);
        if (!Painted.render(part, state, model, poseStack.last(), buffers.getBuffer(RenderType.cutout()), light, overlay)) {
            dispatcher.getModelRenderer().renderModel(poseStack.last(),
                    buffers.getBuffer(ItemBlockRenderTypes.getRenderType(state, false)), state, model, 1F, 1F, 1F, light, overlay);
        }
        poseStack.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(T part) {
        return new AABB(part.getBlockPos()).move(AdjusterClient.offset(part)).inflate(0.5);
    }

    @Override
    public boolean shouldRenderOffScreen(T part) {
        return true;
    }
}
