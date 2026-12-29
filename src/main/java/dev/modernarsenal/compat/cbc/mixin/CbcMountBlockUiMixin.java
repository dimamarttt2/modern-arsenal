package dev.modernarsenal.compat.cbc.mixin;

import com.verr1.synaxis.foundation.ui.ldlib.NetworkBlockEntityBlockUi;
import org.spongepowered.asm.mixin.Mixin;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlock;
import rbasamoyai.createbigcannons.cannon_control.fixed_cannon_mount.FixedCannonMountBlock;

/** Lets LDLib open the Synaxis settings screen of a CBC cannon mount. */
@Mixin(value = {CannonMountBlock.class, FixedCannonMountBlock.class}, remap = false)
public abstract class CbcMountBlockUiMixin implements NetworkBlockEntityBlockUi {
}
