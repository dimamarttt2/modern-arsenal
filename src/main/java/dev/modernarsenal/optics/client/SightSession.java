package dev.modernarsenal.optics.client;

import dev.modernarsenal.optics.SightReticle;
import dev.modernarsenal.optics.ThermalPalette;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.optics.block.SightBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import dev.modernarsenal.optics.net.GazePacket;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Client-side state of the local player looking through a sight.
 * The gaze L is a unit vector kept in a frame: the world, or the hull when the module's gaze mode is local. The mouse turns it in camera space, the camera looks along the barrel G.
 */
public final class SightSession {

    /** The gaze never leaves this angle from the barrel axis; the sight picture is narrower anyway. */
    private static final float MAX_OFFSET = (float) Math.toRadians(60);
    private static final float MAX_PITCH = (float) Math.toRadians(89);
    private static final float DEGREES_PER_COUNT = 0.15F;

    private static BlockPos sight;
    private static int index;
    static boolean shiftWasDown;

    private static boolean world = true;
    /** Gaze in its frame; null until the first camera frame tells us where the barrel looks. */
    private static Vector3f look;
    /** World gazes of the groups and modules not looked through right now. */
    private static final Map<Object, Vector3f> parked = new HashMap<>();
    private static final Quaternionf cameraRot = new Quaternionf();
    private static final Quaternionf bodyRot = new Quaternionf();
    /** Wheel change of a smooth zoom per notch. */
    private static final double ZOOM_STEP = Math.pow(2, 0.25);

    /** The magnification step chosen with the wheel, 0 the widest; NaN zoom until the first frame snaps to it. */
    private static int step;
    /** A smooth zoom's magnification the wheel asks for. */
    private static double zoomTarget = Double.NaN;
    private static double zoom = Double.NaN;
    private static long zoomNanos;
    private static double viewFov = 70;
    /** Where the shell comes down in camera space, for the rising reticle; null when the reticle stays centred. */
    private static Vector3f impact;

    /** The gaze may be off a laser source by this much when the barrel has come round to it. */
    private static final float ALIGNED = (float) Math.toRadians(1.5);
    /** The mouse gets the gaze back after this long even if the turret could not turn all the way. */
    private static final long ALIGN_NANOS = 6_000_000_000L;

    /** The laser threat the gaze has turned to last; the same one does not take it from the gunner again. */
    private static int alignedTo;
    private static boolean aligning;
    private static long alignStart;

    public static boolean active() {
        return sight != null;
    }

    public static boolean enter(Level level, BlockPos pos, SightBlockEntity be) {
        if (be.validModules(level).isEmpty()) return false;
        sight = pos.immutable();
        index = 0;
        alignedTo = 0;
        aligning = false;
        SystemWheel.close();
        look = null;
        parked.clear();
        cameraRot.identity();
        bodyRot.identity();
        step = 0;
        zoomTarget = Double.NaN;
        zoom = Double.NaN;
        zoomNanos = 0;
        shiftWasDown = Minecraft.getInstance().options.keyShift.isDown();
        ModuleInput.latch();
        OpticsClient.dropClicks();
        ThermalView.reset();
        return true;
    }

    public static void exit() {
        if (sight != null) send(false);
        sight = null;
        look = null;
        SystemWheel.close();
    }

    /** Called every client tick (20 Hz) while looking through a sight. */
    static void sendGaze() {
        if (sight != null) send(true);
    }

    private static void send(boolean active) {
        if (Minecraft.getInstance().getConnection() == null) return;
        Vector3f dir = active ? lookInWorld() : new Vector3f(0, 0, -1);
        BlockPos module = modulePos(Minecraft.getInstance().level).orElse(null);
        if (dir == null || (active && module == null)) return;
        float[] axes = active ? ModuleInput.axes() : new float[GazePacket.AXES];
        long buttons = active ? ModuleInput.buttons() : 0L;
        PacketDistributor.sendToServer(new GazePacket(sight, module == null ? sight : module, active, dir.x, dir.y, dir.z,
                axes, buttons));
    }

    /** False when the sight is gone or lost its modules; the session should end. */
    static boolean valid(Level level) {
        return !modules(level).isEmpty();
    }

    public static Optional<BlockPos> modulePos(Level level) {
        List<BlockPos> modules = modules(level);
        if (modules.isEmpty()) return Optional.empty();
        index = Math.floorMod(index, modules.size());
        return Optional.of(modules.get(index));
    }

