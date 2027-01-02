package dev.modernarsenal.mount;

import com.simibubi.create.content.contraptions.AssemblyException;
import com.verr1.synaxis.foundation.blockentity.NetworkBlockEntityAccess;
import com.verr1.synaxis.foundation.blockentity.NetworkBlockEntitySupport;
import com.verr1.synaxis.foundation.command.CommandKey;
import com.verr1.synaxis.foundation.command.CommandRegistry;
import com.verr1.synaxis.foundation.state.StateKey;
import com.verr1.synaxis.foundation.state.StateSchema;
import com.verr1.synaxis.foundation.state.SyncApplyMode;
import com.verr1.synaxis.foundation.state.SyncTarget;
import com.verr1.synaxis.foundation.ui.SynaxisUiText;
import com.verr1.synaxis.foundation.ui.UiSchema;
import com.verr1.synaxis.foundation.ui.Unit;
import dev.modernarsenal.optics.GunLimits;
import dev.modernarsenal.weapons.atgm.launcher.AtgmLauncherBlockEntity;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.mount.MountPart.Slot;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.optics.bus.PortRegistration;
import dev.modernarsenal.solid.Pose;
import dev.modernarsenal.weapons.MachineGunProfile.Sector;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * A mount without a body of its own: a full one turns and lifts, a vertical one only lifts. It carries one weapon and one
 * optics channel, attached with the connector and put on it with the assembly button. Their blocks stay where they were
 * placed but aim, fire, look and are drawn as if they rode the mount. Both sides turn it alike toward the same target.
 */
public final class Mount implements NetworkBlockEntitySupport.Hooks {

    /** What a click with the connector did. */
    public enum Attached { WEAPON, OPTICS, OFF, WEAPON_BUSY, OPTICS_BUSY, OTHER_BODY, TAKEN, REFUSED, CANNON }

    /** How far from the mount its axes may stand, blocks. */
    private static final int AXIS_REACH = 16;

    private enum Setting {
        YAW_RATE("drives", 60, 1, 360, "°/s", true), YAW_ACCEL("drives", 120, 0, 3000, "°/s²", true),
        PITCH_RATE("drives", 40, 1, 360, "°/s"), PITCH_ACCEL("drives", 120, 0, 3000, "°/s²"),
        YAW_MIN("limits", -180, -180, 180, "°", true), YAW_MAX("limits", 180, -180, 180, "°", true), PITCH_MIN("limits", -10, -90, 0, "°"), PITCH_MAX("limits", 30, 0, 90, "°"),
        SELF_X("axes"), SELF_Y("axes"), SELF_Z("axes"), COMPANION_X("axes"), COMPANION_Y("axes"), COMPANION_Z("axes"),
        PITCH_AXIS_AHEAD("axes", 0, -AXIS_REACH, AXIS_REACH, ""), PITCH_AXIS_UP("axes", 0, -AXIS_REACH, AXIS_REACH, ""),
        WEAPON_RIGHT("weapon"), WEAPON_UP("weapon"), WEAPON_AHEAD("weapon"),
        WEAPON_YAW("weapon", 0, -180, 180, "°"), WEAPON_PITCH("weapon", 0, -180, 180, "°"), WEAPON_ROLL("weapon", 0, -180, 180, "°"),
        OPTICS_RIGHT("optics"), OPTICS_UP("optics"), OPTICS_AHEAD("optics"),
        OPTICS_YAW("optics", 0, -180, 180, "°"), OPTICS_PITCH("optics", 0, -180, 180, "°"), OPTICS_ROLL("optics", 0, -180, 180, "°"),
        FIRE_RATE("weapon", 300, 10, 300, "rpm");

        final String group;
        final String id = name().toLowerCase(Locale.ROOT);
        final double initial, min, max;
        final String unit;
        final boolean fullOnly;
        final StateKey<Double> key;
        final CommandKey<Double> set;

        /** How far a part is moved, blocks. */
        Setting(String group) {
            this(group, 0, -16, 16, "");
        }

        Setting(String group, double initial, double min, double max, String unit) {
            this(group, initial, min, max, unit, false);
        }

        Setting(String group, double initial, double min, double max, String unit, boolean fullOnly) {
            this.group = group;
            this.initial = initial;
            this.min = min;
            this.max = max;
            this.unit = unit;
            this.fullOnly = fullOnly;
            key = StateKey.doubleKey(ModernArsenal.id("mount/" + id), initial);
            set = CommandKey.fromState(ModernArsenal.id("mount/set_" + id), key);
        }

        /** The two parts share their labels. */
        String lang() {
            return "mount.modernarsenal.ui." + id.replaceFirst("^(weapon|optics)_", "part_");
        }
    }

    private static final StateKey<String> NAME = StateKey.string(ModernArsenal.id("mount/device_name"), "Mount");
    private static final CommandKey<String> SET_NAME = CommandKey.fromState(ModernArsenal.id("mount/set_device_name"), NAME);
    private static final CommandKey<Unit> TOGGLE_ASSEMBLY =
            CommandKey.of(ModernArsenal.id("mount/toggle_assembly"), StreamCodec.unit(Unit.INSTANCE));

    /** What a Synaxis bearing has besides its physics, for each axis: yaw, then pitch. */
    private static final String[] AXES = {"yaw", "pitch"};
    private static final int MAX_TARGET = 360;
    private static final List<StateKey<Boolean>> ANGLE_MODE = axisKeys(id -> StateKey.bool(id, true), "_angle_mode");
    private static final List<StateKey<Double>> TARGET = axisKeys(id -> StateKey.doubleKey(id, 0.0), "_target");
    private static final List<StateKey<Boolean>> LOCK = axisKeys(id -> StateKey.bool(id, false), "_lock");
    private static final List<StateKey<String>> ANGLE = axisKeys(id -> StateKey.string(id, ""), "_angle");
    private static final List<StateKey<String>> SPEED = axisKeys(id -> StateKey.string(id, ""), "_speed");
    private static final List<CommandKey<Boolean>> SET_ANGLE_MODE = ANGLE_MODE.stream().map(Mount::setter).toList();
    private static final List<CommandKey<Double>> SET_TARGET = TARGET.stream().map(Mount::setter).toList();
    private static final List<CommandKey<Boolean>> SET_LOCK = LOCK.stream().map(Mount::setter).toList();

