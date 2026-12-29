package dev.modernarsenal.compat.cbc.mixin;

import dev.modernarsenal.compat.cbc.SlopeNormals;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.CBCCompatTransformers;
import rbasamoyai.createbigcannons.utils.CBCUtils;

/**
 * Sloped armour: every CBC projectile takes its impact angle from this normal, so a slope's true surface goes in
 * place of the cell face, then through CBC's own transformers (a moving body turns it into the world) as before.
 */
@Mixin(CBCUtils.class)
public abstract class SurfaceNormalMixin {

    @Inject(method = "getSurfaceNormalVector(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/phys/Vec3;",
            at = @At("HEAD"), cancellable = true)
    private static void modernarsenal$slopedSurface(Level level, BlockHitResult hit, CallbackInfoReturnable<Vec3> result) {
        Vec3 slope = SlopeNormals.surface(level, hit);
        if (slope != null) result.setReturnValue(CBCCompatTransformers.transformHitNormal(level, hit, slope));
    }
}