    /** The station of the module looked through. */
    public static Optional<SightBlockEntity.Station> station(Level level) {
        return sightEntity(level).flatMap(be -> modulePos(level).flatMap(be::station));
    }

    /** The block entity of the module looked through: its settings and bindings. */
    public static Optional<OpticsModuleBlockEntity> module(Level level) {
        return modulePos(level).map(level::getBlockEntity)
                .flatMap(be -> be instanceof OpticsModuleBlockEntity m ? Optional.of(m) : Optional.empty());
    }

    /**
     * Next module. Modules in one gaze group share the gaze; a module with its own gaze gets back the one it had,
     * or looks along its barrel the first time, so switching never swings its gun.
     */
    static void cycle(Level level) {
        int count = modules(level).size();
        if (count == 0) return;
        select(level, (index + 1) % count);
    }

    /** The module with this number on the sight's list (from 0); none such, nothing changes. */
    static void selectNumber(Level level, int number) {
        if (number < modules(level).size() && number != index) select(level, number);
    }

    /**
     * Day and thermal: a module with both channels switches its channel; otherwise the sight goes over to the
     * thermal imager of the same gaze group, or from it back to a day module of the group. False when there is
     * nothing to switch to.
     */
    static boolean switchChannel(Level level) {
        OpticsModuleBlockEntity current = module(level).orElse(null);
        if (current == null) return false;
        if (current.dual()) {
            ThermalView.toggleChannel();
            return true;
        }
        if (current.gazeGroup() <= 0) return false;
        boolean toThermal = !current.thermalOnly();
        List<BlockPos> modules = modules(level);
        for (int i = 1; i < modules.size(); i++) {
            int next = (index + i) % modules.size();
            if (!(level.getBlockEntity(modules.get(next)) instanceof OpticsModuleBlockEntity m)
                    || !current.sameGroup(m) || m.thermalOnly() != toThermal) continue;
            select(level, next);
            return true;
        }
        return false;
    }

    /** Looks through another module, keeping each gaze group's or own module's gaze. */
    private static void select(Level level, int next) {
        Object from = gazeKey(level);
        Vector3f current = lookInWorld();
        index = next;
        world = worldMode(level);
        Object to = gazeKey(level);
        if (Objects.equals(from, to)) {
            if (current != null) look = fromWorld(current);
            if (!aligning) module(level).map(OpticsModuleBlockEntity::alert).ifPresent(a -> alignedTo = a.id());
            return;
        }
        if (from != null && current != null) parked.put(from, current);
        Vector3f restored = parked.get(to);
        look = restored == null ? null : fromWorld(restored);
    }

    /** Whose gaze the module uses: its group, or the module itself when the group is 0. */
    private static Object gazeKey(Level level) {
        return module(level).map(m -> m.gazeGroup() > 0 ? (Object) List.of(m.crew(), m.gazeGroup()) : m.getBlockPos())
                .orElse(null);
    }

    /** True once the camera hook has given us a frame; false means the hook never ran. */
    public static boolean hasFrame() {
        return look != null;
    }

    /** The frame of the module looked through: the world unless its gaze mode is local. */
    private static boolean worldMode(Level level) {
        return module(level).map(m -> m.gazeMode().world()).orElse(true);
    }

    /** A changed gaze mode switches the frame without moving the gaze in the world. */
    private static void followMode() {
        boolean wanted = worldMode(Minecraft.getInstance().level);
        if (wanted == world) return;
        Vector3f inWorld = lookInWorld();
        world = wanted;
        if (inWorld != null) look = fromWorld(inWorld);
    }

    /** Called by the camera every frame with the camera orientation and the orientation of the body under it. */
    static void impact(Vector3f inCamera) {
        impact = inCamera;
    }

    static Vector3f cameraRight() {
        return cameraRot.transform(new Vector3f(1, 0, 0));
    }

    /** Where the view looks, in the world. */
    static Vector3f cameraForward() {
        return cameraRot.transform(new Vector3f(0, 0, -1));
    }

    static Vector3f impactInCamera() {
        return impact;
    }

    public static void frame(Quaternionf camera, Quaternionf body) {
        cameraRot.set(camera);
        bodyRot.set(body);
        followMode();
        if (look == null) look = fromWorld(cameraRot.transform(new Vector3f(0, 0, -1)));
        align();
    }

