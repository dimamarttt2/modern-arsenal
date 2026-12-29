package dev.modernarsenal.weapons.atgm.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.modernarsenal.offset.OffsetBlockEntity;
import dev.modernarsenal.offset.client.AdjusterClient;
import dev.modernarsenal.weapons.atgm.launcher.AtgmLauncherBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.data.ModelData;

/** A launcher or tube the adjuster can move: its block state's model, drawn at the part's offset. */
public final class AtgmMountRenderer<T extends OffsetBlockEntity> implements BlockEntityRenderer<T> {

    public AtgmMountRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(T part, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockState state = part.getBlockState();
        Vec3 offset = AdjusterClient.offset(part, partialTick);
        pose.pushPose();
        pose.translate(offset.x + 0.5, offset.y + 0.5, offset.z + 0.5);
        pose.mulPose(AdjusterClient.turn(part, partialTick));
        if (part instanceof AtgmLauncherBlockEntity launcher && launcher.count() > 0) {
            for (int i = 0; i < launcher.count(); i++) {
                Vec3 at = AdjusterClient.pieceOffset(part, i);
                pose.pushPose();
                pose.translate(at.x, at.y, at.z);
                pose.mulPose(AdjusterClient.pieceTurn(part, i));
                draw(launcher.tubeState(i), pose, buffers, light, overlay);
                pose.popPose();
            }
        } else {
            draw(state, pose, buffers, light, overlay);
        }
        pose.popPose();
    }

    /** A block model about the pose's origin. */
    private static void draw(BlockState state, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockRenderDispatcher blocks = Minecraft.getInstance().getBlockRenderer();
        pose.pushPose();
        pose.translate(-0.5, -0.5, -0.5);
        blocks.getModelRenderer().renderModel(pose.last(), buffers.getBuffer(Sheets.cutoutBlockSheet()), state,
                blocks.getBlockModel(state), 1, 1, 1, light, overlay, ModelData.EMPTY, null);
        pose.popPose();
    }

    /** The tubes reach two blocks past their cell, and the offset moves them up to ten more. */
    @Override
    public AABB getRenderBoundingBox(T part) {
        double reach = part instanceof AtgmLauncherBlockEntity launcher ? launcher.spread() : 0;
        return new AABB(part.getBlockPos()).move(part.offset()).inflate(2 + reach);
    }

    @Override
    public boolean shouldRenderOffScreen(T part) {
        return true;
    }
}
