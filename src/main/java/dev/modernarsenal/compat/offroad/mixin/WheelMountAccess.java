package dev.modernarsenal.compat.offroad.mixin;

import dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountBlockEntity;
import dev.ryanhcode.sable.api.physics.force.ForceTotal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Collection;

/** Our wheel hands its impulses to offroad's own batch, applied to every wheel at once at the end of the substep. */
@Mixin(value = WheelMountBlockEntity.class, remap = false)
public interface WheelMountAccess {

    @Accessor("queuedWheelMounts")
    static Collection<WheelMountBlockEntity> modernarsenal$queue() {
        throw new AssertionError();
    }

    @Accessor("forceTotal")
    ForceTotal modernarsenal$forces();
}