    /** A new laser threat takes the gaze, and the turret after it; the mouse has it back once the barrel is there. */
    private static void align() {
        OpticsModuleBlockEntity.Alert alert = module(Minecraft.getInstance().level).map(OpticsModuleBlockEntity::alert).orElse(null);
        if (alert == null || !alert.align()) {
            aligning = false;
            return;
        }
        long now = System.nanoTime();
        if (alert.id() != alignedTo) {
            alignedTo = alert.id();
            aligning = true;
            alignStart = now;
        }
        if (!aligning) return;
        Vector3f way = new Vector3f(alert.direction());
        look = fromWorld(new Vector3f(way));
        aligning = cameraForward().angle(way) > ALIGNED && now - alignStart < ALIGN_NANOS;
    }

    /** The gaze stays on a locked target: called every frame while the lock holds, so the mouse has no say. */
    static void follow(Vector3f toTarget) {
        if (toTarget.lengthSquared() > 1e-6F) look = fromWorld(toTarget.normalize());
    }

    /** Gaze in camera space (the camera looks along -Z), or null before the first frame. */
    public static Vector3f lookInCamera() {
        Vector3f inWorld = lookInWorld();
        return inWorld == null ? new Vector3f(0, 0, -1) : toCamera(inWorld);
    }

    /** A world direction in camera space. */
    static Vector3f toCamera(Vector3f inWorld) {
        return cameraRot.conjugate(new Quaternionf()).transform(inWorld);
    }

    /** Mouse counts to a gaze turn, with the vanilla sensitivity curve. */
    public static void turn(double dx, double dy) {
        // no camera frame yet: the camera orientation is left over from the previous session, so the mouse waits
        if (look == null) return;
        if (SystemWheel.open()) {
            SystemWheel.move(dx, dy);
            return;
        }
        if (aligning) return;
        Vector3f inCamera = lookInCamera();
        if (inCamera == null) return;
        var options = Minecraft.getInstance().options;
        double s = options.sensitivity().get() * 0.6 + 0.2;
        double station = module(Minecraft.getInstance().level).map(OpticsModuleBlockEntity::sensitivity).orElse(1.0);
        double scale = s * s * s * 8.0 * DEGREES_PER_COUNT * station / zoom();
        float yaw = (float) Math.atan2(inCamera.x, -inCamera.z) + (float) Math.toRadians(dx * scale);
        float pitch = (float) Math.asin(Math.max(-1, Math.min(1, inCamera.y)))
                - (float) Math.toRadians(dy * scale * (options.invertYMouse().get() ? -1 : 1));
        pitch = Math.max(-MAX_PITCH, Math.min(MAX_PITCH, pitch));

        Vector3f turned = new Vector3f(
                (float) (Math.cos(pitch) * Math.sin(yaw)),
                (float) Math.sin(pitch),
                (float) -(Math.cos(pitch) * Math.cos(yaw)));
        float offset = (float) Math.acos(Math.max(-1, Math.min(1, -turned.z)));
        if (offset > MAX_OFFSET) {
            float k = (float) Math.sin(MAX_OFFSET) / (float) Math.sin(offset);
            turned.set(turned.x * k, turned.y * k, (float) -Math.cos(MAX_OFFSET));
        }
        look = fromWorld(cameraRot.transform(turned));
    }

    static Optional<SightBlockEntity> sightEntity(Level level) {
        return sight != null && level != null && level.getBlockEntity(sight) instanceof SightBlockEntity be ? Optional.of(be) : Optional.empty();
    }

    /** Current (smoothed) magnification. */
    static float zoom() {
        if (previewZoom > 0) return previewZoom;
        return Double.isNaN(zoom) ? 1 : (float) zoom;
    }

    private static float previewZoom;
    private static int previewStep = -1;
    private static ThermalPalette previewPalette;

    /**
     * While a menu draws a sight the magnification and the channel are the ones it shows; 0 and -1 give the session's
     * back.
     */
    static void preview(float zoom, int step, @Nullable ThermalPalette palette) {
        previewZoom = zoom;
        previewStep = step;
        previewPalette = palette;
    }

    /** The palette of the thermal picture being drawn, null for a day one. */
    @Nullable
    static ThermalPalette picturePalette() {
        return previewZoom > 0 ? previewPalette : ThermalView.active() ? ThermalView.palette() : null;
    }

    /** Vertical field of view of the last frame, degrees. */
    static double viewFov() {
        if (previewZoom > 0) return SightStyle.field(previewZoom);
        return viewFov;
    }

