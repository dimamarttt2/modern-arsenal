package dev.modernarsenal.compat.cbc;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.DirectionalBlock;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.InertProjectileBlock;

/** A gun-launched missile as a big cannon round: loaded like any shell, by hand or by an arm. */
final class GunMissileBlock extends InertProjectileBlock {

    private static final MapCodec<GunMissileBlock> CODEC = simpleCodec(GunMissileBlock::new);

    GunMissileBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends DirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    public EntityType<? extends AbstractBigCannonProjectile> getAssociatedEntityType() {
        return GunMissiles.PROJECTILE.get();
    }
}