    private static <T> List<StateKey<T>> axisKeys(Function<ResourceLocation, StateKey<T>> key, String field) {
        return Arrays.stream(AXES).map(axis -> key.apply(ModernArsenal.id("mount/" + axis + field))).toList();
    }

    private static <T> CommandKey<T> setter(StateKey<T> key) {
        return CommandKey.fromState(key.id().withPath(path -> path.replace("mount/", "mount/set_")), key);
    }

    /** Which mount a channel was attached to, assembled or not. */
    private static final Map<Level, Map<BlockPos, Mount>> CHANNELS = new ConcurrentHashMap<>();

    /** The clients are told of a target this far from the last one, degrees. */
    private static final float SYNC_STEP = 0.002F;
    /** A steady barrel's target is sent again this often: a client takes the body's turn out by itself, a little late. */
    private static final int STEADY_SYNC_TICKS = 5;
    /** Ticks a channel's last word on the aim holds. */
    private static final int LAID_TICKS = 2;
    /** The share of the way to the server's target a client's goes in a tick: packets come unevenly. */
    private static final float FOLLOW = 0.5F;

    private static HeldCannon.Kind cannons;
    /** Levels of a guide's scenes: nobody looks mounts up there, and no one says when such a level is gone. */
    public static Predicate<Level> staged = level -> false;

    private final BlockEntity host;
    private final NetworkBlockEntitySupport support;
    public final boolean full;

    private final double[] settings = Arrays.stream(Setting.values()).mapToDouble(s -> s.initial).toArray();
    private String name = NAME.fallback();
    /** Positions are kept from the mount, so they hold when the whole vehicle is moved. */
    private final Map<Slot, BlockPos> attached = new HashMap<>();
    /** Where the weapon points when it is a cannon held by the mount itself, else null. */
    private Direction front;
    @Nullable
    private final HeldCannon cannon;
    private boolean cannonHeld;
    private boolean reassemble;
    private int firePower;
    private volatile long fireTick = Long.MIN_VALUE / 2;
    private boolean assembled;
    private volatile Map<BlockPos, Seat> seats = Map.of();

    private final PortRegistration registration = new PortRegistration();
    private MountPort port;

    private float yaw, prevYaw, yawSpeed, targetYaw;
    private float pitch, prevPitch, pitchSpeed, targetPitch;
    /** Rates asked for by the channel laying the mount, degrees a second; its own ones cap them. */
    private float laidYawRate = Float.MAX_VALUE, laidPitchRate = Float.MAX_VALUE;
    /** The barrel is held still in the world while the body turns under it. */
    private boolean steady;
    private long laidTick = Long.MIN_VALUE / 2;
    /** The target last sent; on a client, last received. */
    private float sentYaw, sentPitch;
    /** By axis: the target is a speed, that speed, whether the axis is locked, and at what angle. */
    private final boolean[] speedMode = new boolean[2];
    private final float[] speedTarget = new float[2];
    private final boolean[] locked = new boolean[2], sentLocked = new boolean[2];
    private final float[] lockedAt = new float[2];
    private boolean unsent;
    private Quaternionf prevFrame;
    /** Where what is mounted points at rest, degrees right of the mount's front: the mount aims and lifts along it. */
    private volatile float heading;
    /** On a client while the model is edited: everything is shown at zero, as the editor draws the model. */
    private volatile boolean resting;
    private boolean placed;

    public Mount(BlockEntity host, NetworkBlockEntityAccess access, boolean full) {
        this.host = host;
        this.full = full;
        this.support = new NetworkBlockEntitySupport(access, this);
        cannon = cannons == null ? null : cannons.create(this);
    }

    public static void registerCannons(HeldCannon.Kind kind) {
        cannons = kind;
    }

    /** The mount the channel at {@code pos} is attached to. */
    public static Optional<Mount> carrying(Level level, BlockPos pos) {
        Mount mount = CHANNELS.getOrDefault(level, Map.of()).get(pos);
        return mount == null || mount.gone() || !pos.equals(mount.channel()) ? Optional.empty() : Optional.of(mount);
    }

    static void forget(Level level) {
        CHANNELS.remove(level);
    }

    public static Optional<Mount> at(Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof MountHost host ? Optional.of(host.mount()) : Optional.empty();
    }

    public NetworkBlockEntitySupport support() {
        return support;
    }

    public BlockPos pos() {
        return host.getBlockPos();
    }

    @Nullable
    public Level level() {
        return host.getLevel();
    }

    boolean gone() {
        return host.isRemoved();
    }

    public String deviceName() {
        return name;
    }

    public boolean assembled() {
        return assembled;
    }

    private double setting(Setting s) {
        return settings[s.ordinal()];
    }

    /** Rounds a minute at each redstone strength a CBC autocannon knows, from 1 up. */
    private static final int[] AUTOCANNON_RATES = {10, 15, 20, 25, 30, 40, 50, 60, 80, 100, 120, 150, 200, 240, 300};

    /** The highest of those steps within the limit set. */
    public int fireRateStep() {
        int step = 1;
        while (step < AUTOCANNON_RATES.length && AUTOCANNON_RATES[step] <= setting(Setting.FIRE_RATE)) step++;
        return step;
    }

    // --- pose ---

    /** The mount's own frame at zero: looks along -Z. */
    public Quaternionf frame() {
        Direction facing = host.getBlockState().getValue(HorizontalDirectionalBlock.FACING);
        return new Quaternionf().rotateY((float) Math.toRadians(180 - facing.toYRot()));
    }

    public float yaw(float partialTick) {
        return resting ? 0 : prevYaw + Mth.wrapDegrees(yaw - prevYaw) * partialTick;
    }

    public float pitch(float partialTick) {
        return resting ? 0 : Mth.lerp(partialTick, prevPitch, pitch);
    }

    private Vector3f vector(Setting right, Setting up, Setting ahead) {
        return new Vector3f(right == null ? 0 : (float) setting(right), up == null ? 0 : (float) setting(up), (float) -setting(ahead));
    }

