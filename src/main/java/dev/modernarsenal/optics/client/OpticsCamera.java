package dev.modernarsenal.optics.client;

import dev.modernarsenal.mount.Seat;
import com.verr1.synaxis.api.camera.ViewSourceContext;
import com.verr1.synaxis.api.camera.ViewSourceFrame;
import com.verr1.synaxis.foundation.camera.client.CameraRenderPose;
import dev.modernarsenal.optics.SightView;
import dev.modernarsenal.optics.block.FireControl;
import dev.modernarsenal.optics.block.LinkType;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Optional;

/**
 * Synaxis asks this view source at the end of Camera.setup every frame with the frame's partialTick. The view sits at the lens
 * on the interpolated pose of the body the module stands on and follows the gun: the centre of the view is where the
 * shell fired now comes down (the fire control's impact direction, in the body's block space), the module's facing
 * before anything is known about the shot. The gaze is a ring the barrel is laid onto.
 */
public final class OpticsCamera {

    /** A view from a device: first person, no hands, no bobbing and no hurt shake; the chair keeps its own rotation mode. */
    public static ViewSourceFrame through(ViewSourceContext context, CameraRenderPose pose) {
        return ViewSourceFrame.firstPerson(context.controlRotationMode(), context.controlReferenceBody(), input -> pose)
                .withHiddenHands().withCalmView();
    }

    static Optional<ViewSourceFrame> view(ViewSourceContext context) {
        float partialTick = context.partialTick();
        Level level = Minecraft.getInstance().level;
        if (level == null || !SightSession.active()) return Optional.empty();

        Optional<BlockPos> modulePos = SightSession.modulePos(level);
        if (modulePos.isEmpty() || !(level.getBlockEntity(modulePos.get()) instanceof OpticsModuleBlockEntity module)) {
            return Optional.empty();
        }

        Vec3 position = module.eyeLocal(partialTick);
        Quaternionf bodyRotation = new Quaternionf();
        SubLevel body = Sable.HELPER.getContaining(level, modulePos.get());
        if (body instanceof ClientSubLevel client) {
            Pose3dc pose = client.renderPose(partialTick);
            position = pose.transformPosition(position);
            bodyRotation = new Quaternionf(pose.orientation());
        }

        // the commander's optics looks where its head turned; the gunner's is slaved to the barrel as drawn now and
        // looks along it or where its shell comes down, or along it with the reticle moved onto that point
        Quaternionf head = module.view(partialTick);
        Quaternionf barrel = new Quaternionf(head);
        Vector3f bore = module.panoramic() ? null : bore(level, module, bodyRotation, partialTick);
        Vector3f forward = new Quaternionf(barrel).transform(new Vector3f(0, 0, -1));
        Quaternionf slave = bore == null ? new Quaternionf() : new Quaternionf().rotationTo(forward, bore);
        Vector3f drop = bore == null ? null : module.drop();
        Vector3f impact = drop == null ? null : slave.transform(head.transform(drop));
        SightView view = module.sightView();
        barrel = impact != null && view == SightView.IMPACT
                ? new Quaternionf().rotationTo(forward, impact).mul(barrel) : slave.mul(barrel);
        SightSession.impact(impact != null && view == SightView.RISING
                ? new Quaternionf(barrel).conjugate().transform(new Vector3f(impact)) : null);
        barrel = new Quaternionf(bodyRotation).mul(barrel);
        SightSession.frame(barrel, hullRotation(level, bodyRotation, partialTick));
        FireControl.Lock lock = module.lock();
        if (lock != null && lock.taken() && Sable.HELPER.getContaining(level, lock.at().block()) instanceof ClientSubLevel target) {
            SightSession.follow(target.renderPose(partialTick).transformPosition(lock.at().point()).subtract(position).toVector3f());
        }
        return Optional.of(through(context, new CameraRenderPose(position, barrel, false)));
    }

    /** The linked cannon's axis in the module's block space, on both bodies' poses of this frame. */
    private static Vector3f bore(Level level, OpticsModuleBlockEntity module, Quaternionf moduleBody, float partialTick) {
        Vector3f bore = module.bore();
        Optional<BlockPos> cannon = module.selectedCannon();
        if (bore == null || cannon.isEmpty()) return null;
        Seat.at(level, cannon.get()).ifPresent(seat -> seat.turn(partialTick).transform(bore));
        if (Sable.HELPER.getContaining(level, cannon.get()) instanceof ClientSubLevel client) {
            new Quaternionf(client.renderPose(partialTick).orientation()).transform(bore);
        }
        return new Quaternionf(moduleBody).conjugate().transform(bore).normalize();
    }

    /**
     * The frame of relative gaze mode is the hull under the turret bearing, not the turret that carries the module,
     * otherwise the gaze would turn with the barrel and never be reached.
     */
    private static Quaternionf hullRotation(Level level, Quaternionf moduleBody, float partialTick) {
        Optional<BlockPos> bearing = SightSession.station(level).flatMap(s -> s.part(LinkType.TURRET_BEARING));
        if (bearing.isEmpty() || !level.hasChunkAt(bearing.get())) return moduleBody;
        SubLevel hull = Sable.HELPER.getContaining(level, bearing.get());
        return hull instanceof ClientSubLevel client
                ? new Quaternionf(client.renderPose(partialTick).orientation())
                : new Quaternionf();
    }

    private OpticsCamera() {}
}
