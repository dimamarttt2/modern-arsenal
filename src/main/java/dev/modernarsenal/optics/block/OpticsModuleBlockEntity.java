package dev.modernarsenal.optics.block;

import java.util.HashMap;
import net.minecraft.network.codec.ByteBufCodecs;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue;
import dev.modernarsenal.weapons.block.GunBus;
import com.verr1.synaxis.foundation.cimulink.core.component.ComponentSchema;
import com.verr1.synaxis.foundation.cimulink.core.component.ComponentTypeId;
import com.verr1.synaxis.foundation.cimulink.core.signal.PortDef;
import com.verr1.synaxis.foundation.cimulink.game.endpoint.EndpointId;
import com.verr1.synaxis.foundation.command.CommandKey;
import com.verr1.synaxis.foundation.controllerwire.ControllerSignalSource;
import com.verr1.synaxis.foundation.command.CommandRegistry;
import com.verr1.synaxis.foundation.state.StateKey;
import com.verr1.synaxis.foundation.state.StateSchema;
import com.verr1.synaxis.foundation.state.SyncApplyMode;
import com.verr1.synaxis.foundation.state.SyncTarget;
import com.verr1.synaxis.foundation.ui.OptionSet;
import com.verr1.synaxis.foundation.ui.SynaxisUiText;
import com.verr1.synaxis.foundation.ui.UiSchema;
import com.verr1.synaxis.foundation.ui.Unit;
import net.minecraft.network.codec.StreamCodec;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.mount.Mount;
import dev.modernarsenal.mount.Seat;
import dev.modernarsenal.offset.OffsetBlockEntity;
import dev.modernarsenal.optics.GazeMode;
import dev.modernarsenal.optics.OpticsRegistries;
import dev.modernarsenal.optics.SightReticle;
import dev.modernarsenal.optics.SightSystem;
import dev.modernarsenal.optics.SightView;
import dev.modernarsenal.optics.ThermalPalette;
import com.verr1.synaxis.foundation.input.ControlChairButton;
import dev.modernarsenal.optics.bus.ChairMask;
import dev.modernarsenal.weapons.CoaxFire;
import dev.modernarsenal.weapons.block.Gun;
import dev.modernarsenal.weapons.block.GunHost;
import dev.modernarsenal.optics.bus.GazeInputPort;
import dev.modernarsenal.optics.bus.GazeWire;
import dev.modernarsenal.optics.bus.PortRegistration;
import com.verr1.synaxis.content.blocks.motor.AbstractDynamicMotorBlockEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import dev.modernarsenal.optics.TurretDrive;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import dev.modernarsenal.optics.net.LoaderPacket;
import dev.modernarsenal.optics.net.ManagerPacket;
import net.minecraft.util.StringUtil;
import net.minecraft.nbt.ListTag;
import java.util.stream.Stream;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import dev.modernarsenal.optics.ballistics.Ballistics;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import dev.modernarsenal.weapons.atgm.launcher.AtgmLauncherBlockEntity;
import dev.modernarsenal.optics.ballistics.GunLayer;
import dev.modernarsenal.optics.ballistics.Shot;
import dev.modernarsenal.optics.fcs.Guidance;
import dev.modernarsenal.optics.laser.LaserReceiverBlockEntity;
import dev.modernarsenal.optics.laser.Lasers;
import dev.modernarsenal.optics.loader.LoaderArm;
import dev.modernarsenal.optics.loader.LoaderQueue;
import net.minecraft.world.item.ItemStack;
import dev.modernarsenal.optics.GunLimits;
import dev.modernarsenal.optics.loader.LoaderView;
import dev.modernarsenal.optics.loader.Loaders;
import dev.modernarsenal.optics.loader.RoundOrder;
import dev.modernarsenal.optics.loader.WeaponsView;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.IntStream;

/**
 * The optics module: a small lens; the camera sits at its front, so moving the module moves the view.
 * It holds its own settings (sensitivity, turn rates, zoom, gaze group; sneak + right-click) and puts the operator's
 * controls (control chair bindings) on the Synaxis bus under its own device name while someone looks through it.
 * The same controls go out on Synaxis controller wires with the chair's channels.
 * Controls listed in {@code chair_ignore} are taken from the operator's control chair meanwhile.
 * The sight it is linked to keeps only the links to the bearings.
 */
public class OpticsModuleBlockEntity extends OffsetBlockEntity implements ControllerSignalSource {

    public static final double MIN_SENSITIVITY = 0.05;
    public static final double MAX_SENSITIVITY = 5.0;
    public static final double DEFAULT_YAW_RATE = 90.0;
    public static final double DEFAULT_PITCH_RATE = 45.0;
    public static final double MIN_RATE = 1.0;
    public static final double MAX_RATE = 360.0;
    /** Gaze group 0 is the module's own gaze; modules of one sight with the same group share one. */
    public static final int MAX_GAZE_GROUP = 20;
    /** The client is told of a laser source's way in steps of this, radians. */
    private static final float ALERT_STEP = (float) Math.toRadians(0.5);
    private static final int BEAM_INTERVAL = 10;
    public static final double MAX_ZOOM_TIME = 2.0;
    public static final double DEFAULT_ZOOM_TIME = 0.15;
    /** Detector rows of the thermal picture over the screen height: its pixels; the most is a pixel per pixel. */
    public static final double MIN_THERMAL_ROWS = 60;
    public static final double MAX_THERMAL_ROWS = 1080;
    public static final double DEFAULT_THERMAL_ROWS = 320;
    public static final double MAX_THERMAL_NOISE = 1;

    private static final double AIM_DEADZONE = Math.toRadians(0.1);
    private static final int COAX_CHECK_INTERVAL = 20;
    /** How often the loading arms are looked over, ticks. */
    private static final int LOADER_INTERVAL = 5;
    private static final double AIM_RAMP = Math.toRadians(2.0);

    /** From the lens centre to its front face, in blocks. */
    private static final double FRONT = 3 / 16.0;

    /** Pitch of the commander's optics head from its facing, degrees; it turns all round in yaw. */
    private static final float MIN_HEAD_PITCH = -20;
    private static final float MAX_HEAD_PITCH = 60;
    /** The head's aim is sent to clients when it moved this far, degrees. */
    private static final float HEAD_SYNC = 0.2F;
    /** A synced head angle this far from the client's own is taken as is instead of being turned to. */
    private static final float HEAD_SNAP = 15;

    /** On the client, the world gaze of its own player when looking through this module; null otherwise. */
    public static Function<OpticsModuleBlockEntity, Vector3f> localGaze = module -> null;

    private static final StateKey<Double> SENSITIVITY = doubleKey("sensitivity", 1.0);
    private static final StateKey<Double> YAW_RATE = doubleKey("yaw_rate", DEFAULT_YAW_RATE);
    private static final StateKey<Double> PITCH_RATE = doubleKey("pitch_rate", DEFAULT_PITCH_RATE);
    /** Off: the station turns nothing, it only puts its aim out to the bus and CC for scripts that turn the bearings. */
    private static final StateKey<Boolean> DRIVE = StateKey.bool(ModernArsenal.id("optics_module/drive"), true);
    private static final StateKey<Boolean> AUTOALIGN = StateKey.bool(ModernArsenal.id("optics_module/autoalign"), true);
    private static final StateKey<Integer> GAZE_GROUP = StateKey.integer(ModernArsenal.id("optics_module/gaze_group"), 0);
    private static final StateKey<Integer> THERMAL_PALETTE = StateKey.integer(ModernArsenal.id("optics_module/thermal_palette"), 0);
    private static final StateKey<Integer> RETICLE = StateKey.integer(ModernArsenal.id("optics_module/reticle"), 0);
    private static final StateKey<Integer> THERMAL_RETICLE = StateKey.integer(ModernArsenal.id("optics_module/thermal_reticle"), 0);
    private static final StateKey<String> CUSTOM_SIGHT = StateKey.string(ModernArsenal.id("optics_module/custom_sight"), "");
    private static final StateKey<String> CUSTOM_THERMAL_SIGHT = StateKey.string(ModernArsenal.id("optics_module/custom_thermal_sight"), "");
    private static final int MAX_LINK = 512;
    private static final StateKey<Integer> SIGHT_VIEW = StateKey.integer(ModernArsenal.id("optics_module/sight_view"), 0);
    private static final StateKey<Integer> GAZE_MODE = StateKey.integer(ModernArsenal.id("optics_module/gaze_mode"),
            GazeMode.WORLD.ordinal());
    private static final StateKey<Double> ZOOM_TIME = doubleKey("zoom_time", DEFAULT_ZOOM_TIME);
    private static final StateKey<Double> THERMAL_ROWS = doubleKey("thermal_rows", DEFAULT_THERMAL_ROWS);
    private static final StateKey<Double> THERMAL_NOISE = doubleKey("thermal_noise", 0.0);
    /** Cannons of a station that may have their own coaxial-gun button. */
    public static final int MAX_CANNONS = 16;
    /** Weapons the sight lists and works the ballistics out for: the linked cannons, then the machine guns; keys 1..9, 0. */
    public static final int MAX_WEAPONS = 24;
    /** How near to a monitor's target a machine gun has to point to fire, degrees. */
    private static final float GUN_ON_TARGET = 2;
    /** Longest pause between the guns of a battery firing in turn, ticks. */
    private static final int MAX_INTERVAL = 100;
    public static final int MAX_NAME = 24;
    /** The other cannons of the channel lay on the chosen one's point and fire together, see {@link Battery}. */
    private static final StateKey<Boolean> BATTERY = StateKey.bool(ModernArsenal.id("optics_module/battery"), false);
    private static final StateKey<Integer> BATTERY_BUTTON = StateKey.integer(ModernArsenal.id("optics_module/battery_button"), -1);
    private static final StateKey<Integer> BATTERY_INTERVAL = StateKey.integer(ModernArsenal.id("optics_module/battery_interval"), 0);
    /** Per cannon, whether it takes part in the battery. */
    private static final List<StateKey<Boolean>> BATTERY_GUNS = IntStream.range(0, MAX_CANNONS)
            .mapToObj(i -> StateKey.bool(ModernArsenal.id("optics_module/battery_gun_" + i), true)).toList();
    private static final CommandKey<Unit> OPEN_MANAGER = CommandKey.of(ModernArsenal.id("optics_module/manager"), StreamCodec.unit(Unit.INSTANCE));
    /** Per cannon, the button b0..b31 that fires the machine guns on it; -1 is none. */
    private static final List<StateKey<Integer>> COAX_BUTTONS = IntStream.range(0, MAX_CANNONS)
            .mapToObj(i -> StateKey.integer(ModernArsenal.id("optics_module/coax_button_" + i), -1)).toList();
    /** Button that fires the machine guns linked to the station (laid from this sight); -1 is none. */
    private static final StateKey<Integer> MG_BUTTON = StateKey.integer(ModernArsenal.id("optics_module/mg_button"), -1);
    /** Button b0..b31 of the laser rangefinder: press to range, hold to reset; -1 is none. */
    private static final StateKey<Integer> LASE_BUTTON = StateKey.integer(ModernArsenal.id("optics_module/lase_button"), -1);
    private static final StateKey<String> CHAIR_IGNORE = StateKey.string(ModernArsenal.id("optics_module/chair_ignore"), "");
    private static final StateKey<String> SIGHT = StateKey.string(ModernArsenal.id("optics_module/sight"), "");
    private static final StateKey<String> TURRET = StateKey.string(ModernArsenal.id("optics_module/turret"), "");
    private static final StateKey<String> GUN = StateKey.string(ModernArsenal.id("optics_module/gun"), "");
    private static final CommandKey<Double> SET_SENSITIVITY = command("sensitivity", SENSITIVITY);
    private static final CommandKey<Double> SET_YAW_RATE = command("yaw_rate", YAW_RATE);
    private static final CommandKey<Double> SET_PITCH_RATE = command("pitch_rate", PITCH_RATE);
    private static final CommandKey<Boolean> SET_DRIVE = command("drive", DRIVE);
    private static final CommandKey<Boolean> SET_BATTERY = command("battery", BATTERY);
    private static final CommandKey<Integer> SET_BATTERY_BUTTON = command("battery_button", BATTERY_BUTTON);
    private static final CommandKey<Integer> SET_BATTERY_INTERVAL = command("battery_interval", BATTERY_INTERVAL);
    private static final List<CommandKey<Boolean>> SET_BATTERY_GUNS = IntStream.range(0, MAX_CANNONS)
            .mapToObj(i -> command("battery_gun_" + i, BATTERY_GUNS.get(i))).toList();
    private static final CommandKey<Boolean> SET_AUTOALIGN = command("autoalign", AUTOALIGN);
    private static final CommandKey<Integer> SET_GAZE_GROUP = command("gaze_group", GAZE_GROUP);
    private static final CommandKey<Integer> SET_THERMAL_PALETTE = command("thermal_palette", THERMAL_PALETTE);
    private static final CommandKey<Integer> SET_RETICLE = command("reticle", RETICLE);
    private static final CommandKey<Integer> SET_THERMAL_RETICLE = command("thermal_reticle", THERMAL_RETICLE);
    private static final CommandKey<String> SET_CUSTOM_SIGHT = command("custom_sight", CUSTOM_SIGHT);
    private static final CommandKey<String> SET_CUSTOM_THERMAL_SIGHT = command("custom_thermal_sight", CUSTOM_THERMAL_SIGHT);
    private static final CommandKey<Integer> SET_SIGHT_VIEW = command("sight_view", SIGHT_VIEW);
    private static final CommandKey<Integer> SET_GAZE_MODE = command("gaze_mode", GAZE_MODE);
    private static final CommandKey<Double> SET_ZOOM_TIME = command("zoom_time", ZOOM_TIME);
    private static final CommandKey<Double> SET_THERMAL_ROWS = command("thermal_rows", THERMAL_ROWS);
    private static final CommandKey<Double> SET_THERMAL_NOISE = command("thermal_noise", THERMAL_NOISE);
    private static final CommandKey<String> SET_CHAIR_IGNORE = command("chair_ignore", CHAIR_IGNORE);
    private static final List<CommandKey<Integer>> SET_COAX_BUTTONS = IntStream.range(0, MAX_CANNONS)
            .mapToObj(i -> command("coax_button_" + i, COAX_BUTTONS.get(i))).toList();
    private static final CommandKey<Integer> SET_MG_BUTTON = command("mg_button", MG_BUTTON);
    private static final CommandKey<Integer> SET_LASE_BUTTON = command("lase_button", LASE_BUTTON);