    private Vector3f self() {
        return vector(Setting.SELF_X, Setting.SELF_Y, Setting.SELF_Z);
    }

    private Vector3f companion() {
        return vector(Setting.COMPANION_X, Setting.COMPANION_Y, Setting.COMPANION_Z);
    }

    /**
     * The point everything carried turns about, from the block's centre in the mount's frame. As with a Synaxis bearing
     * the companion point of the build sits on the self point of the mount; at rest the build stands where it was made.
     */
    public Vector3f yawAxis() {
        return resting ? companion() : self();
    }

    /** How far everything carried stands from where it was made, in the mount's frame. */
    public Vector3f carriedOff() {
        return resting ? new Vector3f() : self().sub(companion());
    }

    /** Where the trunnions are from the block's centre, in the mount's frame. */
    public Vector3f pitchAxis() {
        return headed().transform(vector(null, Setting.PITCH_AXIS_UP, Setting.PITCH_AXIS_AHEAD)).add(yawAxis());
    }

    /** From the mount's own front to that of what it carries. */
    public Quaternionf headed() {
        return new Quaternionf().rotateY((float) Math.toRadians(-heading));
    }

    public void rest(boolean resting) {
        this.resting = resting;
    }

    /**
     * Puts an axis through a point of the build, from the block's centre in the block space as it was made. The build and
     * the other axis stay where they are; a mount that only lifts has the one axis.
     */
    public void setAxis(boolean turret, Vector3f point) {
        Vector3f to = frame().conjugate().transform(new Vector3f(point)), off = self().sub(companion());
        Vector3f lift = turret ? headed().transform(vector(null, Setting.PITCH_AXIS_UP, Setting.PITCH_AXIS_AHEAD)).add(companion()) : to;
        if (turret || !full) {
            put(to, Setting.COMPANION_X, Setting.COMPANION_Y, Setting.COMPANION_Z);
            put(off.add(to), Setting.SELF_X, Setting.SELF_Y, Setting.SELF_Z);
        }
        Vector3f arm = headed().conjugate().transform(new Vector3f(lift).sub(companion()));
        put(Setting.PITCH_AXIS_UP, arm.y);
        put(Setting.PITCH_AXIS_AHEAD, -arm.z);
        changed();
    }

    private void put(Vector3f v, Setting right, Setting up, Setting ahead) {
        put(right, v.x);
        put(up, v.y);
        put(ahead, -v.z);
    }

    /** Fine enough for a sixteenth of a block, and no -0 left by a tiny negative number. */
    private void put(Setting s, double value) {
        settings[s.ordinal()] = Math.round(Mth.clamp(value, s.min, s.max) * 10000) / 10000.0;
    }

    public Quaternionf yawed(float partialTick) {
        return new Quaternionf().rotateY((float) Math.toRadians(-yaw(partialTick)));
    }

    public Quaternionf lifted(float partialTick) {
        return headed().rotateX((float) Math.toRadians(pitch(partialTick))).mul(headed().conjugate());
    }

    /** How the part is turned on the mount by its settings, in the mount's frame. */
    private Quaternionf set(Slot slot) {
        boolean weapon = slot == Slot.WEAPON;
        return new Quaternionf().rotateYXZ((float) Math.toRadians(-setting(weapon ? Setting.WEAPON_YAW : Setting.OPTICS_YAW)),
                (float) Math.toRadians(setting(weapon ? Setting.WEAPON_PITCH : Setting.OPTICS_PITCH)),
                (float) Math.toRadians(-setting(weapon ? Setting.WEAPON_ROLL : Setting.OPTICS_ROLL)));
    }

    private Vector3f shift(Slot slot) {
        return slot == Slot.WEAPON ? vector(Setting.WEAPON_RIGHT, Setting.WEAPON_UP, Setting.WEAPON_AHEAD)
                : vector(Setting.OPTICS_RIGHT, Setting.OPTICS_UP, Setting.OPTICS_AHEAD);
    }

    /** How far a part has turned from where its blocks stand, in the block space. */
    Quaternionf turn(Slot slot, float partialTick) {
        Quaternionf frame = frame();
        return new Quaternionf(frame).mul(yawed(partialTick)).mul(lifted(partialTick)).mul(set(slot)).mul(frame.conjugate());
    }

    /** Where a point of a part's blocks is now, in the block space. */
    Vec3 move(Vec3 point, Seat seat, float partialTick) {
        Vec3 centre = pos().getCenter();
        Quaternionf frame = frame(), back = new Quaternionf(frame).conjugate();
        Vector3f v = back.transform(point.subtract(centre).toVector3f());
        Vector3f heart = back.transform(seat.of().getCenter().subtract(centre).toVector3f());
        set(seat.slot()).transform(v.sub(heart)).add(heart).add(shift(seat.slot()));
        frame.transform(swing(v, true, partialTick));
        return centre.add(v.x, v.y, v.z);
    }

    /** Takes a point of the build, in the mount's frame, to where the axes hold it now. */
    private Vector3f swing(Vector3f v, boolean lifts, float partialTick) {
        Vector3f lift = pitchAxis(), turn = yawAxis();
        v.add(carriedOff());
        if (lifts) lifted(partialTick).transform(v.sub(lift)).add(lift);
        return yawed(partialTick).transform(v.sub(turn)).add(turn);
    }

    /** The mount's own model: what turns, or what lifts too. */
    public Pose model(boolean lifts) {
        return new Pose() {

            @Override
            public Vec3 move(Vec3 point, float partialTick) {
                Vec3 centre = pos().getCenter();
                Quaternionf frame = frame();
                Vector3f v = new Quaternionf(frame).conjugate().transform(point.subtract(centre).toVector3f());
                frame.transform(swing(v, lifts, partialTick));
                return centre.add(v.x, v.y, v.z);
            }

            @Override
            public Quaternionf turn(float partialTick) {
                Quaternionf frame = frame(), turn = new Quaternionf(frame).mul(yawed(partialTick));
                if (lifts) turn.mul(lifted(partialTick));
                return turn.mul(frame.conjugate());
            }
        };
    }

