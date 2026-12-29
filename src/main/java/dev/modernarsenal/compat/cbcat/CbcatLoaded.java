package dev.modernarsenal.compat.cbcat;

import com.dsvv.cbcat.cannon.heavy_autocannon.HeavyAutocannonBaseBlock;
import com.dsvv.cbcat.cannon.heavy_autocannon.IHeavyAutocannonBlockEntity;
import com.dsvv.cbcat.cannon.heavy_autocannon.breech.HeavyAutocannonBreechBlockEntity;
import com.dsvv.cbcat.cannon.heavy_autocannon.contraption.MountedHeavyAutocannonContraption;
import com.dsvv.cbcat.cannon.heavy_autocannon.munitions.AbstractHeavyAutocannonProjectileItem;
import com.dsvv.cbcat.cannon.heavy_autocannon.munitions.HeavyAutocannonAmmoItem;
import com.dsvv.cbcat.cannon.medium_rocketpod.IMediumRocketPodBlockEntity;
import com.dsvv.cbcat.cannon.medium_rocketpod.MediumRocketPodBaseBlock;
import com.dsvv.cbcat.cannon.medium_rocketpod.breech.MediumRocketPodBreechBlockEntity;
import com.dsvv.cbcat.cannon.medium_rocketpod.contraption.MountedMediumRocketRailContraption;
import com.dsvv.cbcat.cannon.medium_rocketpod.munitions.AbstractMediumRocketItem;
import com.dsvv.cbcat.cannon.rocketpod.IRocketPodBlockEntity;
import com.dsvv.cbcat.cannon.rocketpod.RocketPodBaseBlock;
import com.dsvv.cbcat.cannon.rocketpod.breech.RocketPodBreechBlockEntity;
import com.dsvv.cbcat.cannon.rocketpod.contraption.MountedRocketPodContraption;
import com.dsvv.cbcat.cannon.rocketpod.munitions.AbstractRocketItem;
import dev.modernarsenal.optics.ballistics.Shot;
import dev.modernarsenal.weapons.CoaxFire;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannons.ICannonBlockEntity;
import rbasamoyai.createbigcannons.cannons.ItemCannonBehavior;
import rbasamoyai.createbigcannons.cannons.autocannon.material.AutocannonMaterialProperties;

import java.util.function.Predicate;

/**
 * What CBC Anti-Tank's item cannons would fire now, read the way their {@code fireShot} reads it: the next round
 * queued in the breech, its speed from the material and the barrels that can take it. Rocket pods and rails leave at
 * half the base speed plus a quarter of each barrel's gain, from the block past the end; the heavy autocannon at the
 * full speed (half again for a strong round), 1.5 blocks back from it. A quick-firing breech's cartridge and a
 * magazine are not read.
 */
final class CbcatLoaded {

    static Shot shot(ServerLevel level, BlockPos cannon) {
        if (!(CoaxFire.contraptionAt(level, cannon) instanceof PitchOrientedContraptionEntity entity)) return null;
        return switch (entity.getContraption()) {
            case MountedRocketPodContraption c -> c.presentBlockEntities.get(c.getStartPos()) instanceof RocketPodBreechBlockEntity b
                    && b.getInputBuffer().peek() instanceof ItemStack next && next.getItem() instanceof AbstractRocketItem item
                    && block(c) instanceof RocketPodBaseBlock base
                    ? pod(level, entity, c, next, item.getAutocannonProjectile(next, level), base.getAutocannonMaterial().properties(), be -> be instanceof IRocketPodBlockEntity)
                    : null;
            case MountedMediumRocketRailContraption c -> c.presentBlockEntities.get(c.getStartPos()) instanceof MediumRocketPodBreechBlockEntity b
                    && b.getInputBuffer().peek() instanceof ItemStack next && next.getItem() instanceof AbstractMediumRocketItem item
                    && block(c) instanceof MediumRocketPodBaseBlock base
                    ? pod(level, entity, c, next, item.getAutocannonProjectile(next, level), base.getAutocannonMaterial().properties(), be -> be instanceof IMediumRocketPodBlockEntity)
                    : null;
            case MountedHeavyAutocannonContraption c -> heavy(level, entity, c);
            default -> null;
        };
    }

    private static Block block(AbstractMountedCannonContraption c) {
        var info = c.getBlocks().get(c.getStartPos());
        return info == null ? null : info.state().getBlock();
    }

    private static Shot pod(ServerLevel level, PitchOrientedContraptionEntity entity, AbstractMountedCannonContraption c,
                            ItemStack next, Entity round, AutocannonMaterialProperties material, Predicate<Object> barrel) {
        if (round == null) return null;
        int barrels = barrels(c, next, barrel);
        float speed = material.baseSpeed() * 0.5f + Math.min(barrels, material.maxSpeedIncreases()) * material.speedIncreasePerBarrel() * 0.25f;
        return shot(entity, c, barrels, 0, speed, round);
    }

    private static Shot heavy(ServerLevel level, PitchOrientedContraptionEntity entity, MountedHeavyAutocannonContraption c) {
        if (!(c.presentBlockEntities.get(c.getStartPos()) instanceof HeavyAutocannonBreechBlockEntity breech)
                || !(breech.getInputBuffer().peek() instanceof ItemStack next) || !(block(c) instanceof HeavyAutocannonBaseBlock base)) return null;
        Entity round = next.getItem() instanceof HeavyAutocannonAmmoItem ammo ? ammo.getAutocannonProjectile(next, level)
                : next.getItem() instanceof AbstractHeavyAutocannonProjectileItem item ? item.getAutocannonProjectile(next, level) : null;
        if (round == null) return null;
        AutocannonMaterialProperties material = base.getAutocannonMaterial().properties();
        int barrels = barrels(c, next, be -> be instanceof IHeavyAutocannonBlockEntity);
        float speed = material.baseSpeed() + Math.min(barrels, material.maxSpeedIncreases()) * material.speedIncreasePerBarrel();
        if (next.getItem() instanceof HeavyAutocannonAmmoItem ammo && ammo.isStrong(next)) speed *= 1.5f;
        return shot(entity, c, barrels, 1.5, speed, round);
    }

    private static int barrels(AbstractMountedCannonContraption c, ItemStack next, Predicate<Object> barrel) {
        Direction forward = c.initialOrientation();
        BlockPos pos = c.getStartPos().relative(forward);
        int barrels = 0;
        while (barrel.test(c.presentBlockEntities.get(pos)) && c.presentBlockEntities.get(pos) instanceof ICannonBlockEntity<?> be
                && be.cannonBehavior() instanceof ItemCannonBehavior behavior && behavior.canLoadItem(next)) {
            barrels++;
            pos = pos.relative(forward);
        }
        return barrels;
    }

    private static Shot shot(PitchOrientedContraptionEntity entity, AbstractMountedCannonContraption c, int barrels,
                             double back, float speed, Entity round) {
        BlockPos end = c.getStartPos().relative(c.initialOrientation(), barrels + 2);
        Vec3 spawn = entity.toGlobalVector(Vec3.atCenterOf(end), 0);
        Vec3 pivot = entity.toGlobalVector(Vec3.atCenterOf(BlockPos.ZERO), 0);
        Vec3 axis = spawn.subtract(pivot).normalize();
        Vec3 muzzle = spawn.subtract(axis.scale(back));
        ResourceLocation type = EntityType.getKey(round.getType());
        return new Shot(muzzle, axis, speed, speed, type, round.saveWithoutId(new CompoundTag()), Shot.roundOf(type),
                muzzle.distanceTo(pivot));
    }

    private CbcatLoaded() {}
}
