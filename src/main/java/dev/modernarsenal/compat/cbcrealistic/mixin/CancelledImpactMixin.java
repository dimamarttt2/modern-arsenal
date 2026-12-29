package dev.modernarsenal.compat.cbcrealistic.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.cbcrealisticballistics.access.ImpactVelocityAccess;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;

/**
 * Realistic Ballistics opens its impact state at the head of {@code onHitEntity} and closes it at the return. A mod
 * that cancels the hit at the head (arcon does for any contraption, the shell's own mount included) skips the close,
 * and the shell then flies on CBC's base forces for the rest of its flight. Closes the state when the return was skipped.
 */
@Mixin(AbstractCannonProjectile.class)
public abstract class CancelledImpactMixin {

    @Unique
    private boolean modernarsenal$hitReturned;

    @WrapOperation(method = "clipAndDamage", at = @At(value = "INVOKE", target = "Lrbasamoyai/createbigcannons/munitions/AbstractCannonProjectile;onHitEntity(Lnet/minecraft/world/entity/Entity;Lrbasamoyai/createbigcannons/munitions/ProjectileContext;)Z"))
    private boolean modernarsenal$closeCancelledImpact(AbstractCannonProjectile self, Entity entity,
                                                      ProjectileContext context, Operation<Boolean> original) {
        modernarsenal$hitReturned = false;
        boolean result = original.call(self, entity, context);
        if (!modernarsenal$hitReturned) ((ImpactVelocityAccess) self).cbcRealisticBallistics$endImpactVelocity();
        return result;
    }

    @Inject(method = "onHitEntity", at = @At("RETURN"))
    private void modernarsenal$hitReturned(Entity entity, ProjectileContext context, CallbackInfoReturnable<Boolean> result) {
        modernarsenal$hitReturned = true;
    }
}