    /** Yaw to the right and pitch up, degrees, of a direction in the mount's frame. */
    private static float[] angles(Vector3f d) {
        d.normalize();
        return new float[]{(float) Math.toDegrees(Math.atan2(d.x, -d.z)), (float) Math.toDegrees(Math.asin(Mth.clamp(d.y, -1, 1)))};
    }

    /** How far up the weapon stands on the mount when the mount is level, degrees. */
    private float tipped() {
        Seat seat = weaponSeat();
        Vector3f axis = seat == null ? null : seat.axis();
        return axis == null ? 0 : angles(set(Slot.WEAPON).transform(frame().conjugate().transform(axis)))[1];
    }

    @Nullable
    private Seat weaponSeat() {
        return seats.values().stream().filter(s -> s.slot() == Slot.WEAPON).findAny().orElse(null);
    }

    private Quaternionf worldFrame() {
        SubLevel body = Sable.HELPER.getContaining(level(), pos());
        return body == null ? frame() : new Quaternionf(body.logicalPose().orientation()).mul(frame());
    }

    // --- aim ---

    /** The target of an axis from the bus or the settings: an angle, or degrees a second in its speed mode. */
    void setTarget(int axis, float value) {
        float target = Mth.clamp(value, -MAX_TARGET, MAX_TARGET);
        if (speedMode[axis]) speedTarget[axis] = target;
        else aim(axis == 0, target);
    }

    void setLocked(int axis, boolean lock) {
        if (lock && !locked[axis]) lockedAt[axis] = axis == 0 ? yaw : pitch;
        locked[axis] = lock;
    }

    boolean locked(int axis) {
        return locked[axis];
    }

    /** Degrees a second. */
    float speed(int axis) {
        return (axis == 0 ? yawSpeed : pitchSpeed) * 20;
    }

    private void aim(boolean turret, float degrees) {
        if (turret) targetYaw = Mth.wrapDegrees(degrees);
        else targetPitch = degrees;
    }

    /**
     * One axis of a station's aim: the turn left, radians, so that {@code weapon} (the mount's own when it is not on it)
     * points along {@code world}, however the settings have turned that weapon. With {@code drives} the mount goes there at no more than {@code rate} degrees a second.
     */
    public double lay(boolean turret, @Nullable BlockPos weapon, Vector3f world, boolean drives, double rate, boolean stabilized) {
        float[] want = angles(worldFrame().conjugate().transform(new Vector3f(world)));
        Seat seat = weapon == null ? null : seats.get(weapon);
        if (seat == null) seat = weaponSeat();
        Vector3f axis = seat == null ? null : seat.axis();
        float[] rest = axis == null ? new float[]{heading, 0} : angles(set(seat.slot()).transform(frame().conjugate().transform(axis)));
        int i = turret ? 0 : 1;
        float target = Mth.wrapDegrees(want[i] - rest[i]);
        if (drives) {
            aim(turret, target);
            if (turret) laidYawRate = (float) rate;
            else laidPitchRate = (float) rate;
            unsent |= steady != stabilized;
            steady = stabilized;
            laidTick = level().getGameTime();
        }
        return Math.toRadians(turret ? Mth.wrapDegrees(target - yaw) : target - pitch);
    }

    private Sector yawDrive() {
        float min = full ? (float) setting(Setting.YAW_MIN) : 0, max = full ? (float) setting(Setting.YAW_MAX) : 0;
        // the greater limit first: the arc goes through the rear
        return new Sector(min, max < min ? max + 360 : max, Math.min(laidYawRate, (float) setting(Setting.YAW_RATE)), (float) setting(Setting.YAW_ACCEL));
    }

    /** Where an axis stops; null for a turret that turns all round. */
    @Nullable
    public GunLimits.Range limits(boolean turret) {
        Sector drive = turret ? yawDrive() : pitchDrive();
        return turret && drive.full() ? null : new GunLimits.Range(drive.min(), drive.max());
    }

    /** The same angle counted the way the sector is: one through the rear goes past 180. */
    private static float around(Sector sector, float angle) {
        float middle = (sector.min() + sector.max()) / 2;
        return sector.full() ? angle : middle + Mth.wrapDegrees(angle - middle);
    }

    /** The limits are the weapon's elevation, so a weapon the settings have tipped moves them the other way. */
    private Sector pitchDrive() {
        float tipped = tipped();
        return new Sector((float) setting(Setting.PITCH_MIN) - tipped, (float) setting(Setting.PITCH_MAX) - tipped,
                Math.min(laidPitchRate, (float) setting(Setting.PITCH_RATE)), (float) setting(Setting.PITCH_ACCEL));
    }

    public void tick() {
        Level level = level();
        if (level == null) return;
        support.ensureDefined();
        heading = heading(level);
        if (channel() != null && !staged.test(level)) CHANNELS.computeIfAbsent(level, l -> new ConcurrentHashMap<>()).put(channel(), this);
        prevYaw = yaw;
        prevPitch = pitch;
        if (assembled) turnAxes();
        else yaw = prevYaw = yawSpeed = targetYaw = lockedAt[0] = pitch = prevPitch = pitchSpeed = targetPitch = lockedAt[1] = 0;
        seat(level);
        if (level instanceof ServerLevel server) serverTick(server);
    }

    /** The weapon says where the front is, the channel when there is no weapon. */
    private float heading(Level level) {
        for (Slot slot : Slot.values()) {
            BlockPos at = part(slot);
            BlockEntity be = at == null || !level.isLoaded(at) ? null : level.getBlockEntity(at);
            Vector3f axis = slot == Slot.WEAPON && front != null ? front.step() : MountPart.of(be).map(kind -> kind.axis(be)).orElse(null);
            if (axis == null) continue;
            Vector3f way = set(slot).transform(frame().conjugate().transform(new Vector3f(axis)));
            if (Math.hypot(way.x, way.z) > 0.01) return angles(way)[0];
        }
        return 0;
    }

