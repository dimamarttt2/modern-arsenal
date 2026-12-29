package dev.modernarsenal.compat.cbc.mixin;

import com.simibubi.create.content.contraptions.AssemblyException;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
import rbasamoyai.createbigcannons.cannon_control.fixed_cannon_mount.FixedCannonMountBlockEntity;

/** Assembly without the redstone on the assembly face: the mount port's "assemble" input. */
@Mixin(value = FixedCannonMountBlockEntity.class, remap = false)
public interface FixedCannonMountAssembler {

    @Invoker("assemble")
    void modernarsenal$assemble() throws AssemblyException;
}
