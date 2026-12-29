package dev.modernarsenal.compat.cbc.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechBlockEntity;

@Mixin(value = QuickfiringBreechBlockEntity.class, remap = false)
public interface QuickfiringBreechAccessor {

    @Accessor("loadingCooldown")
    int modernarsenal$loadingCooldown();
}
