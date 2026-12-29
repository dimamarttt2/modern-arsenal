package dev.modernarsenal.weapons.client;

import com.verr1.synaxis.api.camera.ViewSourceContext;
import com.verr1.synaxis.api.camera.ViewSourceFrame;
import com.verr1.synaxis.foundation.camera.client.CameraRenderPose;
import dev.modernarsenal.optics.client.OpticsCamera;
import dev.modernarsenal.optics.client.SightSession;
import dev.modernarsenal.weapons.MachineGunProfile;
import dev.modernarsenal.weapons.block.Gun;
import dev.modernarsenal.weapons.block.GunHost;
import dev.modernarsenal.weapons.net.GunnerPacket;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Quaternionf;

import java.util.Optional;

/**
 * The local player standing behind a machine gun: the camera sits at the gun's own sight (no zoom), the mouse moves
 * the gun's target and the barrel follows it at the gun's rates, the attack key is the trigger, sneak leaves.
 */
public final class GunnerSession {

    private static final float DEGREES_PER_COUNT = 0.15F;
    /** How far the mouse's target may run ahead of the barrel: it stays in view and never turns the long way round. */
    private static final float MAX_LEAD = 25;

    private static BlockPos gun;
    private static boolean shiftWasDown;
    private static float yaw;
    private static float pitch;

    public static boolean active() {
        return gun != null;
    }

    public static void enter(Level level, BlockPos pos) {
        Gun be = GunHost.at(level, pos).orElse(null);
        if (SightSession.active() || be == null || be.profile().isEmpty() || be.profile().get().coaxial()) return;
        if (!be.profile().get().control().manual()) {
            Minecraft.getInstance().gui.setOverlayMessage(Component.translatable("weapons.modernarsenal.remote_only"), false);
            return;
        }
        gun = pos.immutable();
        yaw = be.targetYaw();
        pitch = be.targetPitch();
        shiftWasDown = Minecraft.getInstance().options.keyShift.isDown();
    }

    public static void exit() {
        if (gun != null) send(false);
        gun = null;
    }

    /** True for the gun this player steers: its target is the mouse's, not the server's echo of it. */
    static boolean controls(Gun be) {
        return gun != null && gun.equals(be.entity().getBlockPos()) && be.entity().getLevel() == Minecraft.getInstance().level;
    }

    static Optional<Gun> entity() {
        Level level = Minecraft.getInstance().level;
        return gun != null && level != null ? GunHost.at(level, gun) : Optional.empty();
    }

    static void tick() {
        if (gun == null) return;
        Minecraft mc = Minecraft.getInstance();
        Optional<Gun> be = entity();
        if (mc.player == null || !mc.player.isAlive() || be.isEmpty() || be.get().profile().isEmpty()
                || mc.player.getEyePosition().distanceToSqr(worldCenter(be.get(), 1F)) > GunnerPacket.REACH * GunnerPacket.REACH) {
            exit();
            return;
        }
        boolean shift = mc.options.keyShift.isDown();
        if (shift && !shiftWasDown) {
            exit();
            return;
        }
        shiftWasDown = shift;
        send(true);
    }

    private static void send(boolean active) {
        if (Minecraft.getInstance().getConnection() == null) return;
        Minecraft mc = Minecraft.getInstance();
        boolean fire = active && mc.screen == null && mc.options.keyAttack.isDown();
        PacketDistributor.sendToServer(new GunnerPacket(gun, yaw, pitch, fire, active));
    }

    /** Mouse counts to a turn of the gun's target, with the vanilla sensitivity curve. */
    public static void turn(double dx, double dy) {
        entity().ifPresent(be -> be.profile().ifPresent(p -> {
            var options = Minecraft.getInstance().options;
            double s = options.sensitivity().get() * 0.6 + 0.2;
            double scale = s * s * s * 8.0 * DEGREES_PER_COUNT * be.sensitivity();
            float gunYaw = be.yaw(1F);
            float gunPitch = be.pitch(1F);
            float lead = Mth.clamp(Mth.wrapDegrees(yaw + (float) (dx * scale) - gunYaw), -MAX_LEAD, MAX_LEAD);
            yaw = p.clampYaw(gunYaw + lead);
            float tilt = pitch - (float) (dy * scale * (options.invertYMouse().get() ? -1 : 1));
            pitch = p.clampPitch(Mth.clamp(tilt, gunPitch - MAX_LEAD, gunPitch + MAX_LEAD));
            be.setTarget(yaw, pitch);
        }));
    }

    /** Camera at the gun's sight, turning with the barrel and with the body the gun stands on. */
    static Optional<ViewSourceFrame> view(ViewSourceContext context) {
        float partialTick = context.partialTick();
        Optional<Gun> found = entity();
        if (found.isEmpty()) return Optional.empty();
        Gun be = found.get();
        Optional<MachineGunProfile> profile = be.profile();
        if (profile.isEmpty()) return Optional.empty();

        float yaw = be.yaw(partialTick);
        float pitch = be.pitch(partialTick);
        Quaternionf rotation = be.aim(yaw, pitch, partialTick);
        Vec3 position = be.local(profile.get(), be.mountYaw(partialTick), yaw, pitch, profile.get().sight(), partialTick);
        Pose3dc pose = pose(be, partialTick);
        if (pose != null) {
            position = pose.transformPosition(position);
            rotation = new Quaternionf(pose.orientation()).mul(rotation);
        }
        return Optional.of(OpticsCamera.through(context, new CameraRenderPose(position, rotation, false)));
    }

    private static Vec3 worldCenter(Gun be, float partialTick) {
        Pose3dc pose = pose(be, partialTick);
        return pose == null ? be.entity().centerLocal() : pose.transformPosition(be.entity().centerLocal());
    }

    private static Pose3dc pose(Gun be, float partialTick) {
        SubLevel body = Sable.HELPER.getContaining(be.entity().getLevel(), be.entity().getBlockPos());
        return body instanceof ClientSubLevel client ? client.renderPose(partialTick) : null;
    }

    private GunnerSession() {}
}
