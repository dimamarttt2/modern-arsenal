package dev.modernarsenal.compat.cbc;

import com.simibubi.create.content.contraptions.AssemblyException;
import dev.modernarsenal.mount.MountPart;
import dev.modernarsenal.mount.Seat;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * A cannon on a mount: its cannon mount stays a block, and the assembled cannon is held where the mount turned it.
 * CBC turns a cannon in yaw and pitch only; what the mount turns it about its barrel is {@link RolledCannon}'s.
 */
final class MountedCannon implements MountPart {

    /** The cannon's entity stands at the bottom of its middle block and turns about the block's centre. */
    private static final Vec3 HEART = new Vec3(0, 0.5, 0);

    @Override
    public boolean is(BlockEntity be) {
        return be instanceof CannonMountBlockEntity;
    }

    @Override
    public Vector3f axis(BlockEntity be) {
        // north until there is a cannon to ask
        if (((CannonMountBlockEntity) be).getContraption() == null) return null;
        Direction way = ((CannonMountBlockEntity) be).getContraptionDirection();
        return way.getAxis().isVertical() ? null : way.step();
    }

    @Override
    public void assemble(BlockEntity be) throws AssemblyException {
        MountNetwork.assemble(be);
    }

    private static Vec3 heart(BlockEntity be) {
        Direction up = be.getBlockState().getValue(BlockStateProperties.VERTICAL_DIRECTION);
        return Vec3.atBottomCenterOf(be.getBlockPos().relative(up, -2)).add(HEART);
    }

    @Override
    public void carry(BlockEntity be, Seat seat) {
        CannonMountBlockEntity cannon = (CannonMountBlockEntity) be;
        PitchOrientedContraptionEntity entity = cannon.getContraption();
        if (entity == null || axis(be) == null) return;
        float pitch = hold(entity, seat, heart(be));
        cannon.setYaw(entity.yaw);
        cannon.setPitch(pitch);
    }

    /** Puts the cannon where the mount turned it, about its middle block's centre at rest. Returns its elevation. */
    static float hold(PitchOrientedContraptionEntity entity, Seat seat, Vec3 heart) {
        Direction rest = entity.getInitialOrientation();
        Vector3f now = seat.turn(1).transform(rest.step());
        float pitch = (float) Math.toDegrees(Math.asin(Mth.clamp(now.y, -1, 1)));
        // a cannon mount has limits of its own
        if (entity.getController() instanceof CannonMountBlockEntity) pitch = Mth.clamp(pitch, -entity.maximumDepression(), entity.maximumElevation());
        // a cannon mount hands these over at its own tick, which may come before the other one's
        entity.yaw = (float) Math.toDegrees(Math.atan2(-now.x, now.z));
        entity.pitch = (rest.getAxisDirection() == Direction.AxisDirection.POSITIVE) == (rest.getAxis() == Direction.Axis.X) ? pitch : -pitch;
        roll(entity, seat.turn(1).transform(new Vector3f(0, 1, 0)));
        Vec3 before = seat.move(heart, 0).subtract(HEART);
        entity.setPos(seat.move(heart, 1).subtract(HEART));
        entity.xo = entity.xOld = before.x;
        entity.yo = entity.yOld = before.y;
        entity.zo = entity.zOld = before.z;
        return pitch;
    }

    /** From where CBC's two angles leave the cannon's top to where the mount has it. */
    private static void roll(PitchOrientedContraptionEntity entity, Vector3f top) {
        RolledCannon cannon = (RolledCannon) entity;
        cannon.modernarsenal$roll(0);
        Vector3f plain = entity.applyRotation(new Vec3(0, 1, 0), 1).toVector3f();
        Vector3f barrel = entity.applyRotation(Vec3.atLowerCornerOf(entity.getInitialOrientation().getNormal()), 1).toVector3f();
        float roll = (float) Math.atan2(plain.cross(top, new Vector3f()).dot(barrel), plain.dot(top));
        if (Math.abs(roll) > 0.005f) cannon.modernarsenal$roll(roll);
    }

    @Override
    public void release(BlockEntity be) {
        CannonMountBlockEntity cannon = (CannonMountBlockEntity) be;
        if (cannon.getContraption() == null) return;
        cannon.setYaw(cannon.getContraptionDirection().toYRot());
        cannon.setPitch(0);
        ((RolledCannon) cannon.getContraption()).modernarsenal$roll(0);
        cannon.getContraption().setPos(heart(be).subtract(HEART));
    }
}
