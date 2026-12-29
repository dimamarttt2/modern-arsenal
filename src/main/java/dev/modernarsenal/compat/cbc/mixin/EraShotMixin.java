package dev.modernarsenal.compat.cbc.mixin;

import dev.modernarsenal.armor.era.EraHits;
import dev.modernarsenal.compat.cbc.CbcThreats;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;

/**
 * Before a round meets blocks this tick, the reactive armour on its way takes its share of the round's mass, or stops it
 * outright (bullets, fragments).
 */
@Mixin(AbstractCannonProjectile.class)
public abstract class EraShotMixin extends Projectile {

    protected EraShotMixin(EntityType<? extends Projectile> type, Level level) {
        super(type, level);
    }

    @Inject(method = "clipAndDamage", at = @At("HEAD"), cancellable = true)
    private void modernarsenal$era(CallbackInfo ci) {
        if (!(level() instanceof ServerLevel server)) return;
        AbstractCannonProjectile self = (AbstractCannonProjectile) (Object) this;
        Vec3 from = position();
        double left = EraHits.strike(server, from, from.add(getDeltaMovement()), CbcThreats.of(self));
        if (left <= 0) {
            discard();
            ci.cancel();
        } else if (left < 1) self.setProjectileMass(self.getProjectileMass() * (float) left);
    }
}
