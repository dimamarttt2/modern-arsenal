package dev.modernarsenal.compat.createaddition.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mrh0.createaddition.energy.IWireNode;
import com.mrh0.createaddition.rendering.WireNodeRenderer;
import dev.modernarsenal.offset.OffsetBlockEntity;
import dev.modernarsenal.offset.client.PartRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The wires of a part that takes them, drawn as a connector's: only one end of a wire draws it. */
@Mixin(value = PartRenderer.class, remap = false)
public abstract class PartRendererMixin {

    @Unique
    private static final WireNodeRenderer<OffsetBlockEntity> MODERNARSENAL$WIRES = new WireNodeRenderer<>(null);

    @Inject(method = "render(Ldev/modernarsenal/offset/OffsetBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
            at = @At("TAIL"))
    private void modernarsenal$wires(OffsetBlockEntity part, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay, CallbackInfo ci) {
        if (part instanceof IWireNode && part.getLevel() == Minecraft.getInstance().level) {
            MODERNARSENAL$WIRES.render(part, partialTick, pose, buffers, light, overlay);
        }
    }

    @Inject(method = "getRenderBoundingBox(Ldev/modernarsenal/offset/OffsetBlockEntity;)Lnet/minecraft/world/phys/AABB;", at = @At("RETURN"), cancellable = true)
    private void modernarsenal$reach(OffsetBlockEntity part, CallbackInfoReturnable<AABB> cir) {
        if (part instanceof IWireNode node && node.hasAnyConnection()) cir.setReturnValue(cir.getReturnValue().inflate(node.getMaxWireLength()));
    }
}