    private void turnAxes() {
        Quaternionf frame = worldFrame();
        if (steady && prevFrame != null && !frame.equals(prevFrame)) hold(new Quaternionf(frame).conjugate().mul(prevFrame));
        prevFrame = frame;
        boolean server = !level().isClientSide;
        if (!server) {
            targetYaw = Mth.wrapDegrees(targetYaw + Mth.wrapDegrees(sentYaw - targetYaw) * FOLLOW);
            targetPitch += (sentPitch - targetPitch) * FOLLOW;
        }
        if (server && level().getGameTime() - laidTick > LAID_TICKS) runTargets();
        Sector drive = yawDrive();
        yaw = around(drive, yaw);
        // a locked axis stops at once; a client still comes to where the server stopped
        if (!full || locked[0] && server) {
            yawSpeed = 0;
        } else {
            float[] turned = drive.drive(yaw, yawSpeed, drive.clamp(around(drive, locked[0] ? lockedAt[0] : targetYaw)));
            yaw = turned[0];
            yawSpeed = turned[1];
        }
        drive = pitchDrive();
        if (locked[1] && server) {
            pitchSpeed = 0;
        } else {
            float[] tipped = drive.drive(pitch, pitchSpeed, drive.clamp(locked[1] ? lockedAt[1] : targetPitch));
            pitch = tipped[0];
            pitchSpeed = tipped[1];
        }
    }

    /** In speed mode the target itself moves, no faster than the drive can follow. */
    private void runTargets() {
        if (speedMode[0] && full && !locked[0]) {
            Sector drive = yawDrive();
            float step = Mth.clamp(speedTarget[0], -drive.rate(), drive.rate()) / 20;
            targetYaw = Mth.wrapDegrees(drive.clamp(around(drive, targetYaw) + step));
        }
        if (speedMode[1] && !locked[1]) {
            Sector drive = pitchDrive();
            targetPitch = drive.clamp(drive.clamp(targetPitch) + Mth.clamp(speedTarget[1], -drive.rate(), drive.rate()) / 20);
        }
    }

    /** Turns the barrel back by what its frame turned in the last tick. */
    private void hold(Quaternionf turn) {
        // not Mth's sine table: its 0.005 degree steps would add up tick after tick
        double up = Math.toRadians(pitch), side = Math.toRadians(heading + yaw);
        float[] now = angles(turn.transform(new Vector3f((float) (Math.sin(side) * Math.cos(up)), (float) Math.sin(up),
                (float) (-Math.cos(side) * Math.cos(up)))));
        float dYaw = Mth.wrapDegrees(now[0] - heading - yaw), dPitch = now[1] - pitch;
        if (full && !locked[0]) yaw = yawDrive().clamp(around(yawDrive(), yaw + dYaw));
        if (!locked[1]) pitch = pitchDrive().clamp(pitch + dPitch);
        targetYaw = Mth.wrapDegrees(targetYaw + dYaw);
        targetPitch += dPitch;
        if (level().isClientSide) {
            sentYaw = Mth.wrapDegrees(sentYaw + dYaw);
            sentPitch += dPitch;
        }
    }

    private void serverTick(ServerLevel level) {
        if (reassemble) {
            reassemble = false;
            try {
                if (!assembled) toggleAssembly();
            } catch (AssemblyException e) {
                ModernArsenal.LOGGER.warn("Mount at {} not assembled again: {}", pos(), e.component.getString());
            }
        }
        signal(level);
        if (port == null || !port.deviceName().equals(name)) port = new MountPort(host, this, registration.endpoint(), name);
        registration.tick(level, port);
        support.afterServerTick();
        long now = level.getGameTime();
        if (now - laidTick > LAID_TICKS && (steady || laidYawRate != Float.MAX_VALUE || laidPitchRate != Float.MAX_VALUE)) {
            steady = false;
            laidYawRate = laidPitchRate = Float.MAX_VALUE;
            unsent = true;
        }
        float toYaw = locked[0] ? lockedAt[0] : targetYaw, toPitch = locked[1] ? lockedAt[1] : targetPitch;
        if (unsent || steady && now % STEADY_SYNC_TICKS == 0 || !Arrays.equals(locked, sentLocked) || Math.abs(Mth.wrapDegrees(toYaw - sentYaw)) > SYNC_STEP
                || Math.abs(toPitch - sentPitch) > SYNC_STEP) {
            sentYaw = toYaw;
            sentPitch = toPitch;
            System.arraycopy(locked, 0, sentLocked, 0, 2);
            unsent = false;
            host.setChanged();
            PacketDistributor.sendToPlayersTrackingChunk(level, new ChunkPos(pos()),
                    new MountAimPacket(pos(), toYaw, toPitch, laidYawRate, laidPitchRate, steady, locked[0], locked[1]));
        }
    }

    /** The server's target; the angles follow it here by themselves. */
    void follow(MountAimPacket aim) {
        sentYaw = lockedAt[0] = aim.yaw();
        sentPitch = lockedAt[1] = aim.pitch();
        locked[0] = aim.yawLocked();
        locked[1] = aim.pitchLocked();
        laidYawRate = aim.yawRate();
        laidPitchRate = aim.pitchRate();
        steady = aim.steady();
    }

    /** Everything about the mount but its aim. The host's data has the whole workspace in it, so not on every turn. */
    private void changed() {
        host.setChanged();
        if (level() != null && !level().isClientSide) level().sendBlockUpdated(pos(), host.getBlockState(), host.getBlockState(), 3);
    }

    // --- parts ---

    /** Where the weapon or the channel stands, null when none is attached. */
    @Nullable
    public BlockPos part(Slot slot) {
        BlockPos at = attached.get(slot);
        return at == null ? null : pos().offset(at);
    }

    /** The channel to look through: the attached one, or the weapon when it is a station with optics of its own. */
    @Nullable
    public BlockPos channel() {
        BlockPos optics = part(Slot.OPTICS), weapon = part(Slot.WEAPON);
        return optics != null ? optics : weapon != null && level().getBlockEntity(weapon) instanceof OpticsModuleBlockEntity ? weapon : null;
    }

    /** The block the weapon is linked by: a cannon held by the mount itself goes by the mount. */
    @Nullable
    public BlockPos weapon() {
        return front != null ? pos() : part(Slot.WEAPON);
    }

