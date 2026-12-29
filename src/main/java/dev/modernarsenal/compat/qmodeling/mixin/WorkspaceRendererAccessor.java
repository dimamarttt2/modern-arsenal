package dev.modernarsenal.compat.qmodeling.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
import qwxon.qmodeling.block.entity.WorkspaceBlockEntity;
import qwxon.qmodeling.client.render.WorkspaceBlockEntityRenderer;

/** The blocks of a workspace drawn into plain buffers, which qModeling itself never does while its editor is open. */
@Mixin(value = WorkspaceBlockEntityRenderer.class, remap = false)
public interface WorkspaceRendererAccessor {

    @Invoker("renderNativeGeometry")
    void modernarsenal$blocks(WorkspaceBlockEntity workspace, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay);
}
