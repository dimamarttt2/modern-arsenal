package dev.modernarsenal.compat.cbcms;

import com.cainiao1053.cbcmoreshells.cannon_control.contraption.MountedProjectileRackContraption;
import com.cainiao1053.cbcmoreshells.cannons.projectile_rack.IProjectileRackBlockEntity;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.AbstractRackedProjectile;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.RackedProjectileBlock;
import dev.modernarsenal.optics.ballistics.Shot;
import dev.modernarsenal.weapons.CoaxFire;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

import java.util.ArrayList;
import java.util.List;

/**
 * What a projectile rack (rocket rail, bomb rack) would launch now, read the way its {@code fireShot} reads it: the
 * first racked round from the breech forward leaves at its own {@code initialVelocity} (propellant does not change
 * it) from two blocks back from the block past the rack's end, along the line from the pivot.
 */
final class RackLoaded {

    static Shot shot(ServerLevel level, BlockPos cannon) {
        if (!(CoaxFire.contraptionAt(level, cannon) instanceof PitchOrientedContraptionEntity entity)
                || !(entity.getContraption() instanceof MountedProjectileRackContraption contraption)) return null;
        Direction forward = contraption.initialOrientation();
        BlockPos pos = contraption.getStartPos();
        List<StructureBlockInfo> roundBlocks = new ArrayList<>();
        AbstractRackedProjectile round = null;
        while (contraption.presentBlockEntities.get(pos) instanceof IProjectileRackBlockEntity rack) {
            StructureBlockInfo info = rack.cannonBehavior().block();
            if (round == null && info.state().getBlock() instanceof RackedProjectileBlock<?> block) {
                roundBlocks.add(info);
                if (block.isComplete(roundBlocks, forward)) round = block.getProjectile(level, roundBlocks);
            }
            pos = pos.relative(forward);
        }
        if (round == null) return null;
        Vec3 end = entity.toGlobalVector(Vec3.atCenterOf(pos.relative(forward)), 0);
        Vec3 pivot = entity.toGlobalVector(Vec3.atCenterOf(BlockPos.ZERO), 0);
        Vec3 axis = end.subtract(pivot).normalize();
        Vec3 muzzle = end.subtract(axis.scale(2));
        float speed = round.initialVelocity();
        ResourceLocation type = EntityType.getKey(round.getType());
        return new Shot(muzzle, axis, speed, speed, type, round.saveWithoutId(new CompoundTag()), Shot.roundOf(type),
                muzzle.distanceTo(pivot));
    }

    private RackLoaded() {}
}
