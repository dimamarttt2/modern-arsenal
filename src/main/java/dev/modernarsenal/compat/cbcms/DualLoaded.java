package dev.modernarsenal.compat.cbcms;

import com.cainiao1053.cbcmoreshells.cannon_control.contraption.MountedDualCannonContraption;
import com.cainiao1053.cbcmoreshells.cannons.dual_cannon.IDualCannonBlockEntity;
import com.cainiao1053.cbcmoreshells.munitions.dual_cannon.DualCannonProjectileBlock;
import com.cainiao1053.cbcmoreshells.munitions.dual_cannon.shaolib.CBCMSDualCannonMunitionRegistry;
import dev.modernarsenal.optics.ballistics.Shot;
import dev.modernarsenal.weapons.CoaxFire;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * What a dual cannon would fire now, read the way its {@code fireShot} reads it: the first round in the barrel
 * leaves at its munition's fixed speed (no propellant) from two blocks back from the block past the barrel's end,
 * along the line from the pivot. The two barrels fire a quarter to half a block either side of that line; the
 * fire control lays the pair by it.
 */
final class DualLoaded {

    static Shot shot(ServerLevel level, BlockPos cannon) {
        if (!(CoaxFire.contraptionAt(level, cannon) instanceof PitchOrientedContraptionEntity entity)
                || !(entity.getContraption() instanceof MountedDualCannonContraption contraption)) return null;
        Direction forward = contraption.initialOrientation();
        BlockPos pos = contraption.getStartPos();
        CBCMSDualCannonMunitionRegistry.Entry round = null;
        boolean first = true;
        while (contraption.presentBlockEntities.get(pos) instanceof IDualCannonBlockEntity barrel) {
            StructureBlockInfo info = barrel.cannonBehavior().block();
            if (first && info.state().isAir()) return null;
            if (round == null && info.state().getBlock() instanceof DualCannonProjectileBlock block) {
                round = CBCMSDualCannonMunitionRegistry.of(block);
            }
            first = false;
            pos = pos.relative(forward);
        }
        if (round == null) return null;
        double speed = CBCMSDualCannonMunitionRegistry.properties(round).dualCannon().initialVelocity();
        if (speed <= 0) return null;

        Vec3 end = entity.toGlobalVector(Vec3.atCenterOf(pos.relative(forward)), 0);
        Vec3 pivot = entity.toGlobalVector(Vec3.atCenterOf(BlockPos.ZERO), 0);
        Vec3 axis = end.subtract(pivot).normalize();
        Vec3 muzzle = end.subtract(axis.scale(2));
        ResourceLocation type = round.projectileType().id();
        return new Shot(muzzle, axis, speed, (float) speed, type, new CompoundTag(), Shot.roundOf(type),
                muzzle.distanceTo(pivot));
    }

    private DualLoaded() {}
}
