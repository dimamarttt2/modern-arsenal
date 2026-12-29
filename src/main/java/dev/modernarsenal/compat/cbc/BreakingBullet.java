package dev.modernarsenal.compat.cbc;

import dev.modernarsenal.weapons.Bullets;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/** A machine gun bullet of ours: it breaks blocks by our rule, not by CBC's penetration. */
public interface BreakingBullet {
    void modernarsenal$setBreaking(Bullets.Breaking breaking, @Nullable BlockPos source);
}