    private static final ComponentTypeId PORT_TYPE = ComponentTypeId.of("modernarsenal:plant/optics_module");
    private static final ComponentSchema PORT_SCHEMA = ComponentSchema.of(List.of(), Port.outputs());
    private static final ComponentSchema STATION_SCHEMA = ComponentSchema.of(GunBus.inputs(), Port.stationOutputs());

    private static StateKey<Double> doubleKey(String name, double fallback) {
        return StateKey.doubleKey(ModernArsenal.id("optics_module/" + name), fallback);
    }

    private static <T> CommandKey<T> command(String name, StateKey<T> key) {
        return CommandKey.fromState(ModernArsenal.id("optics_module/set_" + name), key);
    }

    private String opticsType = "ussr";
    private double sensitivity = 1.0;
    private double yawRate = DEFAULT_YAW_RATE;
    private double pitchRate = DEFAULT_PITCH_RATE;
    private boolean drive = true;
    private int gazeGroup;
    /** The {@link SightSystem}s switched away from their defaults, as bits. */
    private int switched;

    /**
     * A laser on the vehicle: the way to its source in the world, whether a missile rides it, the threat's number, and
     * whether the turret is to turn onto it.
     */
    public record Alert(Vector3f direction, boolean missile, int id, boolean align) {}

    /** Not saved; the client has it for the warning in the sight. */
    private Alert alert;
    /** Numbers a script writes for the sight's {@code sensor('name')}. */
    private final Map<String, Float> sensors = new HashMap<>();
    private static final int MAX_SENSORS = 32;
    private static final CommandKey<String> SET_SENSOR =
            CommandKey.of(ModernArsenal.id("optics_module/sensor"), ByteBufCodecs.STRING_UTF8.cast());
    /** Where the guidance beam goes this tick, null without one. */
    private Vec3 beam;
    private ThermalPalette thermalPalette = ThermalPalette.WHITE_HOT;
    private SightReticle reticle = SightReticle.SOSNA_U_THERMAL;
    /** A module with both channels draws its own reticle in the thermal picture. */
    private SightReticle thermalReticle = SightReticle.SOSNA_U_THERMAL;
    private String customSight = "";
    private String customThermalSight = "";
    private SightView sightView = SightView.IMPACT;
    private GazeMode gazeMode = GazeMode.WORLD;
    /** The body's orientation at the last tick and its turn since, as seen from the block space. */
    private final Quaternionf prevBody = new Quaternionf();
    private final Quaternionf bodyTurn = new Quaternionf();
    private boolean bodySeen;
    private double zoomTime = DEFAULT_ZOOM_TIME;
    private double thermalRows = DEFAULT_THERMAL_ROWS;
    private double thermalNoise;
    private Set<String> chairIgnore = Set.of();
    private final int[] coaxButtons = filled(-1);
    private final String[] weaponNames = named();
    private String title = "";
    /** Missiles loaded in each weapon that is an ATGM launcher, -1 for any other, synced for the sight. */
    private int[] launcherRounds = new int[0];
    private final LoaderQueue loaderQueue = new LoaderQueue();
    /** Per weapon, in the order of {@link #weapons}. */
    private final RoundOrder[] roundOrders = Stream.generate(RoundOrder::new).limit(MAX_WEAPONS).toArray(RoundOrder[]::new);
    /** The weapon {@link #roundChoice} is for. */
    private int roundWeapon;
    /** The channel's loading arms as last synced, and what the sight draws of them. */
    private CompoundTag loader = new CompoundTag();
    private LoaderView loaderView = LoaderView.NONE;
    private static final int LIMITS_INTERVAL = 10;
    private GunLimits limits = GunLimits.NONE;
    /** Until when someone follows the loading without looking through the sight, game time. */
    private long loaderWatched;
    /** The rounds behind the digits as the sight last showed them. */
    private List<ItemStack> roundChoice = List.of();
    /** The linked cannon the fire control lays and ranges for, by link order; C in the sight steps through them. */
    private int weapon;
    /** How many cannons the station has, as the server sees them: the client draws the list from it. */
    private int cannonCount;
    private boolean weaponNextWas;
    private int mgButton = -1;
    private boolean battery;
    private int batteryButton = -1, batteryInterval;
    /** Bit i: the station's i-th linked cannon is left out of the battery. */
    private int batterySkip;
    private final Battery guns = new Battery(this);
    /** What the machine guns that turn by themselves wait for while a monitor gives the order. */
    private final Map<BlockPos, Readiness> gunStates = new HashMap<>();
    private boolean safe;
    private final Trigger trigger = new Trigger(this);
    /** Bit i: the station's cannon i carries machine guns. Worked out on the server, synced for the settings screen. */
    private int coaxCannons;
    private int laseButton = -1;
    // head of the commander's optics, degrees from the facing
    private float headYaw;
    private float headPitch;
    private float prevHeadYaw;
    private float prevHeadPitch;
    private float headTargetYaw;
    private float headTargetPitch;
    private float syncedYaw;
    private float syncedPitch;
    /** The sight this module is a station of; set by the sight when it links or unlinks the module. */
    private BlockPos sight;

    private final PortRegistration port = new PortRegistration();
    private final FireControl fireControl = new FireControl(this);
    /** A world direction from the bus to hold the barrel along (manual laying), or null. */
    private volatile Vector3f busDirection;

    public OpticsModuleBlockEntity(BlockPos pos, BlockState state) {
        this(OpticsRegistries.OPTICS_MODULE_BE.get(), pos, state);
    }

    protected OpticsModuleBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    /** The machine gun this module is built into (a weapon station's), none for an optics block. */
    public Optional<Gun> ownGun() {
        return Optional.empty();
    }

    /** Whether the head turns by itself toward the gaze; a weapon station's sight turns with its gun instead. */
    protected boolean turnsHead() {
        return panoramic();
    }

    @Override
    protected String defaultDeviceName() {
        return "Optics";
    }

    /** The viewpoint's shift from the lens in 1/16, along the body's axes, as the adjuster left it. */
    private int eyeX;
    private int eyeY;
    private int eyeZ;

    /** Never farther from the block than the channel itself could be put. */
    public int[] eyeShift() {
        return new int[]{within(offsetX(), eyeX), within(offsetY(), eyeY), within(offsetZ(), eyeZ)};
    }

    private static int within(int offset, int shift) {
        return Mth.clamp(offset + shift, -MAX_OFFSET, MAX_OFFSET) - offset;
    }

    public void setEyeShift(int x, int y, int z) {
        eyeX = within(offsetX(), x);
        eyeY = within(offsetY(), y);
        eyeZ = within(offsetZ(), z);
        setChanged();
        if (level != null && !level.isClientSide) sendData();
    }

    public Vec3 eyeLocal() {
        return eyeLocal(1);
    }

    /** Camera point in the body's block space: the front of the lens, or as far from it as the adjuster shifted it. */
    public Vec3 eyeLocal(float partialTick) {
        return eyeLocal(eyeShift(), partialTick);
    }

    public Vec3 eyeInWorld() {
        SubLevel body = Sable.HELPER.getContaining(level, worldPosition);
        return body == null ? eyeLocal() : body.logicalPose().transformPosition(eyeLocal());
    }

    public Vec3 lookInWorld() {
        SubLevel body = Sable.HELPER.getContaining(level, worldPosition);
        Vec3 look = new Vec3(forwardLocal());
        return body == null ? look : body.logicalPose().transformNormal(look);
    }

    /** The camera point with another shift, as the adjuster previews it. */
    public Vec3 eyeLocal(int[] shift, float partialTick) {
        Vector3f forward = view(partialTick).transform(new Vector3f(0, 0, -1));
        Vec3 offset = carried(restOffset().add(shift[0] / 16.0, shift[1] / 16.0, shift[2] / 16.0), partialTick);
        return Vec3.atCenterOf(worldPosition).add(offset).add(forward.x * FRONT, forward.y * FRONT, forward.z * FRONT);
    }

    /**
     * The commander's or a weapon station's optics: its head turns all round and up and down by itself, at the
     * station's rates.
     */
    public boolean panoramic() {
        return crew() != Crew.GUNNER;
    }

    /** Whose place in the vehicle this module is; each has its own gaze groups. */
    public Crew crew() {
        BlockState state = getBlockState();
        return state.is(OpticsRegistries.COMMANDER_OPTICS.get()) || state.is(OpticsRegistries.COMMANDER_THERMAL.get())
                || state.is(OpticsRegistries.COMMANDER_DUAL.get()) ? Crew.COMMANDER : Crew.GUNNER;
    }

    public enum Crew { GUNNER, COMMANDER, STATION }

    /**
     * Where the lens looks in the body's block space, as a camera rotation (looks along -Z): the facing, turned by
     * the head of the commander's optics.
     */
    public Quaternionf view(float partialTick) {
        return panoramic() ? view(prevHeadYaw + Mth.wrapDegrees(headYaw - prevHeadYaw) * partialTick,
                Mth.lerp(partialTick, prevHeadPitch, headPitch), partialTick) : view(0, 0, partialTick);
    }

    /** The view with the head at these angles from the facing, degrees. */
    public Quaternionf view(float yaw, float pitch, float partialTick) {
        return turn(partialTick).rotateYXZ((float) Math.toRadians(180 - facing().toYRot() - yaw),
                (float) Math.toRadians(pitch), 0);
    }

    /** The direction the lens looks, in the body's block space. */
    public Vector3f forwardLocal() {
        return view(1).transform(new Vector3f(0, 0, -1));
    }

    /** Head angles from the facing toward a world direction: yaw all round, pitch within the head's limits. */
    protected float[] headAngles(Vector3f world) {
        Vector3f d = new Vector3f(world).normalize();
        SubLevel body = Sable.HELPER.getContaining(level, worldPosition);
        if (body != null) new Quaternionf(body.logicalPose().orientation()).conjugate().transform(d);
        float[] angles = localAngles(d);
        return new float[]{angles[0], Mth.clamp(angles[1], MIN_HEAD_PITCH, MAX_HEAD_PITCH)};
    }

    /** Yaw from the facing and pitch, degrees, of a direction in the block space. */
    private float[] localAngles(Vector3f direction) {
        return ownAngles(turn().conjugate().transform(new Vector3f(direction)));
    }

    /** As {@link #localAngles}, of a direction in the module's own space. */
    private float[] ownAngles(Vector3f d) {
        float turn = (float) Math.toDegrees(Math.atan2(-d.x, -d.z));
        float pitch = (float) Math.toDegrees(Math.asin(Mth.clamp(d.y, -1, 1)));
        return new float[]{Mth.wrapDegrees(180 - turn - facing().toYRot()), pitch};
    }

    /**
     * The stabilizer: how far the angles of a direction held still in the world moved over the last tick as the
     * body (and the mount carrying the module) turned, {yaw, pitch} degrees. Zero unless the module is stabilized.
     */
    protected float[] stabilization(float yaw, float pitch) {
        if (gazeMode != GazeMode.STABILIZED) return new float[2];
        double turn = Math.toRadians(180 - yaw - facing().toYRot());
        double up = Math.toRadians(pitch);
        Vector3f held = new Vector3f((float) (-Math.sin(turn) * Math.cos(up)), (float) Math.sin(up),
                (float) (-Math.cos(turn) * Math.cos(up)));
        float[] now = ownAngles(bodyTurn.transform(held));
        return new float[]{Mth.wrapDegrees(now[0] - yaw), now[1] - pitch};
    }

