package dev.modernarsenal.mixin;

import dev.modernarsenal.optics.client.SightSession;
import dev.modernarsenal.weapons.client.GunnerSession;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * While looking through a sight or standing behind a machine gun the mouse moves the gaze or the gun, not the player. The movement is taken at the start of
 * {@code handleAccumulatedMovement}, which runs every frame, so nothing that hooks {@code turnPlayer} can swallow it.
 */
@Mixin(MouseHandler.class)
public abstract class MixinMouseHandler {

    @Shadow private double accumulatedDX;
    @Shadow private double accumulatedDY;

    @Shadow public abstract boolean isMouseGrabbed();

    @Inject(method = "handleAccumulatedMovement", at = @At("HEAD"))
    private void modernarsenal$takeGaze(CallbackInfo ci) {
        if (!SightSession.active() && !GunnerSession.active()) return;
        double dx = accumulatedDX;
        double dy = accumulatedDY;
        accumulatedDX = 0;
        accumulatedDY = 0;
        Minecraft mc = Minecraft.getInstance();
        if (!isMouseGrabbed() || !mc.isWindowActive() || mc.screen != null) return;
        if (SightSession.active()) SightSession.turn(dx, dy);
        else GunnerSession.turn(dx, dy);
    }

    @Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
    private void modernarsenal$keepPlayer(double movementTime, CallbackInfo ci) {
        if (SightSession.active() || GunnerSession.active()) ci.cancel();
    }
}