    @Nullable
    public HeldCannon cannon() {
        return cannon;
    }

    Direction front() {
        return front;
    }

    boolean carries(Seat seat) {
        return seat.equals(seats.get(seat.pos()));
    }

    private void seat(Level level) {
        Map<BlockPos, Seat> now = new HashMap<>();
        if (assembled) {
            for (Slot slot : Slot.values()) {
                BlockPos of = part(slot);
                if (slot == Slot.WEAPON && front != null) {
                    if (cannon != null && cannon.entity() != null) now.put(pos(), new Seat(this, pos(), slot, of));
                    continue;
                }
                if (of == null || !level.isLoaded(of)) continue;
                BlockEntity be = level.getBlockEntity(of);
                MountPart.of(be).ifPresent(kind -> kind.members(be).forEach(pos -> now.put(pos, new Seat(this, pos, slot, of))));
            }
        }
        Map<BlockPos, Seat> before = seats;
        seats = now;
        before.forEach((pos, seat) -> {
            if (!seat.equals(now.get(pos))) letGo(seat);
        });
        for (Seat seat : now.values()) {
            if (!staged.test(level)) seat.take();
            if (seat.pos().equals(pos())) {
                cannon.carry(seat);
                continue;
            }
            BlockEntity be = level.getBlockEntity(seat.pos());
            MountPart.of(be).ifPresent(kind -> kind.carry(be, seat));
        }
    }

    private void letGo(Seat seat) {
        seat.leave();
        Level level = level();
        if (level == null || !level.isLoaded(seat.pos()) || seats.containsKey(seat.pos())) return;
        BlockEntity be = level.getBlockEntity(seat.pos());
        MountPart.of(be).ifPresent(kind -> kind.release(be));
    }

    /** Attaches the part at {@code clicked}, or takes it off when it is this mount's already. */
    public Attached attach(BlockPos clicked) throws AssemblyException {
        Level level = level();
        BlockEntity be = level.getBlockEntity(clicked);
        MountPart kind = MountPart.of(be).orElse(null);
        boolean bare = kind == null && isCannon(clicked);
        if (kind == null && !bare) return Attached.REFUSED;
        Slot slot = bare ? Slot.WEAPON : kind.slot(be);
        BlockPos held = part(slot);
        HeldCannon.Shape shape = bare ? cannons.survey(level, clicked) : null;
        if (bare && front != null && !clicked.equals(held) && shape.blocks().contains(held)) {
            pivot(clicked, shape.front());
            return Attached.CANNON;
        }
        if (held != null && (bare ? front != null && clicked.equals(held) : kind.members(be).contains(held))) {
            attached.remove(slot);
            if (bare) front = null;
            changed();
            return Attached.OFF;
        }
        // the block of a part that is gone leaves its place to another one
        boolean there = held != null && (slot == Slot.WEAPON && front != null
                ? cannon != null && cannon.entity() != null || isCannon(held) : MountPart.of(level.getBlockEntity(held)).isPresent());
        if (there) {
            return slot == Slot.WEAPON ? Attached.WEAPON_BUSY : Attached.OPTICS_BUSY;
        }
        if (Seat.at(level, clicked).isPresent()) return Attached.TAKEN;
        if (Sable.HELPER.getContaining(level, clicked) != Sable.HELPER.getContaining(level, pos())) return Attached.OTHER_BODY;
        if (bare) {
            // CBC turns a cannon about the axes of a level one
            if (shape.front().getAxis().isVertical()) return Attached.REFUSED;
            pivot(clicked, shape.front());
            if (assembled) cannon.assemble(clicked);
            changed();
            return Attached.CANNON;
        }
        if (slot == Slot.WEAPON) front = null;
        attached.put(slot, clicked.subtract(pos()));
        changed();
        return slot == Slot.WEAPON ? Attached.WEAPON : Attached.OPTICS;
    }

    private boolean isCannon(BlockPos at) {
        return cannons != null && cannons.is(level().getBlockState(at));
    }

    /** Every block of the cannon this one belongs to, empty when it makes none. */
    public static Set<BlockPos> cannonAt(Level level, BlockPos at) {
        try {
            return cannons != null && cannons.is(level.getBlockState(at)) ? cannons.survey(level, at).blocks() : Set.of();
        } catch (AssemblyException e) {
            return Set.of();
        }
    }

    /** Where the cannon this block belongs to points; null when it makes none. */
    @Nullable
    public static Direction cannonFront(Level level, BlockPos at) {
        try {
            return cannons != null && cannons.is(level.getBlockState(at)) ? cannons.survey(level, at).front() : null;
        } catch (AssemblyException e) {
            return null;
        }
    }

    /** The cannon turns about the block it was picked by. */
    private void pivot(BlockPos at, Direction way) throws AssemblyException {
        Vector3f point = at.getCenter().subtract(pos().getCenter()).toVector3f().add(frame().transform(shift(Slot.WEAPON)));
        if (Math.max(Math.abs(point.x), Math.max(Math.abs(point.y), Math.abs(point.z))) > AXIS_REACH) {
            throw new AssemblyException(Component.translatable("mount.modernarsenal.too_far", AXIS_REACH));
        }
        attached.put(Slot.WEAPON, at.subtract(pos()));
        front = way;
        heading = heading(level());
        Vector3f to = frame().conjugate().transform(point);
        put(to, Setting.SELF_X, Setting.SELF_Y, Setting.SELF_Z);
        put(to, Setting.COMPANION_X, Setting.COMPANION_Y, Setting.COMPANION_Z);
        put(Setting.PITCH_AXIS_UP, 0);
        put(Setting.PITCH_AXIS_AHEAD, 0);
        changed();
    }

    /** The mount's block is broken: the cannon it holds becomes blocks again. */
    public void takeApart() {
        if (cannon != null) cannon.takeApart();
        if (!assembled) return;
        assembled = false;
        changed();
    }

    /** Assembles again at its next tick, where it is put with a body made of its blocks. */
    public void reassemble() {
        reassemble = true;
        host.setChanged();
    }

