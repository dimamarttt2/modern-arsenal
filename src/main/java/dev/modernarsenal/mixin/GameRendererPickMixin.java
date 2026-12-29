package dev.modernarsenal.mixin;

import dev.modernarsenal.offset.client.OffsetPick;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Offset parts take the crosshair where the vanilla pick misses them. */
@Mixin(GameRenderer.class)
public abstract class GameRendererPickMixin {

    @Inject(method = "pick(F)V", at = @At("TAIL"))
    private void modernarsenal$pickOffsetParts(float partialTick, CallbackInfo ci) {
        OffsetPick.afterPick(partialTick);
    }
}