    /** Takes the turn since the last tick of the body and of what carries the module on it; first thing in the tick. */
    private void trackBody() {
        SubLevel body = Sable.HELPER.getContaining(level, worldPosition);
        Quaternionf now = body == null ? new Quaternionf() : new Quaternionf(body.logicalPose().orientation());
        now.mul(turn());
        if (bodySeen) bodyTurn.set(now).conjugate().mul(prevBody);
        else bodyTurn.identity();
        prevBody.set(now);
        bodySeen = true;
    }

    /** The head follows the gaze at the station's rates; its own player's client turns it from its own gaze. */
    private void turnHead() {
        prevHeadYaw = headYaw;
        prevHeadPitch = headPitch;
        Vector3f gaze = level.isClientSide ? localGaze.apply(this) : gaze().map(g -> new Vector3f(g.direction())).orElse(null);
        if (gaze != null) {
            float[] hold = stabilization(headYaw, headPitch);
            headYaw = Mth.wrapDegrees(headYaw + hold[0]);
            headPitch = Mth.clamp(headPitch + hold[1], MIN_HEAD_PITCH, MAX_HEAD_PITCH);
            float[] angles = headAngles(gaze);
            headTargetYaw = angles[0];
            headTargetPitch = angles[1];
        }
        float yawStep = (float) yawRate / 20F;
        float yawLeft = Mth.wrapDegrees(headTargetYaw - headYaw);
        headYaw = Math.abs(yawLeft) <= yawStep ? headTargetYaw : Mth.wrapDegrees(headYaw + Math.signum(yawLeft) * yawStep);
        float pitchStep = (float) pitchRate / 20F;
        float pitchLeft = headTargetPitch - headPitch;
        headPitch = Math.abs(pitchLeft) <= pitchStep ? headTargetPitch : headPitch + Math.signum(pitchLeft) * pitchStep;
        if (!level.isClientSide && (Math.abs(Mth.wrapDegrees(headTargetYaw - syncedYaw)) > HEAD_SYNC
                || Math.abs(headTargetPitch - syncedPitch) > HEAD_SYNC) && level.getGameTime() % 2 == 0) {
            syncedYaw = headTargetYaw;
            syncedPitch = headTargetPitch;
            setChanged();
            sendData();
        }
    }

    @Override
    public void tick() {
        if (level != null) trackBody();
        super.tick();
        if (level != null && turnsHead()) turnHead();
    }

    public String opticsType() {
        return opticsType;
    }

    public double sensitivity() {
        return sensitivity;
    }

    /** Constant turn speed of the turret or gun bearing, degrees per second. */
    public double rate(LinkType type) {
        return type == LinkType.TURRET_BEARING ? yawRate : pitchRate;
    }

    /** Whether the station turns its bearings itself; otherwise it only reports the aim. */
    public boolean drives() {
        return drive;
    }

    /** The thermal imager: a module of its own whose picture is always the thermal one. */
    public boolean thermalOnly() {
        return getBlockState().is(OpticsRegistries.THERMAL_MODULE.get()) || getBlockState().is(OpticsRegistries.COMMANDER_THERMAL.get());
    }

    /** A module with both channels, day and thermal, switched in the sight. */
    public boolean dual() {
        return getBlockState().is(OpticsRegistries.DUAL_MODULE.get()) || getBlockState().is(OpticsRegistries.COMMANDER_DUAL.get());
    }

    public boolean hasThermal() {
        return thermalOnly() || dual();
    }

    /**
     * Whether the two modules look together: the same gaze group of the same crew place (each place has its own
     * groups, group 1 of a commander is not group 1 of a gunner).
     */
    public boolean sameGroup(OpticsModuleBlockEntity other) {
        return gazeGroup > 0 && other.gazeGroup == gazeGroup && other.crew() == crew();
    }

    /** Whether a system is switched on in this channel. */
    public boolean system(SightSystem system) {
        return system.on(switched);
    }

    private void switchSystem(SightSystem system, boolean on) {
        if (system(system) == on) return;
        switched ^= 1 << system.ordinal();
        changed();
    }

    /** Switches a system of this channel and of those that look together with it. Server only. */
    public void switchGroup(SightSystem system, boolean on) {
        switchSystem(system, on);
        sightEntity().ifPresent(s -> s.stations().forEach(other -> other.settings(level)
                .filter(this::sameGroup).ifPresent(m -> m.switchSystem(system, on))));
    }

    public Map<String, Float> sensors() {
        return sensors;
    }

    /** NaN forgets the name. */
    public void sensor(String name, double value) {
        if (name.isEmpty() || name.length() > 32) return;
        boolean changed;
        if (Double.isNaN(value)) changed = sensors.remove(name) != null;
        else if (sensors.size() >= MAX_SENSORS && !sensors.containsKey(name)) return;
        else changed = !Objects.equals(sensors.put(name, (float) value), (float) value);
        if (changed) fireControlChanged();
    }

    /** The laser on the vehicle now, null without one. */
    public Alert alert() {
        return alert;
    }

    /**
     * What the station's receivers see this tick. The turret is left alone while the channel holds a lock or guides
     * its own missile.
     */
    void alert(ServerLevel level, LaserReceiverBlockEntity.Contact contact) {
        Alert next = null;
        if (contact != null) {
            Vector3f way = contact.source().subtract(fireControl.eye(level)).normalize().toVector3f();
            boolean align = drive && system(SightSystem.AUTOALIGN) && fireControl.lockedAt(level) == null
                    && !Guidance.inFlight(level, worldPosition);
            boolean still = alert != null && alert.id() == contact.id() && alert.direction().angle(way) < ALERT_STEP;
            next = new Alert(still ? alert.direction() : way, contact.kind() == Lasers.Kind.MISSILE, contact.id(), align);
        }
        if (Objects.equals(next, alert)) return;
        alert = next;
        fireControlChanged();
    }

    public void setDrives(boolean drives) {
        drive = drives;
        changed();
    }

    public ThermalPalette thermalPalette() {
        return thermalPalette;
    }

    public int gazeGroup() {
        return gazeGroup;
    }

    /** The link of the custom sight for the picture shown now. */
    public String customSight(boolean thermal) {
        return dual() && thermal ? customThermalSight : customSight;
    }

    /** The reticle for the picture shown now: a module with both channels has one for each. */
    public SightReticle reticle(boolean thermal) {
        return dual() && thermal ? thermalReticle : reticle;
    }

    /** A panoramic head has no gun to show: it always looks along its head. */
    public GazeMode gazeMode() {
        return gazeMode;
    }

    public SightView sightView() {
        return panoramic() ? SightView.FIXED : sightView;
    }

    /** Time constant of the switch between magnifications, seconds; 0 is instant. */
    public double zoomTime() {
        return zoomTime;
    }

    /** Rows of the thermal picture's pixels over the screen height. */
    public double thermalRows() {
        return thermalRows;
    }

    /** Strength of the sensor's noise in the thermal picture, 0 (clean) to 1 (a worn early imager's grain). */
    public double thermalNoise() {
        return thermalNoise;
    }

    /** Chair outputs (lx, b3, ...) the operator's control chair does not give while they look through this module. */
    public Set<String> chairIgnore() {
        return chairIgnore;
    }

    FireControl fireControl() {
        return fireControl;
    }

    /**
     * Where the shell fired now comes down at the crosshair range, as a direction from the lens in the body's block
     * space; null before anything is known about the shot.
     */
    public Vector3f drop() {
        return fireControl.drop();
    }

    /** The linked cannon's axis in the cannon's own block space; null until its shot is known. */
    public Vector3f bore() {
        return fireControl.bore();
    }

    /** Range on the status line, blocks; -1 is not lased. */
    public int shownRange() {
        return fireControl.shownRange();
    }

    /** The barrel is laid: the shell would land at the crosshair. */
    public boolean ready() {
        return fireControl.ready();
    }

    /** Client: the Sable body being locked or locked, null with neither. */
    public FireControl.Lock lock() {
        return fireControl.lock();
    }

    /** Alt and the wheel: the range set by hand, {@code notches} steps from the one shown. Server only. */
    public void setRangeByHand(int notches) {
        fireControl.setRangeByHand(notches);
    }

    /** Absolute range from the bus, metres. Server only. */
    public void setRangeAbs(double r) {
        if (fireControl.ordered()) return;
        if (fireControl.setRangeAbs(r)) {
            fireControlChanged();
        }
    }

    /** The cannon's range scale, every 100 blocks: how far the flight falls below the sight line, radians. */
    public float[] gunLadder() {
        return fireControl.gunLadder();
    }

    /** The machine gun's range scale, as {@link #gunLadder}. */
    public float[] mgLadder() {
        return fireControl.mgLadder();
    }

    /** The cannon's time of flight to each hundred of {@link #gunLadder}, ticks. */
    public float[] gunTicks() {
        return fireControl.gunTicks();
    }

    public Map<String, String> scaleNames() {
        return fireControl.names();
    }

    /** How fast the locked target moves, km/h. */
    public float targetSpeed() {
        return fireControl.targetSpeed();
    }

    public Map<String, Ballistics.Flight> kindFlights() {
        return fireControl.kinds();
    }

    /** How far right of the line of sight the cannon's flight passes each hundred, radians, the barrel parallel. */
    public float[] gunSide() {
        return fireControl.gunSide();
    }

    /** The machine gun's, as {@link #gunSide}. */
    public float[] mgSide() {
        return fireControl.mgSide();
    }

    /** Letter of the round last fired, empty before the first shot. */
    public String round() {
        return fireControl.round();
    }

    public Optional<SightBlockEntity.Station> station() {
        return sightEntity().flatMap(s -> s.station(worldPosition));
    }

    /** The first block of this type linked to this module's station. */
    Optional<BlockPos> part(LinkType type) {
        return sightEntity().flatMap(s -> s.station(worldPosition)).flatMap(s -> s.part(type));
    }

    /** Every block of this type linked to this module's station, in link order. */
    public List<BlockPos> parts(LinkType type) {
        return station().map(s -> s.parts(type)).orElse(List.of());
    }

    private static String[] named() {
        String[] a = new String[MAX_WEAPONS];
        Arrays.fill(a, "");
        return a;
    }

    /** The weapon the fire control works for: the chosen one of the station's, the first if it is gone. */
    public Optional<BlockPos> selectedCannon() {
        List<BlockPos> weapons = weapons();
        return weapons.isEmpty() ? Optional.empty() : Optional.of(weapons.get(Math.min(weapon, weapons.size() - 1)));
    }

    /** The next linked weapon for the ballistics, round the list. Server only. */
    public void cycleWeapon() {
        int count = weapons().size();
        if (count > 1) setWeapon((weapon + 1) % count);
    }

    /** The weapon {@code index} (0-based, list order) for the ballistics; out of range is ignored. Server only. */
    public void setWeapon(int index) {
        int count = weapons().size();
        if (index < 0 || index >= count || index == weapon) return;
        weapon = index;
        fireControl.weaponChanged();
        changed();
    }

    /** A bus button for the next cannon: steps once per press, not every tick it is held. */
    public void weaponNext(boolean down) {
        if (down && !weaponNextWas) cycleWeapon();
        weaponNextWas = down;
    }

    /**
     * The gun bearing that lifts weapon {@code weapon}: the linked one whose moving body, or mount, carries it. Empty when no
     * linked gun bearing does (the weapon sits on the turret, or the bearings are not assembled).
     */
    public Optional<BlockPos> bearingOf(BlockPos weapon) {
        if (level == null) return Optional.empty();
        Optional<BlockPos> mount = Seat.at(level, weapon).map(s -> s.mount().pos())
                .filter(parts(LinkType.GUN_BEARING)::contains);
        if (mount.isPresent()) return mount;
        SubLevel body = Sable.HELPER.getContaining(level, weapon);
        if (body == null) return Optional.empty();
        UUID id = body.getUniqueId();
        for (BlockPos pos : parts(LinkType.GUN_BEARING)) {
            if (level.getBlockEntity(pos) instanceof AbstractDynamicMotorBlockEntity motor
                    && motor.expectedCompanionUuid().filter(id::equals).isPresent()) return Optional.of(pos);
        }
        return Optional.empty();
    }