    /** Fires the weapon on the mount; to be called every tick while the trigger is held. */
    public void fire() {
        fireTick = level().getGameTime();
    }

    /** Redstone at the mount, or the bus. A cannon is fired while it lasts, a launcher sends one missile a pulse. */
    private void signal(ServerLevel level) {
        int power = level.getGameTime() - fireTick <= 1 ? 15 : level.getBestNeighborSignal(pos());
        boolean held = cannon != null && cannon.entity() != null;
        if (held && (power != firePower || !cannonHeld)) cannon.signal(power, power > 0 != firePower > 0);
        cannonHeld = held;
        if (power > 0 && firePower == 0 && launcher() != null) launcher().fire();
        if (power != firePower) host.setChanged();
        firePower = power;
    }

    @Nullable
    public AtgmLauncherBlockEntity launcher() {
        BlockPos at = part(Slot.WEAPON);
        return at != null && level().getBlockEntity(at) instanceof AtgmLauncherBlockEntity launcher ? launcher : null;
    }

    private void toggleAssembly() throws AssemblyException {
        if (assembled) {
            takeApart();
            return;
        }
        if (front != null && cannon != null) cannon.assemble(part(Slot.WEAPON));
        for (Slot slot : Slot.values()) {
            BlockPos at = part(slot);
            BlockEntity be = at == null ? null : level().getBlockEntity(at);
            MountPart kind = MountPart.of(be).orElse(null);
            if (kind != null) kind.assemble(be);
        }
        assembled = true;
        changed();
    }

    // --- settings ---

    @Override
    public void defineState(StateSchema.Builder builder) {
        builder.field(NAME).runtime().editable().sync(SyncTarget.UI).validate(v -> v != null && !v.isBlank())
                .bind(() -> name, v -> {
                    name = v.trim();
                    changed();
                });
        for (int i = 0; i < AXES.length; i++) {
            int axis = i;
            builder.field(ANGLE_MODE.get(i)).runtime().editable().sync(SyncTarget.UI).bind(() -> !speedMode[axis], v -> {
                if (v == speedMode[axis]) speedTarget[axis] = 0;
                speedMode[axis] = !v;
                changed();
            });
            builder.field(TARGET.get(i)).runtime().editable().sync(SyncTarget.UI).validate(v -> v != null && Math.abs(v) <= MAX_TARGET)
                    .bind(() -> (double) (speedMode[axis] ? speedTarget[axis] : axis == 0 ? targetYaw : targetPitch), v -> {
                        setTarget(axis, v.floatValue());
                        host.setChanged();
                    });
            builder.field(LOCK.get(i)).runtime().editable().sync(SyncTarget.UI).bind(() -> locked[axis], v -> {
                setLocked(axis, v);
                host.setChanged();
            });
            readout(builder, ANGLE.get(i), () -> axis == 0 ? Mth.wrapDegrees(yaw) : pitch);
            readout(builder, SPEED.get(i), () -> speed(axis));
        }
        for (Setting s : Setting.values()) {
            builder.field(s.key).runtime().editable().sync(SyncTarget.UI).validate(v -> v != null && v >= s.min && v <= s.max)
                    .bind(() -> setting(s), v -> {
                        put(s, v);
                        changed();
                    });
        }
    }

    private static void readout(StateSchema.Builder builder, StateKey<String> key, Supplier<Float> value) {
        builder.field(key).runtime().serverOnly().sync(SyncTarget.UI).syncApply(SyncApplyMode.REPLICA_ONLY)
                .readOnly(() -> String.format(Locale.ROOT, "%.1f", value.get()));
    }

    @Override
    public void defineCommands(CommandRegistry commands) {
        commands.registerSetField(SET_NAME, NAME);
        for (int i = 0; i < AXES.length; i++) {
            commands.registerSetField(SET_ANGLE_MODE.get(i), ANGLE_MODE.get(i));
            commands.registerSetField(SET_TARGET.get(i), TARGET.get(i));
            commands.registerSetField(SET_LOCK.get(i), LOCK.get(i));
        }
        for (Setting s : Setting.values()) commands.registerSetField(s.set, s.key);
        commands.register(TOGGLE_ASSEMBLY, (context, unit) -> {
            try {
                toggleAssembly();
                context.player().displayClientMessage(Component.translatable(
                        assembled ? "mount.modernarsenal.assembled" : "mount.modernarsenal.disassembled"), true);
            } catch (AssemblyException e) {
                context.player().displayClientMessage(e.component, true);
            }
        });
    }

    @Override
    public void defineUi(UiSchema.Builder ui) {
        ui.page("settings", SynaxisUiText.text("common.page.settings")).group("identity", SynaxisUiText.text("common.group.identity"));
        ui.text(NAME).id("device_name").label(SynaxisUiText.text("common.field.name"))
                .labelTooltipKey("common.field.device_name.label_tooltip")
                .valueTooltipKey("common.field.device_name.value_tooltip").command(SET_NAME);
        ui.group("assembly", Component.translatable("mount.modernarsenal.ui.assembly"));
        ui.action("toggle_assembly").label(Component.translatable("mount.modernarsenal.ui.toggle_assembly"))
                .valueTooltip(Component.translatable("mount.modernarsenal.ui.toggle_assembly.tooltip")).command(TOGGLE_ASSEMBLY);
        fields(ui, "drives", "limits");
        ui.page("control", SynaxisUiText.text("common.page.control")).group("control", SynaxisUiText.text("common.page.control"));
        for (int i = full ? 0 : 1; i < AXES.length; i++) {
            String axis = AXES[i], lang = "mount.modernarsenal.ui." + axis;
            ui.toggle(ANGLE_MODE.get(i)).id(axis + "_angle_mode").label(Component.translatable(lang + "_angle_mode"))
                    .valueTooltip(Component.translatable("mount.modernarsenal.ui.angle_mode.tooltip")).command(SET_ANGLE_MODE.get(i));
            ui.number(TARGET.get(i)).id(axis + "_target").label(Component.translatable(lang + "_target"))
                    .valueTooltip(Component.translatable("mount.modernarsenal.ui.target.tooltip")).range(-MAX_TARGET, MAX_TARGET).format("%.1f").command(SET_TARGET.get(i));
            ui.toggle(LOCK.get(i)).id(axis + "_lock").label(Component.translatable(lang + "_lock"))
                    .valueTooltip(Component.translatable("mount.modernarsenal.ui.lock.tooltip")).command(SET_LOCK.get(i));
            ui.readonly(ANGLE.get(i)).id(axis + "_angle").label(Component.translatable(lang + "_angle"));
            ui.readonly(SPEED.get(i)).id(axis + "_speed").label(Component.translatable(lang + "_speed"));
        }
        page(ui, "axes", Component.translatable("mount.modernarsenal.ui.axes"));
        page(ui, "weapon", partTitle(Slot.WEAPON));
        page(ui, "optics", partTitle(Slot.OPTICS));
    }

