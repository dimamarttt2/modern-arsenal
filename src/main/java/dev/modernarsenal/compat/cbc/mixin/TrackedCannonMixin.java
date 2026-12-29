package dev.modernarsenal.compat.cbc.mixin;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import dev.ryanhcode.sable.Sable;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;

/**
 * A cannon on a Sable body is sent to players as far as the body is: SSRD widens tracking for Create, Aeronautics
 * and Offroad contraptions on bodies, but not for CBC's, so a far vehicle showed up without its gun. The range is
 * changed where {@code updatePlayer} stores it, so SSRD's redirect of the same {@code Math.min} still works.
 */
@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
public abstract class TrackedCannonMixin {

    private static final double RANGE = 2048;

    @Shadow
    @Final
    Entity entity;

    @ModifyVariable(method = "updatePlayer", at = @At("STORE"), ordinal = 0)
    private double modernarsenal$cannonRange(double range) {
        if (range < RANGE && entity instanceof AbstractContraptionEntity contraption
                && contraption.getContraption() instanceof AbstractMountedCannonContraption
                && Sable.HELPER.getContaining(entity.level(), entity.position()) != null) return RANGE;
        return range;
    }
}
