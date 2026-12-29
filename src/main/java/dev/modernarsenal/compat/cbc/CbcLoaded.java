package dev.modernarsenal.compat.cbc;

import dev.modernarsenal.optics.ballistics.Shot;
import dev.modernarsenal.weapons.CoaxFire;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannons.autocannon.AutocannonBlock;
import rbasamoyai.createbigcannons.cannons.autocannon.IAutocannonBlockEntity;
import rbasamoyai.createbigcannons.cannons.autocannon.breech.AbstractAutocannonBreechBlockEntity;
import rbasamoyai.createbigcannons.cannons.autocannon.material.AutocannonMaterialProperties;
import rbasamoyai.createbigcannons.cannons.big_cannons.IBigCannonBlockEntity;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;
import rbasamoyai.createbigcannons.munitions.autocannon.AutocannonAmmoItem;
import rbasamoyai.createbigcannons.munitions.autocannon.ammo_container.AutocannonAmmoContainerItem;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.ProjectileBlock;
import rbasamoyai.createbigcannons.munitions.big_cannon.propellant.BigCannonPropellantBlock;
import rbasamoyai.createbigcannons.munitions.big_cannon.propellant.IntegratedPropellantProjectile;

import java.util.ArrayList;
import java.util.List;

/**
 * What an assembled cannon would fire now, read the way its {@code fireShot} reads it. Failures (bursts, squibs) are
 * not predicted. Cannons of other kinds are learned from their shots as they fire.
 */
final class CbcLoaded {

    static Shot shot(ServerLevel level, BlockPos cannon) {
        if (!(CoaxFire.contraptionAt(level, cannon) instanceof PitchOrientedContraptionEntity entity)) return null;
        return switch (entity.getContraption()) {
            case MountedBigCannonContraption c -> bigCannon(level, entity, c);
            case MountedAutocannonContraption c -> autocannon(level, entity, c);
            default -> null;
        };
    }

    /**
     * From the breech forward: the charge is the sum of the propellant, one less per air gap before the round, plus
     * the round's own and integrated charge; the round leaves at that speed from two blocks back from the end of the
     * barrel, along the barrel. Not loaded: a round without propellant, whatever charge it adds of its own, and one
     * with less than it needs, which only gets stuck.
     */
    private static Shot bigCannon(ServerLevel level, PitchOrientedContraptionEntity entity, MountedBigCannonContraption contraption) {
        Direction forward = contraption.initialOrientation();
        BlockPos pos = contraption.getStartPos();
        float charge = 0;
        boolean propelled = false;
        List<StructureBlockInfo> roundBlocks = new ArrayList<>();
        AbstractBigCannonProjectile round = null;
        boolean first = true;
        while (contraption.presentBlockEntities.get(pos) instanceof IBigCannonBlockEntity barrel) {
            StructureBlockInfo info = barrel.cannonBehavior().block();
            Block block = info.state().getBlock();
            if (info.state().isAir()) {
                if (first) return null;
                if (round == null && roundBlocks.isEmpty()) charge = Math.max(charge - 1, 0);
            } else if (block instanceof BigCannonPropellantBlock propellant && !(block instanceof ProjectileBlock)) {
                float power = Math.max(0, propellant.getChargePower(info));
                charge += power;
                propelled |= power > 0;
            } else if (block instanceof ProjectileBlock<?> projectile && round == null) {
                roundBlocks.add(info);
                if (projectile.isComplete(roundBlocks, forward)) {
                    round = projectile.getProjectile(level, roundBlocks);
                    charge += round.addedChargePower();
                }
            }
            first = false;
            pos = pos.relative(forward);
        }
        if (round == null) return null;
        if (round instanceof IntegratedPropellantProjectile integrated) {
            charge += Math.max(0, integrated.getChargePower());
            propelled = true;
        }
        if (!propelled || charge <= 0 || round.canSquib() && charge < round.minimumChargePower()) return null;

        Vec3 end = entity.toGlobalVector(Vec3.atCenterOf(pos.relative(forward)), 0);
        Vec3 pivot = entity.toGlobalVector(Vec3.atCenterOf(BlockPos.ZERO), 0);
        Vec3 axis = end.subtract(pivot).normalize();
        Vec3 muzzle = end.subtract(axis.scale(2));
        ResourceLocation type = EntityType.getKey(round.getType());
        // a missile flies on its own motor, whatever throws it out of the barrel
        double speed = round instanceof GunMissileProjectile ? 17.5 : charge;
        return new Shot(muzzle, axis, speed, charge, type, round.saveWithoutId(new CompoundTag()),
                Shot.roundOf(type), muzzle.distanceTo(pivot));
    }