    private void page(UiSchema.Builder ui, String group, Component title) {
        ui.page(group, title);
        fields(ui, group);
    }

    private void fields(UiSchema.Builder ui, String... groups) {
        for (String group : groups) {
            ui.group(group, Component.translatable("mount.modernarsenal.ui." + group));
            for (Setting s : Setting.values()) {
                if (!s.group.equals(group) || s.fullOnly && !full) continue;
                ui.number(s.key).id(s.id).label(Component.translatable(s.lang())).valueTooltip(Component.translatable(s.lang() + ".tooltip"))
                        .range(s.min, s.max).format(s.unit.isEmpty() ? "%.2f" : "%.0f").unit(s.unit).command(s.set);
            }
        }
    }

    private Component partTitle(Slot slot) {
        BlockPos at = part(slot);
        if (slot == Slot.WEAPON && front != null) {
            return Component.translatable("mount.modernarsenal.ui.weapon_page", Component.translatable("mount.modernarsenal.ui.cannon"));
        }
        BlockEntity be = at == null || level() == null ? null : level().getBlockEntity(at);
        return Component.translatable("mount.modernarsenal.ui." + slot.name().toLowerCase(Locale.ROOT) + "_page",
                MountPart.of(be).isPresent() ? be.getBlockState().getBlock().getName() : Component.translatable("mount.modernarsenal.ui.none"));
    }

    /** Built anew for each screen: its titles name what is attached. */
    public UiSchema ui() {
        UiSchema.Builder ui = UiSchema.builder();
        defineUi(ui);
        return ui.build();
    }

    // --- lifecycle ---

    public void remove() {
        Map<BlockPos, Seat> before = seats;
        seats = Map.of();
        before.values().forEach(this::letGo);
        support.clearRuntimeLinksAndSessions();
        registration.remove(level());
        if (level() != null) CHANNELS.getOrDefault(level(), Map.of()).values().remove(this);
        port = null;
    }

    /** What stays with the mount taken as an item: links and turns belong to its place. */
    public CompoundTag writeSettings() {
        CompoundTag tag = new CompoundTag();
        tag.putString("name", name);
        for (Setting s : Setting.values()) tag.putDouble(s.id, setting(s));
        for (int i = 0; i < AXES.length; i++) tag.putBoolean(AXES[i] + "SpeedMode", speedMode[i]);
        return tag;
    }

    public CompoundTag write() {
        CompoundTag tag = writeSettings();
        tag.putBoolean("assembled", assembled);
        if (front != null) tag.putString("front", front.getName());
        tag.putBoolean("reassemble", reassemble);
        tag.putInt("firePower", firePower);
        attached.forEach((slot, at) -> tag.putLong(slot.name(), at.asLong()));
        tag.putFloat("yaw", yaw);
        tag.putFloat("pitch", pitch);
        tag.putFloat("targetYaw", targetYaw);
        tag.putFloat("targetPitch", targetPitch);
        for (int i = 0; i < AXES.length; i++) {
            tag.putFloat(AXES[i] + "Speed", speedTarget[i]);
            tag.putBoolean(AXES[i] + "Locked", locked[i]);
            tag.putFloat(AXES[i] + "LockedAt", lockedAt[i]);
        }
        return tag;
    }

    public void read(CompoundTag tag) {
        if (tag.isEmpty()) return;
        name = tag.getString("name");
        for (Setting s : Setting.values()) if (tag.contains(s.id)) settings[s.ordinal()] = Mth.clamp(tag.getDouble(s.id), s.min, s.max);
        if (tag.contains("yaw_limit")) {
            // before 0.16 one limit stood for both sides
            put(Setting.YAW_MIN, -tag.getDouble("yaw_limit"));
            put(Setting.YAW_MAX, tag.getDouble("yaw_limit"));
        }
        if (tag.contains("yaw_axis_right")) {
            // before 0.18 only the axis moved, never the build
            Vector3f axis = new Vector3f((float) tag.getDouble("yaw_axis_right"), 0, (float) -tag.getDouble("yaw_axis_ahead"));
            put(axis, Setting.SELF_X, Setting.SELF_Y, Setting.SELF_Z);
            put(axis, Setting.COMPANION_X, Setting.COMPANION_Y, Setting.COMPANION_Z);
        }
        for (int i = 0; i < AXES.length; i++) {
            speedMode[i] = tag.getBoolean(AXES[i] + "SpeedMode");
            speedTarget[i] = tag.getFloat(AXES[i] + "Speed");
            locked[i] = tag.getBoolean(AXES[i] + "Locked");
            lockedAt[i] = tag.getFloat(AXES[i] + "LockedAt");
        }
        assembled = tag.getBoolean("assembled");
        front = Direction.byName(tag.getString("front"));
        reassemble = tag.getBoolean("reassemble");
        firePower = tag.getInt("firePower");
        attached.clear();
        for (Slot slot : Slot.values()) if (tag.contains(slot.name())) attached.put(slot, BlockPos.of(tag.getLong(slot.name())));
        targetYaw = sentYaw = tag.getFloat("targetYaw");
        targetPitch = sentPitch = tag.getFloat("targetPitch");
        // a client turns by itself after the first time, the target brings both sides together
        if (!placed) {
            yaw = prevYaw = tag.getFloat("yaw");
            pitch = prevPitch = tag.getFloat("pitch");
        }
        placed = true;
    }
}