    /** The wheel goes one magnification step per scroll, up narrower, or zooms smoothly in a sight that does. */
    static void scrollZoom(double notches) {
        if (notches == 0) return;
        SightStyle style = style();
        if (style.continuous()) {
            if (!Double.isNaN(zoomTarget)) zoomTarget = clampZoom(style, zoomTarget * Math.pow(ZOOM_STEP, notches));
        } else {
            step = Math.max(0, Math.min(style.steps().size() - 1, step + (notches > 0 ? 1 : -1)));
        }
    }

    private static double clampZoom(SightStyle style, double z) {
        return Math.max(style.minZoom(), Math.min(style.maxZoom(), z));
    }

    /** Whether the day picture of the channel at {@code pos} is a television camera's. */
    public static boolean televised(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.level.getBlockEntity(pos) instanceof OpticsModuleBlockEntity m) || m.thermalOnly()) return false;
        SightReticle reticle = m.reticle(false);
        if (!reticle.linked()) return SightStyles.get(reticle).tv();
        CustomSights.Loaded custom = CustomSights.get(link(m, false), false);
        return custom != null && custom.style().tv();
    }

    static SightStyle style() {
        CustomSights.Loaded custom = custom();
        return custom != null ? custom.style() : SightStyles.get(reticle());
    }

    /** The linked sight of the picture shown now, null for a built-in one or while it is not there. */
    static CustomSights.Loaded custom() {
        if (!reticle().linked()) return null;
        boolean thermal = ThermalView.active();
        return module(Minecraft.getInstance().level).map(m -> CustomSights.get(link(m, thermal), thermal)).orElse(null);
    }

    static String link(OpticsModuleBlockEntity m, boolean thermal) {
        String file = m.reticle(thermal).file();
        return file != null ? file : m.customSight(thermal);
    }

    /** The reticle of the picture shown now. */
    static SightReticle reticle() {
        return module(Minecraft.getInstance().level).map(m -> m.reticle(ThermalView.active())).orElse(SightReticle.SOSNA_U_THERMAL);
    }

    /** The step drawn: the chosen one, or in a smooth zoom the narrowest one the magnification has reached. */
    static int step() {
        if (previewStep >= 0) return previewStep;
        SightStyle style = style();
        if (!style.continuous()) return step = Math.min(step, style.steps().size() - 1);
        int i = 0;
        while (i + 1 < style.steps().size() && style.steps().get(i + 1).magnification() <= zoom() + 1e-6) i++;
        return i;
    }

    /**
     * Field of view for this frame, from the sight's apparent field and the magnification of the chosen step, not
     * the player's FOV. A switch eases in log space with the module's time constant.
     */
    static double applyZoom() {
        double time = module(Minecraft.getInstance().level).map(OpticsModuleBlockEntity::zoomTime).orElse(0.0);
        SightStyle style = style();
        if (Double.isNaN(zoomTarget)) zoomTarget = style.minZoom();
        zoomTarget = clampZoom(style, zoomTarget);
        double target = style.continuous() ? zoomTarget : style.step(step()).magnification();
        long now = System.nanoTime();
        double dt = zoomNanos == 0 ? 0 : (now - zoomNanos) / 1.0e9;
        zoomNanos = now;
        double k = time <= 0 || Double.isNaN(zoom) ? 1 : 1 - Math.exp(-dt / time);
        zoom = Double.isNaN(zoom) ? target : Math.exp(Math.log(zoom) + (Math.log(target) - Math.log(zoom)) * k);
        viewFov = SightStyle.field(zoom);
        return viewFov;
    }

    /** Gaze in world space, or null before the first frame. */
    public static Vector3f lookInWorld() {
        if (look == null) return null;
        return world ? new Vector3f(look) : bodyRot.transform(new Vector3f(look));
    }

    private static Vector3f fromWorld(Vector3f inWorld) {
        return world ? inWorld : bodyRot.conjugate(new Quaternionf()).transform(inWorld);
    }

    /** The modules of the sight in their order, and which one is looked through: for the list in the corner. */
    static List<OpticsModuleBlockEntity> moduleEntities(Level level) {
        return modules(level).stream().map(level::getBlockEntity).filter(OpticsModuleBlockEntity.class::isInstance)
                .map(OpticsModuleBlockEntity.class::cast).toList();
    }

    private static List<BlockPos> modules(Level level) {
        if (sight == null || level == null || !(level.getBlockEntity(sight) instanceof SightBlockEntity be)) return List.of();
        return be.validModules(level);
    }

    private SightSession() {}
}
