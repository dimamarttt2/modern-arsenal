package dev.modernarsenal.compat.cbc.mixin;

import com.simibubi.create.content.contraptions.Contraption;
import dev.modernarsenal.mount.Mount;
import dev.modernarsenal.mount.Seat;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/** An autocannon on our mount, held by it or by a cannon mount on it, fires no faster than the mount is set to. */
@Mixin(MountedAutocannonContraption.class)
public abstract class AutocannonRateMixin {

    @ModifyArg(method = "onRedstoneUpdate", at = @At(value = "INVOKE", target = "Lrbasamoyai/createbigcannons/cannons/autocannon/breech/AbstractAutocannonBreechBlockEntity;setFireRate(I)V"))
    private int modernarsenal$limit(int rate) {
        if (!(((Contraption) (Object) this).entity instanceof PitchOrientedContraptionEntity entity)
                || !(entity.getController() instanceof BlockEntity be)) return rate;
        Level level = entity.level();
        return Mount.at(level, be.getBlockPos()).or(() -> Seat.at(level, be.getBlockPos()).map(Seat::mount))
                .map(mount -> Math.min(rate, mount.fireRateStep())).orElse(rate);
    }
}
