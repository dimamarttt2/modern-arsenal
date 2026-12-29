package dev.modernarsenal.mixin;

import dev.modernarsenal.armor.client.EraWorkspaceView;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While an ERA workspace is open the camera orbits its node, away from the player. */
@Mixin(Camera.class)
public abstract class EraCameraMixin {

    @Shadow
    private boolean detached;

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Shadow
    protected abstract void setPosition(Vec3 pos);

    @Inject(method = "setup", at = @At("TAIL"))
    private void modernarsenal$eraWorkspace(BlockGetter level, Entity entity, boolean detached, boolean mirror,
                                            float partialTick, CallbackInfo ci) {
        if (!EraWorkspaceView.active()) return;
        this.detached = true;
        setRotation(EraWorkspaceView.yaw(), EraWorkspaceView.pitch());
        setPosition(EraWorkspaceView.eye());
    }
}