    /**
     * The gun bearings the fire control lays now: the selected weapon's own; when it has none of its own, every linked
     * one that lifts no other weapon (one barrel on all of them, as a single-gun station has always been laid).
     * The rest hold where they stand.
     */
    public List<BlockPos> layingGunBearings() {
        List<BlockPos> weapons = weapons();
        Optional<BlockPos> selected = selectedCannon();
        Optional<BlockPos> own = selected.flatMap(this::bearingOf);
        if (own.isPresent()) return List.of(own.get());
        Set<BlockPos> others = new HashSet<>();
        for (BlockPos w : weapons) if (selected.isEmpty() || !w.equals(selected.get())) bearingOf(w).ifPresent(others::add);
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos pos : parts(LinkType.GUN_BEARING)) if (!others.contains(pos)) out.add(pos);
        return out;
    }

    /**
     * The station's weapons in the order set for them, as far as {@link #MAX_WEAPONS}; those it does not name come
     * last: cannons, then machine guns, each in link order.
     */
    public List<BlockPos> weapons() {
        List<BlockPos> all = sightEntity().flatMap(s -> s.station(worldPosition)).map(SightBlockEntity.Station::weapons)
                .orElse(new ArrayList<>());
        all.remove(worldPosition);
        return all.subList(0, Math.min(MAX_WEAPONS, all.size()));
    }

    /** Moves a weapon to another place in the order; its name and rounds go along and the chosen weapon stays chosen. */
    public void moveWeapon(BlockPos pos, int to) {
        List<BlockPos> weapons = weapons();
        SightBlockEntity sight = sightEntity().orElse(null);
        int from = weapons.indexOf(pos);
        if (sight == null || from < 0 || to < 0 || to >= weapons.size()) return;
        BlockPos chosen = selectedCannon().orElseThrow();
        move(weapons, from, to);
        sight.station(worldPosition).ifPresent(s -> s.order(weapons));
        weapon = weapons.indexOf(chosen);
        move(Arrays.asList(weaponNames), from, to);
        move(Arrays.asList(roundOrders), from, to);
        changed();
    }

    public boolean battery() {
        return battery;
    }

    /** For a monitor: whether the other cannons lay on the target and fire with the chosen one. */
    public void setBattery(boolean on) {
        if (battery == on) return;
        battery = on;
        changed();
    }

    /** Takes the weapon at this place of the list into the battery or out of it. */
    public void toggleInBattery(int index) {
        int i = cannon(index);
        if (i < 0 || i >= MAX_CANNONS) return;
        batterySkip ^= 1 << i;
        changed();
    }

    /** Whether the weapon at this place fires when a monitor says so. */
    public boolean fires(int index) {
        return battery && cannon(index) >= 0 ? inBattery(index) : index == Math.min(weapon, weapons().size() - 1);
    }

    /** The place among the cannons of the weapon at this place of the list, below 0 for a machine gun. */
    public int cannon(int index) {
        List<BlockPos> weapons = weapons();
        return index >= 0 && index < weapons.size() ? parts(LinkType.CANNON).indexOf(weapons.get(index)) : -1;
    }

    /** Off: a monitor turns its weapons and does not fire them. */
    public boolean armed() {
        return !safe;
    }

    public void setArmed(boolean on) {
        if (safe != on) return;
        safe = !on;
        changed();
    }

    public int batteryInterval() {
        return batteryInterval;
    }

    /** Ticks between the guns of a battery firing in turn, 0 for all at once. */
    public void setBatteryInterval(int ticks) {
        batteryInterval = Math.max(0, Math.min(MAX_INTERVAL, ticks));
        changed();
    }

    /** Whether the weapon at this place of the list takes part in the battery. */
    boolean inBattery(int index) {
        int i = cannon(index);
        return i >= 0 && i < MAX_CANNONS && (batterySkip >>> i & 1) == 0;
    }

    /** The battery's state of the weapon at this place, 0 when it takes no part; see {@link Battery}. */
    public int batteryState(int index) {
        byte[] states = guns.states();
        return index < states.length ? states[index] : 0;
    }

    /** Whether the battery lays this mount, so the station leaves it alone. */
    public boolean batteryTakes(Mount mount) {
        return guns.takes(mount);
    }

    private static <T> void move(List<T> list, int from, int to) {
        Collections.rotate(list.subList(Math.min(from, to), Math.max(from, to) + 1), from < to ? -1 : 1);
    }

    /** Names a weapon for the sight, the binoculars and scripts; blank goes back to the plain number. */
    public void nameWeapon(BlockPos pos, String name) {
        int i = weapons().indexOf(pos);
        if (i < 0) return;
        weaponNames[i] = cleanName(name);
        changed();
    }

    /** The list's number of a sight: a custom one with a link of the server config shows as that entry. */
    private static int option(SightReticle reticle, String link) {
        if (reticle == SightReticle.CUSTOM) {
            var linked = SightReticle.server();
            for (int i = 0; i < linked.size(); i++) if (linked.get(i).link().equals(link)) return SightReticle.values().length + i;
        }
        return reticle.ordinal();
    }

    private static SightReticle chosen(int option) {
        return option >= SightReticle.values().length ? SightReticle.CUSTOM : SightReticle.of(option);
    }

    /** A config entry brings its link; the plain custom item drops a link of the config to be typed anew. */
    private static String chosenLink(int option, String link) {
        var linked = SightReticle.server();
        int i = option - SightReticle.values().length;
        if (i >= 0) return i < linked.size() ? linked.get(i).link() : link;
        return option == SightReticle.CUSTOM.ordinal() && linked.stream().anyMatch(l -> l.link().equals(link)) ? "" : link;
    }

    /** The channel's name for the crew, empty when none; unlike the device name it is free text. */
    public String title() {
        return title;
    }

    public void setTitle(String name) {
        title = cleanName(name);
        changed();
    }

    private static String cleanName(String name) {
        String clean = StringUtil.filterText(name).strip();
        return clean.length() > MAX_NAME ? clean.substring(0, MAX_NAME) : clean;
    }

    /** Every round the arms can bring to weapon {@code i} that is made for it, in the order set. Server only. */
    public List<Loaders.Rounds> rounds(int i) {
        List<LoaderArm> arms = loaders(i);
        return arms.isEmpty() ? List.of() : LoaderView.all((ServerLevel) level, arms, weapons().get(i), roundOrders[i]);
    }

    public void moveRound(BlockPos pos, ItemStack round, int to) {
        int i = weapons().indexOf(pos);
        if (i < 0) return;
        roundOrders[i].move(rounds(i).stream().map(Loaders.Rounds::round).toList(), round, to);
        setChanged();
        updateLoader();
    }

    public int weapon() {
        return Math.min(weapon, Math.max(0, cannonCount - 1));
    }

    public int cannonCount() {
        return cannonCount;
    }

    /** The name given to the station's cannon {@code i}, empty when none. */
    public String weaponName(int i) {
        return weaponNames[i];
    }

    private static int[] filled(int value) {
        int[] a = new int[MAX_CANNONS];
        Arrays.fill(a, value);
        return a;
    }

    void fireControlChanged() {
        setChanged();
        if (level != null && !level.isClientSide) sendData();
    }

    public Optional<BlockPos> sight() {
        return Optional.ofNullable(sight);
    }

    void setSight(BlockPos pos) {
        sight = pos == null ? null : pos.immutable();
        changed();
    }

    /** Create's 8 blocks, or beside the sight: its window opens these settings from there. */
    @Override
    public boolean canPlayerUse(Player player) {
        return super.canPlayerUse(player) || sightEntity().filter(s -> LoaderPacket.near(player, s.getBlockPos())).isPresent();
    }

    Optional<SightBlockEntity> sightEntity() {
        return sight != null && level != null && level.hasChunkAt(sight)
                && level.getBlockEntity(sight) instanceof SightBlockEntity be && be.station(worldPosition).isPresent()
                ? Optional.of(be) : Optional.empty();
    }

    /** Whether a sight has this module as a station: only then can it aim. */
    public boolean hasSight() {
        return sightEntity().isPresent();
    }

    /**
     * Binoculars lase for this module: the first thing from {@code eye} along {@code look}, its own vehicle left out;
     * the point in the world becomes the station's aim until someone looks through it or the point is cleared. The
     * point is fixed in the world: binoculars never take a lock and the point does not follow a Sable body. Empty
     * when nothing was hit. Server only.
     */
    public Optional<Vec3> designate(ServerLevel level, Vec3 eye, Vec3 look, UUID player) {
        Optional<SightBlockEntity> sight = sightEntity();
        if (sight.isEmpty()) return Optional.empty();
        FireControl.Hit hit = Lasers.cast(level, eye, look, fireControl.crew(level), Lasers.Kind.RANGEFINDER);
        if (hit == null) return Optional.empty();
        Vec3 point = hit.at(level);
        if (point == null) return Optional.empty();
        busDirection = null;
        fireControl.designate(new FireControl.Hit(point, null));
        sight.get().designate(worldPosition, player);
        return Optional.of(point);
    }

    /**
     * The station lays its gun on a world point given on the bus (the script's target): the fire control solves the
     * shot to it and the sight drive turns the bearings every tick, closed loop on the real barrel, stabilised, with
     * no further word from the script until it moves the point. A player looking through the sight takes over.
     */
    public void aimAtWorld(Vec3 point) {
        Optional<SightBlockEntity> sight = sightEntity();
        if (sight.isEmpty() || sight.get().order(worldPosition) != null) return;
        busDirection = null;
        fireControl.designate(new FireControl.Hit(point, null));
        sight.get().designate(worldPosition, SightBlockEntity.BUS_DESIGNATOR);
    }

    /** The station holds the barrel along a world direction given on the bus, without ballistics, stabilised. */
    public void aimAlongWorld(Vector3f direction) {
        Optional<SightBlockEntity> sight = sightEntity();
        if (sight.isEmpty() || sight.get().order(worldPosition) != null || direction.lengthSquared() < 1.0e-12f) return;
        busDirection = new Vector3f(direction).normalize();
        sight.get().designate(worldPosition, SightBlockEntity.BUS_DESIGNATOR);
    }

    /**
     * Locks the vehicle seen at a world point, for a script: the station then lays on it with lead until released,
     * no player needed. False when the lens does not see a body there. Asking again for the locked one keeps the lock.
     */
    public boolean lockOn(Vec3 point) {
        Optional<SightBlockEntity> sight = sightEntity();
        if (sight.isEmpty() || !(level instanceof ServerLevel server) || sight.get().order(worldPosition) != null) return false;
        SubLevel held = fireControl.lockedBody(server);
        if (held == null || !held.boundingBox().toMojang().inflate(3).contains(point)) {
            Vec3 eye = fireControl.eye(server);
            FireControl.Hit hit = Lasers.cast(server, eye, point.subtract(eye).normalize(), fireControl.crew(server),
                    Lasers.Kind.RANGEFINDER);
            SubLevel body = hit == null || hit.block() == null ? null : Sable.HELPER.getContaining(server, hit.block());
            // something else in the way is not the target
            if (body == null || !body.boundingBox().toMojang().inflate(3).contains(point)) return false;
            fireControl.lockOn(hit);
        }
        busDirection = null;
        // a point the player designated (binoculars) stays theirs: clearing it works as without the script
        if (!worldPosition.equals(sight.get().designated())) {
            sight.get().designate(worldPosition, SightBlockEntity.BUS_DESIGNATOR);
        }
        return true;
    }

    /** From a monitor, every tick: its sight passes it on while it has nobody to aim with it. */
    public void order(BlockPos monitor, SightBlockEntity.Order order) {
        sightEntity().ifPresent(s -> s.order(worldPosition, monitor, order));
    }

    /** Whether its sight is taken by someone, so a monitor's order waits. */
    public boolean busy() {
        return sightEntity().map(SightBlockEntity::busy).orElse(false);
    }

    /** Whether a monitor stands in for its sight. */
    public boolean onMonitor() {
        return sightEntity().map(SightBlockEntity::standsIn).orElse(false);
    }

    /** Whether the weapon is on a monitor's target and can fire. */
    public boolean onOrder() {
        return trigger.ready();
    }

    /** What its weapons wait for, null for nothing or while it has no target of a monitor. */
    @Nullable
    public Readiness awaits() {
        Readiness waits = trigger.awaits();
        return waits != null ? waits : gunStates.values().stream().filter(s -> s != Readiness.READY).findFirst().orElse(null);
    }

    /** Of the weapon at this place of the list, null while it does not fire for a monitor. */
    @Nullable
    public Readiness readiness(int weapon) {
        List<BlockPos> weapons = weapons();
        Readiness own = weapon < weapons.size() ? gunStates.get(weapons.get(weapon)) : null;
        return own != null ? own : trigger.state(weapon);
    }

    /** Of the gun this channel is built into. */
    @Nullable
    /** For a weapon whose point is too far, how far its shell does carry, blocks; 0 otherwise. */
    public int reach(int weapon) {
        if (readiness(weapon) != Readiness.FAR || !(level instanceof ServerLevel server)) return 0;
        BlockPos at = weapons().get(weapon);
        return level.getBlockEntity(at) instanceof AtgmLauncherBlockEntity ? 0 : GunLayer.of(server, at).reach(server);
    }

    public Readiness ownReadiness() {
        return gunStates.get(worldPosition);
    }

    /** Whether the weapon at this place is a machine gun that turns by itself and fires along with the chosen weapon. */
    public boolean firesAlong(int weapon) {
        return cannon(weapon) < 0 && GunHost.at(level, weapons().get(weapon)).filter(OpticsModuleBlockEntity::remote).isPresent();
    }

    private static boolean remote(Gun gun) {
        return gun.followsSight() && gun.profile().map(p -> p.control().remote()).orElse(false);
    }

    /** Whether a player looks through it now, not a script or a monitor. */
    public boolean manned() {
        return sightEntity().map(s -> s.manned(worldPosition)).orElse(false);
    }

    /** The point the station is designated on and has not locked, null otherwise. */
    public Vec3 designatedPoint() {
        if (!(level instanceof ServerLevel server) || lockedTarget() != null
                || !sightEntity().map(s -> worldPosition.equals(s.designated())).orElse(false)) return null;
        return fireControl.point(server);
    }

    /** Where the locked point is in the world now, null without a lock. */
    public Vec3 lockedTarget() {
        return level instanceof ServerLevel server ? fireControl.lockedAt(server) : null;
    }

    /** How the locked target moves, blocks a second. */
    public Vec3 targetVelocity() {
        return fireControl.targetMotion().scale(20);
    }

    /** Drops the lock. A point the player designated stays, where the target was; the script's own is let go. */
    public void unlock() {
        if (level instanceof ServerLevel server) fireControl.dropLock(server);
        releaseWorldAim();
    }

    /** See {@link TargetScan}: what this channel could lock, within {@code cone} degrees of where it faces. */
    public List<Vec3> targets(double cone, double range) {
        if (!(level instanceof ServerLevel server)) return List.of();
        Vector3f f = forwardLocal();
        Vec3 forward = new Vec3(f.x, f.y, f.z);
        SubLevel body = Sable.HELPER.getContaining(server, worldPosition);
        if (body != null) forward = body.logicalPose().transformNormal(forward);
        return TargetScan.scan(server, fireControl.eye(server), forward.normalize(), fireControl.crew(server), cone, range);
    }

    /** Lets go of the point, lock or direction the bus gave; a designation from binoculars stays. */
    public void releaseWorldAim() {
        busDirection = null;
        sightEntity().ifPresent(s -> s.releaseDesignation(SightBlockEntity.BUS_DESIGNATOR));
    }

    public void clearDesignation() {
        if (level instanceof ServerLevel server) fireControl.dropLock(server);
        sightEntity().ifPresent(s -> s.designate(null, null));
    }

    /** From the lens to the lased point, which the station aims at while it is designated. */
    Optional<Vector3f> designatedLook(ServerLevel level) {
        if (busDirection != null) return Optional.of(new Vector3f(busDirection));
        return Optional.ofNullable(fireControl.lookAtLased(level));
    }

    /** From the lens to the target a monitor gave, empty before the channel has taken it. */
    public Optional<Vector3f> orderedLook(ServerLevel level) {
        return fireControl.ordered() ? Optional.ofNullable(fireControl.lookAtLased(level)) : Optional.empty();
    }

    /** The operator's gaze and controls while someone looks through this module. */
    public Optional<SightBlockEntity.Gaze> gaze() {
        return level == null ? Optional.empty() : sightEntity().flatMap(s -> s.gaze(worldPosition, level.getGameTime()));
    }

    /**
     * What this module puts out: the sight captures no keys for aiming and the mouse moves the gaze, so yaw and
     * pitch are not keys but the aim error, held until the barrel (the module's facing) is laid on the crosshair
     * by the fire control. Roll, thrust and the buttons come from the chair bindings.
     */
    public Optional<SightBlockEntity.Gaze> controls() {
        return gaze().map(g -> {
            float[] axes = g.axes().clone();
            double[] error = aimError(barrel(), aimDirection(g));
            axes[0] = (float) aimSignal(error[0]);
            axes[1] = (float) aimSignal(error[1]);
            return new SightBlockEntity.Gaze(g.module(), g.direction(), axes, g.buttons());
        });
    }

    /** World direction for the barrel: the shell on the crosshair once ranged, parallel to the gaze before. */
    public Vector3f aimDirection(SightBlockEntity.Gaze gaze) {
        Vector3f along = busDirection;
        if (along != null && level != null
                && sightEntity().map(s -> s.designatedByBus(level.getGameTime())).orElse(false)) return new Vector3f(along);
        return level instanceof ServerLevel server ? fireControl.aimFor(server, gaze) : new Vector3f(gaze.direction());
    }

    /** Whether the rangefinder has a range. Server only. */
    public boolean ranged() {
        return fireControl.ranged((ServerLevel) level);
    }

    /** Where the barrel points in the world: the linked cannon's axis, or the module's facing before it is known. */
    public Vector3f barrel() {
        return level instanceof ServerLevel server ? fireControl.barrel(server) : new Vector3f();
    }

    /** A point of the barrel's line in the world, null before the shot is known. Server only. */
    public Vec3 barrelPoint() {
        return fireControl.barrelPoint((ServerLevel) level);
    }

    /** The world point the crosshair of this gaze is on. Server only. */
    public Vec3 crosshair(SightBlockEntity.Gaze gaze) {
        return fireControl.crosshair((ServerLevel) level, gaze);
    }

    /** World direction the barrel has to point so the shell meets a point moving so, blocks a tick. Server only. */
    public Vector3f aimAt(Vec3 point, Vec3 motion) {
        return fireControl.aim((ServerLevel) level, point, motion);
    }

    /** How the target locked by this channel moves, blocks a tick; zero without one. Server only. */
    public Vec3 targetMotion() {
        return fireControl.targetMotion();
    }

    /**
     * Yaw (+ = target to the right) and pitch (+ = target above) from the barrel to the target, both world
     * directions, about the up of the module's body; radians.
     */
    double[] aimError(Vector3f barrelWorld, Vector3f targetWorld) {
        Vector3f b = new Vector3f(barrelWorld).normalize();
        Vector3f t = new Vector3f(targetWorld).normalize();
        SubLevel body = Sable.HELPER.getContaining(level, worldPosition);
        if (body != null) {
            Quaternionf toBody = new Quaternionf(body.logicalPose().orientation()).conjugate();
            toBody.transform(b);
            toBody.transform(t);
        }
        double yaw = -Math.atan2(b.z * t.x - b.x * t.z, b.x * t.x + b.z * t.z);
        double pitch = Math.asin(Math.max(-1, Math.min(1, t.y))) - Math.asin(Math.max(-1, Math.min(1, b.y)));
        return new double[]{yaw, pitch};
    }

    /** Full signal while far off, easing to zero over the last degrees, zero once aligned. */
    private static double aimSignal(double error) {
        if (Math.abs(error) < AIM_DEADZONE) return 0;
        return Math.max(-1, Math.min(1, error / AIM_RAMP));
    }

    // --- settings ---

    @Override
    protected void defineBodyState(StateSchema.Builder builder) {
        editable(builder, SENSITIVITY, MIN_SENSITIVITY, MAX_SENSITIVITY, () -> sensitivity, v -> sensitivity = v);
        editable(builder, YAW_RATE, MIN_RATE, MAX_RATE, () -> yawRate, v -> yawRate = v);
        editable(builder, PITCH_RATE, MIN_RATE, MAX_RATE, () -> pitchRate, v -> pitchRate = v);
        builder.field(DRIVE).runtime().editable().sync(SyncTarget.UI).validate(v -> v != null)
                .bind(() -> drive, v -> {
                    drive = v;
                    changed();
                });
        builder.field(AUTOALIGN).runtime().editable().sync(SyncTarget.UI).validate(v -> v != null)
                .bind(() -> system(SightSystem.AUTOALIGN), v -> switchSystem(SightSystem.AUTOALIGN, v));
        builder.field(GAZE_GROUP).runtime().editable().sync(SyncTarget.UI)
                .validate(v -> v != null && v >= 0 && v <= MAX_GAZE_GROUP)
                .bind(() -> gazeGroup, v -> {
                    gazeGroup = Math.max(0, Math.min(MAX_GAZE_GROUP, v));
                    changed();
                });
        builder.field(THERMAL_PALETTE).runtime().editable().sync(SyncTarget.UI).validate(v -> v != null)
                .bind(() -> thermalPalette.ordinal(), v -> {
                    thermalPalette = ThermalPalette.of(v);
                    changed();
                });
        builder.field(RETICLE).runtime().editable().sync(SyncTarget.UI).validate(v -> v != null)
                .bind(() -> option(reticle, customSight), v -> {
                    customSight = chosenLink(v, customSight);
                    reticle = chosen(v);
                    changed();
                });
        builder.field(THERMAL_RETICLE).runtime().editable().sync(SyncTarget.UI).validate(v -> v != null)
                .bind(() -> option(thermalReticle, customThermalSight), v -> {
                    customThermalSight = chosenLink(v, customThermalSight);
                    thermalReticle = chosen(v);
                    changed();
                });
        builder.field(CUSTOM_SIGHT).runtime().editable().sync(SyncTarget.UI)
                .validate(v -> v != null && v.length() <= MAX_LINK)
                .bind(() -> customSight, v -> {
                    customSight = v.strip();
                    changed();
                });
        builder.field(CUSTOM_THERMAL_SIGHT).runtime().editable().sync(SyncTarget.UI)
                .validate(v -> v != null && v.length() <= MAX_LINK)
                .bind(() -> customThermalSight, v -> {
                    customThermalSight = v.strip();
                    changed();
                });
        builder.field(SIGHT_VIEW).runtime().editable().sync(SyncTarget.UI).validate(v -> v != null)
                .bind(() -> sightView.ordinal(), v -> {
                    sightView = SightView.of(v);
                    changed();
                });
        builder.field(GAZE_MODE).runtime().editable().sync(SyncTarget.UI).validate(v -> v != null)
                .bind(() -> gazeMode.ordinal(), v -> {
                    gazeMode = GazeMode.of(v);
                    changed();
                });
        editable(builder, ZOOM_TIME, 0, MAX_ZOOM_TIME, () -> zoomTime, v -> zoomTime = v);
        editable(builder, THERMAL_ROWS, MIN_THERMAL_ROWS, MAX_THERMAL_ROWS, () -> thermalRows, v -> thermalRows = v);
        editable(builder, THERMAL_NOISE, 0, MAX_THERMAL_NOISE, () -> thermalNoise, v -> thermalNoise = v);
        for (int i = 0; i < MAX_CANNONS; i++) {
            int index = i;
            button(builder, COAX_BUTTONS.get(i), () -> coaxButtons[index], v -> coaxButtons[index] = v);
        }
        button(builder, MG_BUTTON, () -> mgButton, v -> mgButton = v);
        builder.field(BATTERY).runtime().editable().sync(SyncTarget.UI).validate(v -> v != null)
                .bind(() -> battery, v -> {
                    battery = v;
                    changed();
                });
        button(builder, BATTERY_BUTTON, () -> batteryButton, v -> batteryButton = v);
        builder.field(BATTERY_INTERVAL).runtime().editable().sync(SyncTarget.UI)
                .validate(v -> v != null && v >= 0 && v <= MAX_INTERVAL)
                .bind(() -> batteryInterval, v -> {
                    batteryInterval = Math.max(0, Math.min(MAX_INTERVAL, v));
                    changed();
                });
        for (int i = 0; i < MAX_CANNONS; i++) {
            int bit = 1 << i;
            builder.field(BATTERY_GUNS.get(i)).runtime().editable().sync(SyncTarget.UI).validate(v -> v != null)
                    .bind(() -> (batterySkip & bit) == 0, v -> {
                        batterySkip = v ? batterySkip & ~bit : batterySkip | bit;
                        changed();
                    });
        }
        builder.field(LASE_BUTTON).runtime().editable().sync(SyncTarget.UI)
                .validate(v -> v != null && v >= -1 && v < ControlChairButton.values().length)
                .bind(() -> laseButton, v -> {
                    laseButton = Math.max(-1, Math.min(ControlChairButton.values().length - 1, v));
                    changed();
                });
        builder.field(CHAIR_IGNORE).runtime().editable().sync(SyncTarget.UI)
                .validate(v -> v != null && v.length() <= 512)
                .bind(() -> ChairMask.format(chairIgnore), v -> {
                    chairIgnore = ChairMask.parse(v);
                    changed();
                });
        readonly(builder, SIGHT, () -> sight == null ? "-" : text(sight));
        readonly(builder, TURRET, () -> partText(LinkType.TURRET_BEARING));
        readonly(builder, GUN, () -> partText(LinkType.GUN_BEARING));
    }

    private void editable(StateSchema.Builder builder, StateKey<Double> key, double min, double max,
                          Supplier<Double> get, Consumer<Double> set) {
        builder.field(key).runtime().editable().sync(SyncTarget.UI)
                .validate(v -> v != null && v >= min && v <= max)
                .bind(get, v -> {
                    set.accept(Math.max(min, Math.min(max, v)));
                    changed();
                });
    }

    private void button(StateSchema.Builder builder, StateKey<Integer> key, Supplier<Integer> get, Consumer<Integer> set) {
        builder.field(key).runtime().editable().sync(SyncTarget.UI)
                .validate(v -> v != null && v >= -1 && v < ControlChairButton.values().length)
                .bind(get, v -> {
                    set.accept(Math.max(-1, Math.min(ControlChairButton.values().length - 1, v)));
                    changed();
                });
    }

    private static void readonly(StateSchema.Builder builder, StateKey<String> key, Supplier<String> value) {
        builder.field(key).runtime().serverOnly().sync(SyncTarget.UI).syncApply(SyncApplyMode.REPLICA_ONLY).readOnly(value);
    }

    private String partText(LinkType type) {
        return sightEntity().flatMap(s -> s.station(worldPosition)).map(s -> s.parts(type))
                .orElse(List.of()).stream().findFirst()
                .map(pos -> Mount.at(level, pos).map(m -> m.deviceName() + " (" + text(pos) + ")").orElseGet(() -> text(pos))).orElse("-");
    }

    private static String text(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    @Override
    protected void defineBodyCommands(CommandRegistry commands) {
        commands.registerSetField(SET_SENSITIVITY, SENSITIVITY);
        commands.registerSetField(SET_YAW_RATE, YAW_RATE);
        commands.registerSetField(SET_PITCH_RATE, PITCH_RATE);
        commands.registerSetField(SET_DRIVE, DRIVE);
        commands.registerSetField(SET_AUTOALIGN, AUTOALIGN);
        commands.registerSetField(SET_GAZE_GROUP, GAZE_GROUP);
        commands.registerSetField(SET_THERMAL_PALETTE, THERMAL_PALETTE);
        commands.registerSetField(SET_RETICLE, RETICLE);
        // "name=value"; an empty value forgets the name
        commands.register(SET_SENSOR, (context, line) -> {
            int at = line.indexOf('=');
            if (at < 0) return;
            try {
                String value = line.substring(at + 1).strip();
                sensor(line.substring(0, at).strip(), value.isEmpty() ? Double.NaN : Double.parseDouble(value));
            } catch (NumberFormatException ignored) {
            }
        });
        commands.registerSetField(SET_THERMAL_RETICLE, THERMAL_RETICLE);
        commands.registerSetField(SET_SIGHT_VIEW, SIGHT_VIEW);
        commands.registerSetField(SET_GAZE_MODE, GAZE_MODE);
        commands.registerSetField(SET_ZOOM_TIME, ZOOM_TIME);
        commands.registerSetField(SET_THERMAL_ROWS, THERMAL_ROWS);
        commands.registerSetField(SET_THERMAL_NOISE, THERMAL_NOISE);
        commands.registerSetField(SET_CHAIR_IGNORE, CHAIR_IGNORE);
        commands.registerSetField(SET_CUSTOM_SIGHT, CUSTOM_SIGHT);
        commands.registerSetField(SET_CUSTOM_THERMAL_SIGHT, CUSTOM_THERMAL_SIGHT);
        for (int i = 0; i < MAX_CANNONS; i++) commands.registerSetField(SET_COAX_BUTTONS.get(i), COAX_BUTTONS.get(i));
        commands.register(OPEN_MANAGER, (context, unit) -> sightEntity().ifPresent(s -> {
            context.player().closeContainer();
            ManagerPacket.send(context.player(), s, true);
        }));
        commands.registerSetField(SET_MG_BUTTON, MG_BUTTON);
        commands.registerSetField(SET_BATTERY, BATTERY);
        commands.registerSetField(SET_BATTERY_BUTTON, BATTERY_BUTTON);
        commands.registerSetField(SET_BATTERY_INTERVAL, BATTERY_INTERVAL);
        for (int i = 0; i < MAX_CANNONS; i++) commands.registerSetField(SET_BATTERY_GUNS.get(i), BATTERY_GUNS.get(i));
        commands.registerSetField(SET_LASE_BUTTON, LASE_BUTTON);
    }

    private static final OptionSet<Integer> CHAIR_BUTTONS = OptionSet.of(Integer.class,
            IntStream.range(-1, ControlChairButton.values().length).boxed().toList(),
            i -> i < 0 ? Component.translatable("optics.modernarsenal.ui.no_button") : Component.literal("b" + i));

    /** More groups of the main page, after the links, the weapons and the chair. */
    protected void mainUi(UiSchema.Builder ui) {}

    /** The aim page: the mouse, the post's bearings and the gaze group. */
    protected void aimUi(UiSchema.Builder ui) {
        gazeModeUi(ui);
        sensitivityUi(ui);
        ui.number(YAW_RATE).id("yaw_rate").label(Component.translatable("optics.modernarsenal.ui.yaw_rate"))
                .valueTooltip(Component.translatable("optics.modernarsenal.ui.rate.tooltip"))
                .range(MIN_RATE, MAX_RATE).format("%.0f").unit("°/s").command(SET_YAW_RATE);
        ui.number(PITCH_RATE).id("pitch_rate").label(Component.translatable("optics.modernarsenal.ui.pitch_rate"))
                .valueTooltip(Component.translatable("optics.modernarsenal.ui.rate.tooltip"))
                .range(MIN_RATE, MAX_RATE).format("%.0f").unit("°/s").command(SET_PITCH_RATE);
        ui.toggle(DRIVE).id("drive").label(Component.translatable("optics.modernarsenal.ui.drive"))
                .valueTooltip(Component.translatable("optics.modernarsenal.ui.drive.tooltip")).command(SET_DRIVE);
        ui.toggle(AUTOALIGN).id("autoalign").label(SightSystem.AUTOALIGN.label())
                .valueTooltip(Component.translatable("optics.modernarsenal.ui.autoalign.tooltip")).command(SET_AUTOALIGN);
        gazeGroupUi(ui);
    }

    protected void gazeModeUi(UiSchema.Builder ui) {
        ui.option(GAZE_MODE, OptionSet.of(Integer.class,
                        Arrays.stream(GazeMode.values()).map(Enum::ordinal).toList(), i -> GazeMode.of(i).label()))
                .id("gaze_mode").label(Component.translatable("optics.modernarsenal.ui.gaze_mode"))
                .valueTooltip(Component.translatable("optics.modernarsenal.ui.gaze_mode.tooltip")).command(SET_GAZE_MODE);
    }

    protected void sensitivityUi(UiSchema.Builder ui) {
        ui.number(SENSITIVITY).id("sensitivity").label(Component.translatable("optics.modernarsenal.ui.sensitivity"))
                .valueTooltip(Component.translatable("optics.modernarsenal.ui.sensitivity.tooltip"))
                .range(MIN_SENSITIVITY, MAX_SENSITIVITY).format("%.2f").command(SET_SENSITIVITY);
    }

    protected void gazeGroupUi(UiSchema.Builder ui) {
        ui.number(GAZE_GROUP).id("gaze_group").label(Component.translatable("optics.modernarsenal.ui.gaze_group"))
                .valueTooltip(Component.translatable("optics.modernarsenal.ui.gaze_group.tooltip"))
                .range(0, MAX_GAZE_GROUP).format("%.0f").command(SET_GAZE_GROUP);
    }

    @Override
    protected void defineUi(UiSchema.Builder ui) {
        addDeviceNameUi(ui.page("settings", SynaxisUiText.text("common.page.settings"))
                .group("identity", SynaxisUiText.text("common.group.identity")));
        ui.group("links", Component.translatable("optics.modernarsenal.ui.links"));
        ui.readonly(SIGHT).id("sight").label(Component.translatable("optics.modernarsenal.ui.sight"));
        ui.readonly(TURRET).id("turret").label(Component.translatable("optics.modernarsenal.ui.turret"));
        ui.readonly(GUN).id("gun").label(Component.translatable("optics.modernarsenal.ui.gun"));
        ui.group("weapons", Component.translatable("optics.modernarsenal.ui.weapons"));
        ui.action("manager").label(Component.translatable("optics.modernarsenal.manager.open"))
                .valueTooltip(Component.translatable("optics.modernarsenal.manager.open.tooltip")).command(OPEN_MANAGER);
        // one button per linked cannon that carries machine guns; none of them, no mention
        int withGuns = Integer.bitCount(coaxCannons);
        for (int i = 0; i < Math.min(MAX_CANNONS, parts(LinkType.CANNON).size()); i++) {
            if ((coaxCannons >>> i & 1) == 0) continue;
            Component label = withGuns > 1
                    ? Component.translatable("optics.modernarsenal.ui.coax_button_n", weapons().indexOf(parts(LinkType.CANNON).get(i)) + 1)
                    : Component.translatable("optics.modernarsenal.ui.coax_button");
            ui.option(COAX_BUTTONS.get(i), CHAIR_BUTTONS).id("coax_button_" + i).label(label)
                    .valueTooltip(Component.translatable("optics.modernarsenal.ui.coax_button.tooltip")).command(SET_COAX_BUTTONS.get(i));
        }
        if (ownGun().isPresent() || !parts(LinkType.MACHINE_GUN).isEmpty()) {
            ui.option(MG_BUTTON, CHAIR_BUTTONS).id("mg_button").label(Component.translatable("optics.modernarsenal.ui.mg_button"))
                    .valueTooltip(Component.translatable("optics.modernarsenal.ui.mg_button.tooltip")).command(SET_MG_BUTTON);
        }
        List<BlockPos> batteryCannons = parts(LinkType.CANNON);
        if (batteryCannons.size() > 1) {
            ui.toggle(BATTERY).id("battery").label(Component.translatable("optics.modernarsenal.ui.battery"))
                    .valueTooltip(Component.translatable("optics.modernarsenal.ui.battery.tooltip")).command(SET_BATTERY);
            ui.option(BATTERY_BUTTON, CHAIR_BUTTONS).id("battery_button")
                    .label(Component.translatable("optics.modernarsenal.ui.battery_button"))
                    .valueTooltip(Component.translatable("optics.modernarsenal.ui.battery_button.tooltip")).command(SET_BATTERY_BUTTON);
            ui.number(BATTERY_INTERVAL).id("battery_interval").label(Component.translatable("optics.modernarsenal.ui.battery_interval"))
                    .valueTooltip(Component.translatable("optics.modernarsenal.ui.battery_interval.tooltip"))
                    .range(0, MAX_INTERVAL).format("%.0f").command(SET_BATTERY_INTERVAL);
            for (int i = 0; i < Math.min(MAX_CANNONS, batteryCannons.size()); i++) {
                ui.toggle(BATTERY_GUNS.get(i)).id("battery_gun_" + i)
                        .label(Component.translatable("optics.modernarsenal.ui.battery_gun", weapons().indexOf(batteryCannons.get(i)) + 1))
                        .command(SET_BATTERY_GUNS.get(i));
            }
        }
        ui.option(LASE_BUTTON, CHAIR_BUTTONS).id("lase_button").label(Component.translatable("optics.modernarsenal.ui.lase_button"))
                .valueTooltip(Component.translatable("optics.modernarsenal.ui.lase_button.tooltip")).command(SET_LASE_BUTTON);
        ui.group("chair", Component.translatable("optics.modernarsenal.ui.chair"));
        ui.text(CHAIR_IGNORE).id("chair_ignore").label(Component.translatable("optics.modernarsenal.ui.chair_ignore"))
                .valueTooltip(Component.translatable("optics.modernarsenal.ui.chair_ignore.tooltip"))
                .command(SET_CHAIR_IGNORE);
        mainUi(ui);
        ui.page("aim", Component.translatable("optics.modernarsenal.ui.aim"))
                .group("aim", Component.translatable("optics.modernarsenal.ui.aim"));
        aimUi(ui);
        ui.page("sight_page", Component.translatable("optics.modernarsenal.ui.sight_page"))
                .group("reticle", Component.translatable("optics.modernarsenal.ui.reticle_page"));
        // the sights of the server config follow the built-in ones
        List<SightReticle.Linked> linked = SightReticle.server();
        int builtin = SightReticle.values().length;
        OptionSet<Integer> reticles = OptionSet.of(Integer.class,
                Stream.concat(SightReticle.listedFor(crew()).stream().map(Enum::ordinal),
                        IntStream.range(0, linked.size()).mapToObj(i -> builtin + i)).toList(),
                i -> i < builtin || i - builtin >= linked.size() ? SightReticle.of(i).label() : Component.literal(linked.get(i - builtin).name()));
        ui.option(RETICLE, reticles).id("reticle")
                .label(Component.translatable(dual() ? "optics.modernarsenal.ui.reticle_day" : "optics.modernarsenal.ui.reticle"))
                .valueTooltip(Component.translatable("optics.modernarsenal.ui.reticle.tooltip")).command(SET_RETICLE);
        ui.text(CUSTOM_SIGHT).id("custom_sight").label(Component.translatable("optics.modernarsenal.ui.custom_sight"))
                .valueTooltip(Component.translatable("optics.modernarsenal.ui.custom_sight.tooltip")).command(SET_CUSTOM_SIGHT);
        if (dual()) {
            ui.option(THERMAL_RETICLE, reticles).id("thermal_reticle")
                    .label(Component.translatable("optics.modernarsenal.ui.reticle_thermal"))
                    .valueTooltip(Component.translatable("optics.modernarsenal.ui.reticle.tooltip")).command(SET_THERMAL_RETICLE);
            ui.text(CUSTOM_THERMAL_SIGHT).id("custom_thermal_sight")
                    .label(Component.translatable("optics.modernarsenal.ui.custom_sight_thermal"))
                    .valueTooltip(Component.translatable("optics.modernarsenal.ui.custom_sight.tooltip")).command(SET_CUSTOM_THERMAL_SIGHT);
        }
        if (!panoramic()) {
            ui.option(SIGHT_VIEW, OptionSet.of(Integer.class,
                            Arrays.stream(SightView.values()).map(Enum::ordinal).toList(), i -> SightView.of(i).label()))
                    .id("sight_view").label(Component.translatable("optics.modernarsenal.ui.sight_view"))
                    .valueTooltip(Component.translatable("optics.modernarsenal.ui.sight_view.tooltip")).command(SET_SIGHT_VIEW);
        }
        ui.group("zoom", Component.translatable("optics.modernarsenal.ui.zoom"));
        ui.number(ZOOM_TIME).id("zoom_time").label(Component.translatable("optics.modernarsenal.ui.zoom_time"))
                .valueTooltip(Component.translatable("optics.modernarsenal.ui.zoom_time.tooltip"))
                .range(0, MAX_ZOOM_TIME).format("%.2f").unit("s").command(SET_ZOOM_TIME);
        if (hasThermal()) {
            ui.group("thermal", Component.translatable("optics.modernarsenal.ui.thermal"));
            ui.option(THERMAL_PALETTE, OptionSet.of(Integer.class,
                            Arrays.stream(ThermalPalette.values()).map(Enum::ordinal).toList(), i -> ThermalPalette.of(i).label()))
                    .id("thermal_palette").label(Component.translatable("optics.modernarsenal.ui.thermal_palette"))
                    .valueTooltip(Component.translatable("optics.modernarsenal.ui.thermal_palette.tooltip")).command(SET_THERMAL_PALETTE);
            ui.number(THERMAL_ROWS).id("thermal_rows").label(Component.translatable("optics.modernarsenal.ui.thermal_rows"))
                    .valueTooltip(Component.translatable("optics.modernarsenal.ui.thermal_rows.tooltip"))
                    .range(MIN_THERMAL_ROWS, MAX_THERMAL_ROWS).format("%.0f").command(SET_THERMAL_ROWS);
            ui.number(THERMAL_NOISE).id("thermal_noise").label(Component.translatable("optics.modernarsenal.ui.thermal_noise"))
                    .valueTooltip(Component.translatable("optics.modernarsenal.ui.thermal_noise.tooltip"))
                    .range(0, MAX_THERMAL_NOISE).format("%.2f").command(SET_THERMAL_NOISE);
        }
    }

    private void changed() {
        setChanged();
        for (StateKey<?> key : new StateKey<?>[]{BATTERY, BATTERY_BUTTON, BATTERY_INTERVAL, SENSITIVITY, YAW_RATE, PITCH_RATE, DRIVE, AUTOALIGN, GAZE_GROUP, THERMAL_PALETTE, RETICLE, THERMAL_RETICLE, SIGHT_VIEW, GAZE_MODE,
                ZOOM_TIME, THERMAL_ROWS, THERMAL_NOISE, MG_BUTTON, LASE_BUTTON, CHAIR_IGNORE, SIGHT, TURRET, GUN}) {
            markStateDirty(key);
        }
        COAX_BUTTONS.forEach(this::markStateDirty);
        if (level != null && !level.isClientSide) sendData();
    }

    // --- bus port ---

    @Override
    protected void serverTick() {
        super.serverTick();
        port.tick((ServerLevel) level, new Port(this, port.endpoint()));
        SightBlockEntity.Order order = sightEntity().map(s -> s.order(worldPosition)).orElse(null);
        // what the gunner has fired flies on to its own target
        if (order != null && !fireControl.ordered() && Guidance.inFlight((ServerLevel) level, worldPosition)) order = null;
        if (order != null && safe) order = order.withoutFire();
        if (order != null) busDirection = null;
        fireControl.follow(order == null ? null : order.at(), order == null ? null : order.velocity().scale(1 / 20.0));
        Optional<SightBlockEntity.Gaze> controls = controls();
        GazeWire.publish(level, worldPosition, controls);
        if (level.getGameTime() % COAX_CHECK_INTERVAL == 0) {
            updateCoaxCannons();
            List<BlockPos> weapons = weapons();
            if (weapons.size() != cannonCount) {
                cannonCount = weapons.size();
                changed();
            }
        }
        updateLauncherRounds();
        if (level.getGameTime() % LOADER_INTERVAL == 0) updateLoader();
        if (level.getGameTime() % LIMITS_INTERVAL == 0 && controls.isPresent()) updateLimits();
        List<BlockPos> cannons = parts(LinkType.CANNON);
        for (int i = 0; i < Math.min(MAX_CANNONS, cannons.size()); i++) {
            if (pressed(controls, coaxButtons[i])) CoaxFire.holdAt(level, cannons.get(i));
        }
        trigger.tick((ServerLevel) level, gaze().orElse(null), order);
        boolean fire = order != null && order.fire();
        steerMachineGuns(pressed(controls, mgButton), order);
        fireControl.tick((ServerLevel) level, gaze().orElse(null), pressed(controls, laseButton));
        guns.tick((ServerLevel) level, gaze().orElse(null), pressed(controls, batteryButton) || fire && order.tracked(), trigger.leads());
        publishGuidance(gaze().orElse(null), order);
    }

    /**
     * Guided rounds fired by this channel's weapons fly onto the lock (a point lased on a Sable body and followed as
     * the body moves, looked through or not), else onto the crosshair while the channel is looked through or holds
     * a point set from binoculars or the bus.
     */
    private void publishGuidance(SightBlockEntity.Gaze gaze, SightBlockEntity.Order order) {
        Vec3 lock = fireControl.lockedAt((ServerLevel) level);
        beam = lock != null ? lock : gaze == null ? null : crosshair(gaze);
        if (beam == null) return;
        List<Vec3> weapons = new ArrayList<>();
        for (BlockPos pos : weapons()) weapons.add(SightBlockEntity.inWorld(level, pos));
        if (weapons.isEmpty()) return;
        if (order != null) Guidance.publishTarget((ServerLevel) level, worldPosition, weapons, beam, targetMotion());
        else if (lock != null) Guidance.publishLock((ServerLevel) level, worldPosition, weapons, lock);
        else Guidance.publishBeam((ServerLevel) level, worldPosition, weapons, fireControl.eye((ServerLevel) level), beam);
        if (Guidance.laserInFlight((ServerLevel) level, worldPosition)) illuminate();
    }

    /** The guidance laser is on: whoever it falls on notices. Call every tick it is; it is cast a few times a second. */
    public void illuminate() {
        if (beam == null || level.getGameTime() % BEAM_INTERVAL != 0) return;
        ServerLevel server = (ServerLevel) level;
        Vec3 eye = fireControl.eye(server);
        Lasers.cast(server, eye, beam.subtract(eye).normalize(), fireControl.crew(server), Lasers.Kind.MISSILE);
    }

    private static boolean pressed(Optional<SightBlockEntity.Gaze> controls, int button) {
        return button >= 0 && controls.filter(g -> (g.buttons() >>> button & 1L) != 0).isPresent();
    }

    /** The arms that feed weapon {@code index} (0-based); all linked ones when there is no such weapon. Server only. */
    public List<LoaderArm> loaders(int index) {
        List<BlockPos> weapons = weapons();
        BlockPos weapon = index >= 0 && index < weapons.size() ? weapons.get(index) : null;
        return Loaders.feeding(level, parts(LinkType.LOADER), weapon, weapon == null ? List.of() : weapons);
    }

    /** Every arm linked to this channel, loaded. Server only. */
    private List<LoaderArm> loaders() {
        return loaders(-1);
    }

    /** A digit in the sight: one round of that number (1-based) for the chosen weapon, else the first that takes it; 0 calls them off. */
    public void askRound(int number) {
        List<LoaderArm> arms = loaders();
        if (arms.isEmpty() || number < 0 || number > roundChoice.size()) return;
        if (number == 0) loaderQueue.clear(arms);
        else loaderQueue.add(arms, roundChoice.get(number - 1));
        updateLoader();
    }

    /** Alt with a digit in the sight: that round (1-based) a place up in the list, the first one to its end. */
    public void raiseRound(int number) {
        roundOrders[roundWeapon].raise(roundChoice, number - 1);
        setChanged();
        updateLoader();
    }

    private void updateLoader() {
        List<LoaderArm> arms = loaders();
        Loaders.await(arms);
        // the chosen weapon is served first, the others in their order
        List<BlockPos> served = new ArrayList<>(weapons());
        selectedCannon().ifPresent(c -> {
            served.remove(c);
            served.addFirst(c);
        });
        loaderQueue.tick(arms, served);
        // the rest is for whoever looks through, or holds binoculars linked here
        if (gaze().isEmpty() && level.getGameTime() > loaderWatched) return;
        ServerLevel server = (ServerLevel) level;
        // once the chosen weapon is loaded, the boxes are for the next one that is not
        BlockPos loading = selectedCannon().isEmpty() ? null : LoaderView.next(server, arms, served);
        Shot shot = loading == null ? null : GunLayer.of(server, loading).shot();
        List<LoaderArm> feeding = loading == null ? arms : loaders(weapons().indexOf(loading));
        roundWeapon = Math.max(0, weapons().indexOf(loading));
        List<Loaders.Rounds> rounds = LoaderView.choice(server, feeding, loading, roundOrders[roundWeapon]);
        roundChoice = rounds.stream().map(Loaders.Rounds::round).toList();
        CompoundTag now = LoaderView.save(server, feeding, rounds, loaderQueue, loaderQueue.size(arms), weapons(), loading, shot);
        if (now.equals(loader)) return;
        loader = now;
        sendData();
    }

    /** Binoculars show the loading: kept up to date for a second from now. */
    public void watchLoader() {
        loaderWatched = level.getGameTime() + 20;
    }

    public boolean hasLoaders() {
        return !parts(LinkType.LOADER).isEmpty();
    }

    /** Client: the channel's loading arms. */
    public LoaderView loader() {
        return loaderView;
    }

    /** Client: the weapons as the sight lists them. */
    public WeaponsView weaponsView() {
        return new WeaponsView(weapon(), listedWeapons(), hasLoaders(), loaderView);
    }

    /** Server: the same, saved, for a client that may not have this block loaded. */
    public CompoundTag saveWeaponsView() {
        return WeaponsView.save(weapon(), listedWeapons(), hasLoaders(), loader);
    }

    private List<WeaponsView.Weapon> listedWeapons() {
        List<WeaponsView.Weapon> list = new ArrayList<>();
        for (int i = 0; i < cannonCount; i++) {
            list.add(new WeaponsView.Weapon(weaponName(i), launcherRounds(i), launcherTubes(i), batteryState(i)));
        }
        return list;
    }

    private void updateLimits() {
        GunLimits now = GunLimits.of((ServerLevel) level, this);
        if (now.near(limits)) return;
        limits = now;
        sendData();
    }

    /** Client: how far the chosen gun and the turret turn, for the sight. */
    public GunLimits limits() {
        return limits;
    }

    private void updateLauncherRounds() {
        List<BlockPos> weapons = weapons();
        int[] now = new int[weapons.size()];
        for (int i = 0; i < now.length; i++) {
            now[i] = level.getBlockEntity(weapons.get(i)) instanceof AtgmLauncherBlockEntity launcher ? launcher.loaded() | launcher.tubes() << 16 : -1;
        }
        if (Arrays.equals(now, launcherRounds)) return;
        launcherRounds = now;
        setChanged();
        sendData();
    }

    /** Missiles loaded in weapon {@code i}, as the server last saw it; -1 when it is no ATGM launcher. */
    public int launcherRounds(int i) {
        return i < launcherRounds.length && launcherRounds[i] >= 0 ? launcherRounds[i] & 0xFFFF : -1;
    }

    /** How many missiles weapon {@code i} takes, when it is a launcher: 1 is a single tube. */
    public int launcherTubes(int i) {
        return i < launcherRounds.length ? launcherRounds[i] >> 16 : 0;
    }

    /** Which linked cannons carry machine guns; the settings screen shows a button for each of them. */
    private void updateCoaxCannons() {
        List<BlockPos> cannons = parts(LinkType.CANNON);
        int mask = 0;
        for (int i = 0; i < Math.min(MAX_CANNONS, cannons.size()); i++) {
            if (CoaxFire.carriesGuns(level, cannons.get(i))) mask |= 1 << i;
        }
        if (mask != coaxCannons) {
            coaxCannons = mask;
            setChanged();
            sendData();
        }
    }

    /**
     * The module's own gun and every machine gun linked to its station turn from their own pivots onto the crosshair
     * point and fire with the machine gun button, while someone looks through the module. By an {@code order} each fires
     * as it comes onto the point.
     */
    private void steerMachineGuns(boolean fire, SightBlockEntity.Order order) {
        gunStates.clear();
        Optional<SightBlockEntity.Gaze> gaze = gaze();
        UUID operator = sightEntity().map(SightBlockEntity::gazePlayer).orElse(null);
        if (gaze.isEmpty() || operator == null) return;
        List<Gun> guns = new ArrayList<>();
        ownGun().ifPresent(guns::add);
        for (BlockPos pos : parts(LinkType.MACHINE_GUN)) {
            if (pos.equals(worldPosition) || !level.hasChunkAt(pos)) continue;
            if (TurretDrive.yields((ServerLevel) level, pos, sightEntity().orElseThrow(), fireControl.ordered())) continue;
            GunHost.at(level, pos).filter(OpticsModuleBlockEntity::remote).ifPresent(guns::add);
        }
        if (guns.isEmpty()) return;
        Vec3 point = crosshair(gaze.get());
        for (Gun gun : guns) {
            double ticks = gun.profile().map(p -> point.distanceTo(fireControl.eye((ServerLevel) level)) / p.speed()).orElse(0.0);
            float[] angles = gun.anglesTo(point.add(targetMotion().scale(ticks)));
            if (angles == null) continue;
            boolean laid = Math.abs(Mth.wrapDegrees(angles[0] - gun.yaw(1))) < GUN_ON_TARGET && Math.abs(angles[1] - gun.pitch(1)) < GUN_ON_TARGET;
            Readiness state = gun.rounds() <= 0 && !gun.creativeMagazine() ? Readiness.EMPTY : gun.overheated() ? Readiness.RELOADING
                    : !laid ? Readiness.TURNING : order != null && !order.tracked() ? Readiness.UNTRACKED : Readiness.READY;
            if (order != null) gunStates.put(gun.entity().getBlockPos(), state);
            gun.control(operator, angles[0], angles[1], fire || order != null && order.fire() && state == Readiness.READY);
        }
    }

    /** Built anew for each screen: the buttons follow the cannons and machine guns linked right now. */
    @Override
    public UiSchema uiSchema() {
        networkSupport().ensureDefined();
        UiSchema.Builder ui = UiSchema.builder();
        defineUi(ui);
        return ui.build();
    }

    @Override
    public List<String> controllerWireChannels() {
        return GazeWire.CHANNELS;
    }

    @Override
    public void invalidate() {
        port.remove(level);
        GazeWire.clear(level, worldPosition);
        super.invalidate();
    }

    @Override
    public void remove() {
        port.remove(level);
        GazeWire.remove(level, worldPosition);
        if (level instanceof ServerLevel server) trigger.release(server);
        super.remove();
    }

    /** The module's controls on the bus. */
    private static final class Port extends GazeInputPort<OpticsModuleBlockEntity> {

        Port(OpticsModuleBlockEntity module, EndpointId endpoint) {
            super(module, endpoint);
        }

        static List<PortDef> outputs() {
            return controls();
        }

        /** A weapon station is its gun on the bus as well. */
        static List<PortDef> stationOutputs() {
            List<PortDef> outputs = new ArrayList<>(controls());
            outputs.addAll(GunBus.outputs());
            return outputs;
        }

        @Override
        public void applyInput(String name, SignalValue value) {
            if (blockEntity instanceof GunHost host) GunBus.apply(host.gun(), memory(GunBus.Memory::new), name, value);
        }

        @Override
        protected SignalValue extra(String name) {
            return blockEntity instanceof GunHost host ? GunBus.read(host.gun(), name) : null;
        }

        @Override
        protected Optional<SightBlockEntity.Gaze> gaze() {
            return blockEntity.controls();
        }

        @Override
        public ComponentTypeId componentType() {
            return PORT_TYPE;
        }

        @Override
        public ComponentSchema schema() {
            return blockEntity instanceof GunHost ? STATION_SCHEMA : PORT_SCHEMA;
        }
    }

    // --- save ---

    /** The linked sight in this block entity's saved data. */
    public static void remapLinks(CompoundTag tag, LinkRemap map) {
        if (!tag.contains("sight")) return;
        Long sight = map.map(tag.getLong("sight"));
        if (sight == null) tag.remove("sight");
        else tag.putLong("sight", sight);
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putIntArray("eye", new int[]{eyeX, eyeY, eyeZ});
        tag.putString("opticsType", opticsType);
        tag.putDouble("sensitivity", sensitivity);
        tag.putDouble("yawRate", yawRate);
        tag.putDouble("pitchRate", pitchRate);
        tag.putBoolean("drive", drive);
        tag.putInt("gazeGroup", gazeGroup);
        if (switched != 0) tag.putInt("switched", switched);
        if (clientPacket && alert != null) {
            CompoundTag a = new CompoundTag();
            a.putFloat("x", alert.direction().x);
            a.putFloat("y", alert.direction().y);
            a.putFloat("z", alert.direction().z);
            a.putBoolean("missile", alert.missile());
            a.putInt("id", alert.id());
            a.putBoolean("align", alert.align());
            tag.put("alert", a);
        }
        CompoundTag written = new CompoundTag();
        sensors.forEach(written::putFloat);
        tag.put("sensors", written);
        tag.putString("thermalPalette", thermalPalette.name());
        tag.putString("reticle", reticle.id());
        tag.putString("thermalReticle", thermalReticle.id());
        tag.putString("customSight", customSight);
        tag.putString("customThermalSight", customThermalSight);
        tag.putInt("sightView", sightView.ordinal());
        tag.putInt("gazeMode", gazeMode.ordinal());
        tag.putDouble("zoomTime", zoomTime);
        tag.putDouble("thermalRows", thermalRows);
        if (thermalNoise > 0) tag.putDouble("thermalNoise", thermalNoise);
        tag.putString("chairIgnore", ChairMask.format(chairIgnore));
        tag.putIntArray("coaxButtons", coaxButtons);
        tag.putInt("mgButton", mgButton);
        tag.putBoolean("battery", battery);
        tag.putInt("batteryButton", batteryButton);
        tag.putInt("batteryInterval", batteryInterval);
        tag.putInt("batterySkip", batterySkip);
        tag.putBoolean("safe", safe);
        if (clientPacket) tag.putByteArray("batteryGuns", guns.states());
        tag.putInt("coaxCannons", coaxCannons);
        tag.putInt("laseButton", laseButton);
        tag.putInt("weapon", weapon);
        tag.putInt("cannonCount", cannonCount);
        tag.putIntArray("launcherRounds", launcherRounds);
        if (clientPacket) tag.put("limits", limits.save());
        if (clientPacket) tag.put("loader", loader);
        else {
            for (int i = 0; i < MAX_WEAPONS; i++) {
                ListTag order = roundOrders[i].save(registries);
                if (!order.isEmpty()) tag.put("roundOrder" + i, order);
            }
        }
        if (!title.isEmpty()) tag.putString("title", title);
        for (int i = 0; i < MAX_WEAPONS; i++) {
            if (!weaponNames[i].isEmpty()) tag.putString("weaponName" + i, weaponNames[i]);
        }
        if (!clientPacket) tag.putLong("trigger", trigger.save());
        fireControl.write(tag, clientPacket);
        if (sight != null) tag.putLong("sight", sight.asLong());
        tag.putFloat("headYaw", headYaw);
        tag.putFloat("headPitch", headPitch);
        tag.putFloat("headTargetYaw", headTargetYaw);
        tag.putFloat("headTargetPitch", headTargetPitch);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        int[] eye = tag.getIntArray("eye");
        eyeX = eye.length == 3 ? eye[0] : 0;
        eyeY = eye.length == 3 ? eye[1] : 0;
        eyeZ = eye.length == 3 ? eye[2] : 0;
        if (tag.contains("opticsType")) opticsType = tag.getString("opticsType");
        sensitivity = tag.contains("sensitivity") ? tag.getDouble("sensitivity") : 1.0;
        yawRate = tag.contains("yawRate") ? tag.getDouble("yawRate") : DEFAULT_YAW_RATE;
        pitchRate = tag.contains("pitchRate") ? tag.getDouble("pitchRate") : DEFAULT_PITCH_RATE;
        drive = !tag.contains("drive") || tag.getBoolean("drive");
        gazeGroup = tag.getInt("gazeGroup");
        switched = tag.getInt("switched");
        if (clientPacket) {
            CompoundTag a = tag.getCompound("alert");
            alert = a.isEmpty() ? null : new Alert(new Vector3f(a.getFloat("x"), a.getFloat("y"), a.getFloat("z")),
                    a.getBoolean("missile"), a.getInt("id"), a.getBoolean("align"));
        }
        sensors.clear();
        CompoundTag written = tag.getCompound("sensors");
        for (String name : written.getAllKeys()) sensors.put(name, written.getFloat(name));
        thermalPalette = ThermalPalette.byName(tag.getString("thermalPalette"));
        reticle = SightReticle.byId(tag.getString("reticle"));
        thermalReticle = SightReticle.byId(tag.getString("thermalReticle"));
        customSight = tag.getString("customSight");
        customThermalSight = tag.getString("customThermalSight");
        sightView = SightView.of(tag.getInt("sightView"));
        gazeMode = tag.contains("gazeMode") ? GazeMode.of(tag.getInt("gazeMode")) : GazeMode.WORLD;
        zoomTime = tag.contains("zoomTime") ? tag.getDouble("zoomTime") : DEFAULT_ZOOM_TIME;
        thermalRows = tag.contains("thermalRows") ? tag.getDouble("thermalRows") : DEFAULT_THERMAL_ROWS;
        thermalNoise = tag.getDouble("thermalNoise");
        chairIgnore = ChairMask.parse(tag.getString("chairIgnore"));
        Arrays.fill(coaxButtons, -1);
        int[] saved = tag.getIntArray("coaxButtons");
        System.arraycopy(saved, 0, coaxButtons, 0, Math.min(saved.length, MAX_CANNONS));
        // one button for the cannon's guns and the linked gun, before there were several
        if (tag.contains("coaxButton")) coaxButtons[0] = tag.getInt("coaxButton");
        mgButton = tag.contains("mgButton") ? tag.getInt("mgButton") : tag.contains("coaxButton") ? tag.getInt("coaxButton") : -1;
        coaxCannons = tag.getInt("coaxCannons");
        laseButton = tag.contains("laseButton") ? tag.getInt("laseButton") : -1;
        weapon = tag.getInt("weapon");
        cannonCount = tag.getInt("cannonCount");
        launcherRounds = tag.getIntArray("launcherRounds");
        if (clientPacket) limits = GunLimits.load(tag.getCompound("limits"));
        if (clientPacket) loaderView = LoaderView.load(tag.getCompound("loader"), registries);
        else {
            // up to 0.16.1 the channel had one order for all its weapons
            for (int i = 0; i < MAX_WEAPONS; i++) {
                roundOrders[i].load(tag.getList(tag.contains("roundOrder") ? "roundOrder" : "roundOrder" + i, Tag.TAG_COMPOUND), registries);
            }
        }
        title = tag.getString("title");
        for (int i = 0; i < MAX_WEAPONS; i++) weaponNames[i] = tag.getString("weaponName" + i);
        battery = tag.getBoolean("battery");
        batteryButton = tag.contains("batteryButton") ? tag.getInt("batteryButton") : -1;
        batteryInterval = tag.getInt("batteryInterval");
        batterySkip = tag.getInt("batterySkip");
        safe = tag.getBoolean("safe");
        if (clientPacket) guns.states(tag.getByteArray("batteryGuns"));
        if (!clientPacket && tag.contains("trigger")) trigger.load(tag.getLong("trigger"));
        fireControl.read(tag, clientPacket);
        sight = tag.contains("sight") ? BlockPos.of(tag.getLong("sight")) : null;
        headTargetYaw = tag.getFloat("headTargetYaw");
        headTargetPitch = tag.getFloat("headTargetPitch");
        float yaw = tag.getFloat("headYaw");
        float pitch = tag.getFloat("headPitch");
        if (!clientPacket || Math.abs(Mth.wrapDegrees(yaw - headYaw)) > HEAD_SNAP || Math.abs(pitch - headPitch) > HEAD_SNAP) {
            headYaw = prevHeadYaw = yaw;
            headPitch = prevHeadPitch = pitch;
        }
    }
}
