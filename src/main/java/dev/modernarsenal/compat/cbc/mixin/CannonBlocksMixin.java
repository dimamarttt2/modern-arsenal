package dev.modernarsenal.compat.cbc.mixin;

import com.simibubi.create.content.contraptions.Contraption;
import dev.modernarsenal.weapons.CoaxMount;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;

/** Every cannon mount takes a cannon out of the level here: its coaxial guns go with it. */
@Mixin(value = Contraption.class, remap = false)
public abstract class CannonBlocksMixin {

    @Shadow
    public BlockPos anchor;

    @Inject(method = "removeBlocksFromWorld", at = @At("HEAD"))
    private void modernarsenal$coaxialGuns(Level level, BlockPos offset, CallbackInfo ci) {
        if (!level.isClientSide && (Object) this instanceof AbstractMountedCannonContraption cannon) {
            CoaxMount.collect(cannon, cannon.presentBlockEntities, level, anchor.offset(offset), cannon.initialOrientation());
        }
    }
}