    /**
     * The next round from the breech's queue or its magazine; the speed is the material's base speed plus its gain for
     * each barrel up to the most it counts; the round leaves 1.5 blocks back from the block past the barrel's end.
     */
    private static Shot autocannon(ServerLevel level, PitchOrientedContraptionEntity entity, MountedAutocannonContraption contraption) {
        BlockPos start = contraption.getStartPos();
        StructureBlockInfo info = contraption.getBlocks().get(start);
        if (!(contraption.presentBlockEntities.get(start) instanceof AbstractAutocannonBreechBlockEntity breech)
                || info == null || !(info.state().getBlock() instanceof AutocannonBlock block)) return null;
        ItemStack next = breech.getInputBuffer().peek();
        if ((next == null || next.isEmpty()) && !breech.getMagazine().isEmpty())
            next = AutocannonAmmoContainerItem.getMainAmmoStack(breech.getMagazine());
        if (next == null || !(next.getItem() instanceof AutocannonAmmoItem ammo)) return null;
        AutocannonMaterialProperties material = block.getAutocannonMaterial().properties();
        Direction forward = contraption.initialOrientation();
        float speed = material.baseSpeed();
        int barrels = 0;
        BlockPos pos = start.relative(forward);
        while (contraption.presentBlockEntities.get(pos) instanceof IAutocannonBlockEntity) {
            if (++barrels <= material.maxSpeedIncreases()) speed += material.speedIncreasePerBarrel();
            pos = pos.relative(forward);
        }
        AbstractAutocannonProjectile round = ammo.getAutocannonProjectile(next, level);
        if (round == null) return null;
        round.setChargePower(barrels);
        Vec3 end = entity.toGlobalVector(Vec3.atCenterOf(pos.relative(forward)), 0);
        Vec3 pivot = entity.toGlobalVector(Vec3.atCenterOf(BlockPos.ZERO), 0);
        Vec3 axis = end.subtract(entity.toGlobalVector(Vec3.atCenterOf(start), 0)).normalize();
        Vec3 muzzle = end.subtract(axis.scale(1.5));
        ResourceLocation type = EntityType.getKey(round.getType());
        return new Shot(muzzle, axis, speed, speed, type, round.saveWithoutId(new CompoundTag()), Shot.roundOf(type),
                muzzle.distanceTo(pivot));
    }

    /** The world direction the barrel of a mounted cannon points now: the contraption's turn applied to its facing. */
    static Vec3 axis(ServerLevel level, BlockPos cannon) {
        if (!(CoaxFire.contraptionAt(level, cannon) instanceof PitchOrientedContraptionEntity entity)
                || !(entity.getContraption() instanceof AbstractMountedCannonContraption contraption)) return null;
        Vec3 dir = entity.toGlobalVector(Vec3.atLowerCornerOf(contraption.initialOrientation().getNormal()), 0)
                .subtract(entity.toGlobalVector(Vec3.ZERO, 0)).normalize();
        SubLevel at = Sable.HELPER.getContaining(level, entity.position());
        return at == null ? dir : at.logicalPose().transformNormal(dir);
    }

    private CbcLoaded() {}
}
