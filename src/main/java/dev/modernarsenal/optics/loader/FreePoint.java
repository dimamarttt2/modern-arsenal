package dev.modernarsenal.optics.loader;

import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPoint;
import dev.modernarsenal.weapons.WeaponsRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** A place the arm reaches for on an {@link ArmJob}: only for its joints, what happens there is the job's. */
public final class FreePoint extends ArmInteractionPoint {

    private final Vec3 at;

    public FreePoint(Level level, Vec3 at) {
        super(WeaponsRegistries.ATGM_ARM_POINT.get(), level, BlockPos.containing(at), Blocks.AIR.defaultBlockState());
        this.at = at;
    }

    public Vec3 at() {
        return at;
    }

    @Override
    protected Vec3 getInteractionPositionVector() {
        return at;
    }

    @Override
    protected Direction getInteractionDirection() {
        return Direction.DOWN;
    }

    @Override
    public void updateCachedState() {}

    @Override
    public boolean isValid() {
        return true;
    }
}
