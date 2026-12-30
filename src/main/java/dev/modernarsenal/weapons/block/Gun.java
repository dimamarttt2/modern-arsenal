package dev.modernarsenal.weapons.block;

import com.verr1.synaxis.foundation.command.CommandKey;
import com.verr1.synaxis.foundation.command.CommandRegistry;
import com.verr1.synaxis.foundation.state.StateKey;
import com.verr1.synaxis.foundation.state.StateSchema;
import com.verr1.synaxis.foundation.state.SyncTarget;
import com.verr1.synaxis.foundation.ui.OptionSet;
import com.verr1.synaxis.foundation.ui.UiSchema;
import com.verr1.synaxis.foundation.ui.Unit;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.offset.OffsetBlockEntity;
import dev.modernarsenal.weapons.Bullets;
import dev.modernarsenal.weapons.Fittings;
import dev.modernarsenal.weapons.MachineGunProfile;
import dev.modernarsenal.weapons.MagazineItem;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.IItemHandler;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * A machine gun in one block, the mechanism of whatever block entity carries it (a machine gun, a weapon station):
 * the gun turns inside the block by its own yaw and pitch (relative to the block's facing, degrees, yaw + to the
 * right, pitch + up) toward a target at the profile's rates, so it is never a body of its own. One operator at a
 * time steers it and holds the trigger; the belt comes from a magazine. Its block is a {@link MachineGunBlock}.
 */
public final class Gun {

    /** The operator's input goes stale after this many ticks: the gun stops firing and keeps its aim. */
    private static final int CONTROL_TIMEOUT = 10;
    private static final int SYNC_INTERVAL = 4;
    private static final int TRACER_EVERY = 4;
    /** A synced angle this far from the client's own is taken as is instead of being turned to. */
    private static final float SNAP = 15;

    /** True on the client for the gun its own player is steering: its target comes from the mouse, not the server. */
    public static Predicate<Gun> localGunner = gun -> false;

    /** Where the gun's block space is in the world, when it is not a block of the level (a gun on a contraption). */
    public interface Frame {
        Vec3 position(Vec3 local);

        Vector3f direction(Vector3f local);
    }

    private static final float DEFAULT_ARC = 90;
    private static final float MAX_RADIUS = 24;
    private static final StateKey<Double> ARC_MIN = StateKey.doubleKey(ModernArsenal.id("machine_gun/arc_min"), -DEFAULT_ARC);
    private static final StateKey<Double> ARC_MAX = StateKey.doubleKey(ModernArsenal.id("machine_gun/arc_max"), DEFAULT_ARC);
    private static final CommandKey<Double> SET_ARC_MIN = CommandKey.fromState(ModernArsenal.id("machine_gun/set_arc_min"), ARC_MIN);
    private static final CommandKey<Double> SET_ARC_MAX = CommandKey.fromState(ModernArsenal.id("machine_gun/set_arc_max"), ARC_MAX);
    private static final StateKey<Double> ARC_CENTER = StateKey.doubleKey(ModernArsenal.id("machine_gun/arc_center"), 0.0);
    private static final CommandKey<Double> SET_ARC_CENTER = CommandKey.fromState(ModernArsenal.id("machine_gun/set_arc_center"), ARC_CENTER);
    /** Yaw rate, yaw acceleration, pitch rate, pitch acceleration; set on the mount, NaN keeps the variant's. */
    private static final String[] DRIVE_IDS = {"yaw_rate", "yaw_accel", "pitch_rate", "pitch_accel"};
    private static final float[] DRIVE_MAX = {360, 3000, 360, 3000};
    private static final List<StateKey<Double>> DRIVE_KEYS = Arrays.stream(DRIVE_IDS)
            .map(id -> StateKey.doubleKey(ModernArsenal.id("machine_gun/" + id), 0.0)).toList();
    private static final List<CommandKey<Double>> SET_DRIVES = IntStream.range(0, DRIVE_IDS.length)
            .mapToObj(i -> CommandKey.fromState(ModernArsenal.id("machine_gun/set_" + DRIVE_IDS[i]), DRIVE_KEYS.get(i))).toList();
    private static final double MIN_SENSITIVITY = 0.05;
    private static final double MAX_SENSITIVITY = 5;
    private static final StateKey<Double> SENSITIVITY = StateKey.doubleKey(ModernArsenal.id("machine_gun/sensitivity"), 1.0);
    private static final CommandKey<Double> SET_SENSITIVITY = CommandKey.fromState(ModernArsenal.id("machine_gun/set_sensitivity"), SENSITIVITY);
    private static final StateKey<Boolean> FOLLOW_SIGHT = StateKey.bool(ModernArsenal.id("machine_gun/follow_sight"), true);
    private static final CommandKey<Boolean> SET_FOLLOW_SIGHT = CommandKey.fromState(ModernArsenal.id("machine_gun/set_follow_sight"), FOLLOW_SIGHT);
    private static final StateKey<Double> RADIUS = StateKey.doubleKey(ModernArsenal.id("machine_gun/radius"), 6.5);
    private static final CommandKey<Double> SET_RADIUS = CommandKey.fromState(ModernArsenal.id("machine_gun/set_radius"), RADIUS);
    private static final String[] FITTING_IDS = {"mirrored", "shield", "big_box", "tall"};
    private static final List<StateKey<Boolean>> FITTING_KEYS = Arrays.stream(FITTING_IDS)
            .map(id -> StateKey.bool(ModernArsenal.id("machine_gun/" + id), false)).toList();
    private static final List<CommandKey<Boolean>> SET_FITTINGS = IntStream.range(0, FITTING_IDS.length)
            .mapToObj(i -> CommandKey.fromState(ModernArsenal.id("machine_gun/set_" + FITTING_IDS[i]), FITTING_KEYS.get(i))).toList();
    private static final CommandKey<Unit> TAKE_BELT =
            CommandKey.of(ModernArsenal.id("machine_gun/take_belt"), StreamCodec.unit(Unit.INSTANCE));
    private static final StateKey<Integer> VARIANT = StateKey.integer(ModernArsenal.id("machine_gun/variant"), 0);
    private static final CommandKey<Integer> SET_VARIANT = CommandKey.fromState(ModernArsenal.id("machine_gun/set_variant"), VARIANT);

    private final OffsetBlockEntity entity;
    private final Consumer<StateKey<?>> stateDirty;
    private final Runnable send;

    /** The gun's yaw on its mount; on a rail mount, the carriage's yaw plus the swivel. */
    private float yaw;
    private float pitch;
    private float swivel;
    private float prevYaw;
    private float prevPitch;
    private float prevSwivel;
    private float yawSpeed;
    private float pitchSpeed;
    /** The stabilizer's turn for the next tick, on top of the drives. */
    private float holdYaw;
    private float holdPitch;
    private float swivelSpeed;
    /** The chosen profile of this mount's kind; null keeps the block's default. */
    private ResourceLocation variant;
    /** The arc of a rail mount's ring: its middle from the block's facing, its ends from the middle; NaN = default. */
    private float arcCenter;
    /** The ring's radius on a rail mount, px; NaN keeps the variant's. */
    private float radius = Float.NaN;
    private float arcMin = Float.NaN;
    private float arcMax = Float.NaN;
    private final float[] drives = {Float.NaN, Float.NaN, Float.NaN, Float.NaN};
    private float sensitivity = 1;
    private boolean followSight = true;
    private Fittings fittings = Fittings.DEFAULT;
    /** Links the belt has moved since loading, on the client while the gun fires. */
    private double beltTravel;
    private double prevBeltTravel;
    private int feedTicks;
    private float targetYaw;
    private float targetPitch;
    private float heat;
    private boolean overheated;
    private double shotCredit;
    private int shots;
    private ItemStack magazine = ItemStack.EMPTY;
    private ItemStack spent = ItemStack.EMPTY;
    private UUID operator;
    private long operatorTick;
    private boolean firing;
    /** Set for a gun carried by a contraption, which the server runs outside the level; null for a placed gun. */
    private Frame frame;
    private boolean dirty;
    /** The client's own player steers this gun from somewhere else than standing behind it (a station's sight). */
    private boolean steeredHere;

    private final IItemHandler items = new Belt();

    /**
     * @param stateDirty marks a settings field of the carrier changed
     * @param send       sends the carrier's data to the clients
     */
    public Gun(OffsetBlockEntity entity, Consumer<StateKey<?>> stateDirty, Runnable send) {
        this.entity = entity;
        this.stateDirty = stateDirty;
        this.send = send;
    }

    /** The block entity that carries the gun. */
    public OffsetBlockEntity entity() {
        return entity;
    }

    private Level level() {
        return entity.getLevel();
    }

    private BlockPos pos() {
        return entity.getBlockPos();
    }

    public Optional<MachineGunBlock> block() {
        return entity.getBlockState().getBlock() instanceof MachineGunBlock block ? Optional.of(block) : Optional.empty();
    }

    public Optional<MachineGunProfile> profile() {
        return chosen().map(this::onMount);
    }

    /** The variant's profile as it comes, before the mount's own settings. */
    private Optional<MachineGunProfile> chosen() {
        if (level() == null || block().isEmpty()) return Optional.empty();
        MachineGunBlock block = block().get();
        return level().registryAccess().registry(MachineGunProfile.KEY).map(r -> {
            MachineGunProfile chosen = variant == null ? null : r.get(variant);
            return chosen != null && block.takes(chosen) ? chosen : r.get(block.defaultVariant());
        });
    }

    /**
     * A rail's arc and a rail's or pintle's radius are the mount's own settings: the variant brings only its gun, its
     * drives and their defaults.
     */
    private MachineGunProfile onMount(MachineGunProfile p) {
        p = p.withDrives(drive(p, 0), drive(p, 1), drive(p, 2), drive(p, 3));
        if (p.mount() == MachineGunProfile.Mount.STATION && fittings.tall()) p = p.withPivot(p.pivot().add(0, Fittings.RISE, 0));
        if (!p.circles()) return p;
        if (!Float.isNaN(radius)) {
            // the pivot keeps its height and its side of the centre, only its distance changes
            double now = p.radius();
            double dx = now < 1e-3 ? 0 : (p.pivot().x - 8) / now;
            double dz = now < 1e-3 ? -1 : (p.pivot().z - 8) / now;
            p = p.withPivot(new Vec3(8 + dx * radius, p.pivot().y, 8 + dz * radius));
        }
        if (p.mount() != MachineGunProfile.Mount.RAIL) return p;
        return p.withYaw(new MachineGunProfile.Sector(arcCenter + arcMin(p), arcCenter + arcMax(p), p.yaw().rate(),
                p.yaw().accel()));
    }

    public float arcMin() {
        return chosen().map(this::arcMin).orElse(-DEFAULT_ARC);
    }

    public float arcMax() {
        return chosen().map(this::arcMax).orElse(DEFAULT_ARC);
    }

    private float arcMin(MachineGunProfile p) {
        return Float.isNaN(arcMin) ? Mth.clamp(p.yaw().min(), -180, 0) : arcMin;
    }

    private float arcMax(MachineGunProfile p) {
        return Float.isNaN(arcMax) ? Mth.clamp(p.yaw().max(), 0, 180) : arcMax;
    }

    /** A drive setting: the mount's own, else the variant's. */
    private float drive(MachineGunProfile p, int i) {
        if (!Float.isNaN(drives[i])) return drives[i];
        return switch (i) {
            case 0 -> p.yaw().rate();
            case 1 -> p.yaw().accel();
            case 2 -> p.pitch().rate();
            default -> p.pitch().accel();
        };
    }

    private void setDrive(int i, float value) {
        drives[i] = Mth.clamp(value, 0, DRIVE_MAX[i]);
        yawSpeed = pitchSpeed = swivelSpeed = 0;
        stateDirty.accept(DRIVE_KEYS.get(i));
        syncGun();
    }

    /** Drive rates set by the carrier (a station's aim rates), degrees per second; the accelerations stay. */
    public void useRates(float yawRate, float pitchRate) {
        drives[0] = yawRate;
        drives[2] = pitchRate;
    }

    /** How a station is put together; every other mount keeps the default, which its model does not mention. */
    public Fittings fittings() {
        return fittings;
    }

    private void setFitting(int i, boolean on) {
        int bit = 1 << i;
        fittings = Fittings.of(on ? fittings.bits() | bit : fittings.bits() & ~bit);
        stateDirty.accept(FITTING_KEYS.get(i));
        syncGun();
    }

    /** How far the belt has moved, links. */
    public double beltTravel(float partialTick) {
        return Mth.lerp(partialTick, prevBeltTravel, beltTravel);
    }

    /** Mouse multiplier for a gunner standing behind the gun. */
    public float sensitivity() {
        return sensitivity;
    }

    /** False when a sight it is linked to leaves it alone. */
    public boolean followsSight() {
        return followSight;
    }

    public float radius() {
        return Float.isNaN(radius) ? chosen().map(p -> (float) p.radius()).orElse(0F) : radius;
    }

    private void setRadius(float px) {
        radius = Mth.clamp(px, 0, MAX_RADIUS);
        stateDirty.accept(RADIUS);
        syncGun();
    }

    public float arcCenter() {
        return arcCenter;
    }

    private void setArc(float center, float min, float max) {
        arcCenter = Mth.wrapDegrees(center);
        arcMin = Mth.clamp(min, -180, 0);
        arcMax = Mth.clamp(max, 0, 180);
        profile().ifPresent(p -> {
            targetYaw = p.clampYaw(targetYaw);
            yaw = prevYaw = p.clampYaw(yaw);
            swivel = prevSwivel = 0;
            yawSpeed = swivelSpeed = 0;
        });
        stateDirty.accept(ARC_CENTER);
        stateDirty.accept(ARC_MIN);
        stateDirty.accept(ARC_MAX);
        syncGun();
    }

    // --- settings ---

    public void defineState(StateSchema.Builder builder) {
        builder.field(VARIANT).runtime().editable().sync(SyncTarget.UI).validate(v -> v != null && v >= 0)
                .bind(() -> Math.max(0, variants().indexOf(variant())), v -> {
                    List<ResourceLocation> all = variants();
                    if (v < all.size()) setVariant(all.get(v));
                });
        builder.field(ARC_MIN).runtime().editable().sync(SyncTarget.UI).validate(v -> v != null && v >= -180 && v <= 0)
                .bind(() -> (double) arcMin(), v -> setArc(arcCenter, v.floatValue(), arcMax()));
        builder.field(ARC_MAX).runtime().editable().sync(SyncTarget.UI).validate(v -> v != null && v >= 0 && v <= 180)
                .bind(() -> (double) arcMax(), v -> setArc(arcCenter, arcMin(), v.floatValue()));
        for (int i = 0; i < DRIVE_IDS.length; i++) {
            int at = i;
            builder.field(DRIVE_KEYS.get(i)).runtime().editable().sync(SyncTarget.UI)
                    .validate(v -> v != null && v >= 0 && v <= DRIVE_MAX[at])
                    .bind(() -> (double) chosen().map(p -> drive(p, at)).orElse(0F), v -> setDrive(at, v.floatValue()));
        }
        for (int i = 0; i < FITTING_IDS.length; i++) {
            int at = i;
            builder.field(FITTING_KEYS.get(i)).runtime().editable().sync(SyncTarget.UI).validate(v -> v != null)
                    .bind(() -> (fittings.bits() >> at & 1) != 0, v -> setFitting(at, v));
        }
        builder.field(SENSITIVITY).runtime().editable().sync(SyncTarget.UI)
                .validate(v -> v != null && v >= MIN_SENSITIVITY && v <= MAX_SENSITIVITY)
                .bind(() -> (double) sensitivity, v -> {
                    sensitivity = v.floatValue();
                    stateDirty.accept(SENSITIVITY);
                    syncGun();
                });
        builder.field(FOLLOW_SIGHT).runtime().editable().sync(SyncTarget.UI).validate(v -> v != null)
                .bind(() -> followSight, v -> {
                    followSight = v;
                    stateDirty.accept(FOLLOW_SIGHT);
                    syncGun();
                });
        builder.field(RADIUS).runtime().editable().sync(SyncTarget.UI).validate(v -> v != null && v >= 0 && v <= MAX_RADIUS)
                .bind(() -> (double) radius(), v -> setRadius(v.floatValue()));
        builder.field(ARC_CENTER).runtime().editable().sync(SyncTarget.UI).validate(v -> v != null && v >= -180 && v <= 180)
                .bind(() -> (double) arcCenter, v -> setArc(v.floatValue(), arcMin(), arcMax()));
    }

    public void defineCommands(CommandRegistry commands) {
        commands.registerSetField(SET_VARIANT, VARIANT);
        commands.register(TAKE_BELT, (context, unit) -> {
            ItemStack box = takeMagazine();
            if (!box.isEmpty() && !context.player().getInventory().add(box)) context.player().drop(box, false);
        });
        commands.registerSetField(SET_ARC_MIN, ARC_MIN);
        commands.registerSetField(SET_ARC_MAX, ARC_MAX);
        commands.registerSetField(SET_ARC_CENTER, ARC_CENTER);
        commands.registerSetField(SET_RADIUS, RADIUS);
        for (int i = 0; i < DRIVE_IDS.length; i++) commands.registerSetField(SET_DRIVES.get(i), DRIVE_KEYS.get(i));
        for (int i = 0; i < FITTING_IDS.length; i++) commands.registerSetField(SET_FITTINGS.get(i), FITTING_KEYS.get(i));
        commands.registerSetField(SET_SENSITIVITY, SENSITIVITY);
        commands.registerSetField(SET_FOLLOW_SIGHT, FOLLOW_SIGHT);
    }

    /** The belt and the variant, as groups of the page being built. */
    public void beltUi(UiSchema.Builder ui) {
        ui.group("belt", Component.translatable("weapons.modernarsenal.ui.belt"));
        ui.action("take_belt").label(Component.translatable("weapons.modernarsenal.ui.take_belt"))
                .valueTooltip(Component.translatable("weapons.modernarsenal.ui.take_belt.tooltip")).command(TAKE_BELT);
        List<ResourceLocation> all = variants();
        if (all.size() > 1) {
            ui.group("variant", Component.translatable("weapons.modernarsenal.ui.variant"));
            ui.option(VARIANT, OptionSet.of(Integer.class, IntStream.range(0, all.size()).boxed().toList(),
                            i -> MachineGunProfile.name(all.get(i))))
                    .id("variant").label(Component.translatable("weapons.modernarsenal.ui.variant"))
                    .valueTooltip(Component.translatable("weapons.modernarsenal.ui.variant.tooltip")).command(SET_VARIANT);
        }
    }

    /** What a station is put together from, as a group of the page being built. */
    public void fittingsUi(UiSchema.Builder ui) {
        ui.group("fittings", Component.translatable("weapons.modernarsenal.ui.fittings"));
        for (int i = 0; i < FITTING_IDS.length; i++) {
            ui.toggle(FITTING_KEYS.get(i)).id(FITTING_IDS[i]).label(Component.translatable("weapons.modernarsenal.ui." + FITTING_IDS[i]))
                    .valueTooltip(Component.translatable("weapons.modernarsenal.ui." + FITTING_IDS[i] + ".tooltip")).command(SET_FITTINGS.get(i));
        }
    }

    /** The drives page and, on a rail or a pintle, the mount page; a coaxial gun has neither. */
    public void mountUi(UiSchema.Builder ui) {
        MachineGunBlock block = block().orElse(null);
        if (block == null || block.mount() == MachineGunProfile.Mount.COAX) return;
        ui.page("drives", Component.translatable("weapons.modernarsenal.ui.drives"))
                .group("drives", Component.translatable("weapons.modernarsenal.ui.drives"));
        drivesUi(ui);
        if (block.mount() != MachineGunProfile.Mount.STATION) {
            ui.number(SENSITIVITY).id("sensitivity").label(Component.translatable("weapons.modernarsenal.ui.sensitivity"))
                    .valueTooltip(Component.translatable("weapons.modernarsenal.ui.sensitivity.tooltip"))
                    .range(MIN_SENSITIVITY, MAX_SENSITIVITY).format("%.2f").command(SET_SENSITIVITY);
        }
        followSightUi(ui);
        boolean rail = block.mount() == MachineGunProfile.Mount.RAIL;
        if (!rail && block.mount() != MachineGunProfile.Mount.PIVOT) return;
        ui.page("mount", Component.translatable("weapons.modernarsenal.ui.mount"))
                .group("arc", Component.translatable(rail ? "weapons.modernarsenal.ui.arc" : "weapons.modernarsenal.ui.pintle"));
        ui.number(RADIUS).id("radius").label(Component.translatable("weapons.modernarsenal.ui.radius"))
                .valueTooltip(Component.translatable("weapons.modernarsenal.ui.radius.tooltip"))
                .range(0, MAX_RADIUS).format("%.1f").unit("px").command(SET_RADIUS);
        if (!rail) return;
        ui.number(ARC_CENTER).id("arc_center").label(Component.translatable("weapons.modernarsenal.ui.arc_center"))
                .valueTooltip(Component.translatable("weapons.modernarsenal.ui.arc_center.tooltip"))
                .range(-180, 180).format("%.0f").unit("°").command(SET_ARC_CENTER);
        ui.number(ARC_MIN).id("arc_min").label(Component.translatable("weapons.modernarsenal.ui.arc_min"))
                .valueTooltip(Component.translatable("weapons.modernarsenal.ui.arc.tooltip"))
                .range(-180, 0).format("%.0f").unit("°").command(SET_ARC_MIN);
        ui.number(ARC_MAX).id("arc_max").label(Component.translatable("weapons.modernarsenal.ui.arc_max"))
                .valueTooltip(Component.translatable("weapons.modernarsenal.ui.arc.tooltip"))
                .range(0, 180).format("%.0f").unit("°").command(SET_ARC_MAX);
    }

    /** Rate and acceleration of both drives, into the group being built. */
    public void drivesUi(UiSchema.Builder ui) {
        for (int i = 0; i < DRIVE_IDS.length; i++) {
            boolean accel = DRIVE_IDS[i].endsWith("accel");
            ui.number(DRIVE_KEYS.get(i)).id(DRIVE_IDS[i]).label(Component.translatable("weapons.modernarsenal.ui." + DRIVE_IDS[i]))
                    .valueTooltip(Component.translatable("weapons.modernarsenal.ui." + (accel ? "accel" : "rate") + ".tooltip"))
                    .range(0, DRIVE_MAX[i]).format("%.0f").unit(accel ? "°/s²" : "°/s").command(SET_DRIVES.get(i));
        }
    }

    /** Whether a sight the gun is linked to lays it, into the group being built. */
    public void followSightUi(UiSchema.Builder ui) {
        ui.toggle(FOLLOW_SIGHT).id("follow_sight").label(Component.translatable("weapons.modernarsenal.ui.follow_sight"))
                .valueTooltip(Component.translatable("weapons.modernarsenal.ui.follow_sight.tooltip")).command(SET_FOLLOW_SIGHT);
    }

    /** The profile's id: the chosen variant, or the block's default. */
    public ResourceLocation variant() {
        if (block().isEmpty()) return variant;
        // without a level (a gun read off a contraption) the chosen one cannot be checked and stands
        return variant != null && (level() == null || variants().contains(variant)) ? variant : block().get().defaultVariant();
    }

    /** Every profile this mount takes, by id. */
    public List<ResourceLocation> variants() {
        if (level() == null || block().isEmpty()) return List.of();
        return block().get().variants(level().registryAccess());
    }

    /**
     * Swaps to another variant of this mount: another gun with its own numbers and model. A belt box that does not
     * fit the new gun drops out.
     */
    public void setVariant(ResourceLocation next) {
        if (next == null || next.equals(variant())) return;
        variant = next;
        yawSpeed = pitchSpeed = swivelSpeed = 0;
        swivel = prevSwivel = 0;
        heat = 0;
        overheated = false;
        if (!magazine.isEmpty() && !MagazineItem.creative(magazine) && !fits(magazine)) {
            drop(magazine);
            magazine = ItemStack.EMPTY;
        }
        profile().ifPresent(p -> {
            targetYaw = p.clampYaw(targetYaw);
            targetPitch = p.clampPitch(targetPitch);
            yaw = prevYaw = p.clampYaw(yaw);
            pitch = prevPitch = p.clampPitch(pitch);
        });
        stateDirty.accept(VARIANT);
        syncGun();
    }

    public IItemHandler items() {
        return items;
    }

    public float yaw(float partialTick) {
        return prevYaw + Mth.wrapDegrees(yaw - prevYaw) * partialTick;
    }

    public float pitch(float partialTick) {
        return Mth.lerp(partialTick, prevPitch, pitch);
    }

    /** The gun's own turn on its carriage (rail mount), zero on other mounts. */
    public float swivel(float partialTick) {
        return Mth.lerp(partialTick, prevSwivel, swivel);
    }

    /** The yaw of the mount itself: the carriage on a rail, the whole mount elsewhere. */
    public float mountYaw(float partialTick) {
        return yaw(partialTick) - swivel(partialTick);
    }

    public float targetYaw() {
        return targetYaw;
    }

    public float targetPitch() {
        return targetPitch;
    }

    public float heat() {
        return heat;
    }

    public boolean overheated() {
        return overheated;
    }

    public int rounds() {
        return MagazineItem.rounds(magazine);
    }

    public boolean creativeMagazine() {
        return MagazineItem.creative(magazine);
    }

    public void setTarget(float yaw, float pitch) {
        profile().ifPresent(p -> {
            targetYaw = p.clampYaw(yaw);
            targetPitch = p.clampPitch(pitch);
        });
    }

    /** Turns the gun by this much at its next tick on top of its drives: a stabilizer taking out the body's turn. */
    public void stabilize(float yaw, float pitch) {
        holdYaw = yaw;
        holdPitch = pitch;
    }

    /** Marks the gun as steered by the client's own player from a sight, so the server's echo does not move it. */
    public void steerHere(boolean here) {
        steeredHere = here;
    }

    /**
     * The gun's orientation in the block space of its body, as a camera rotation (looks along -Z):
     * the facing, then yaw, then pitch. The models are drawn facing north along -Z.
     */
    public Quaternionf aim(float yaw, float pitch) {
        return aim(yaw, pitch, 1);
    }

    /** {@code partialTick} is for what carries the gun; the angles are taken as given. */
    public Quaternionf aim(float yaw, float pitch, float partialTick) {
        float yRot = entity.facing().toYRot() + yaw;
        return entity.turn(partialTick).rotateYXZ((float) Math.toRadians(180 - yRot), (float) Math.toRadians(pitch), 0);
    }

    /**
     * A point given in the gun's frame (from the pivot: x right, y up, -Z along the barrel), in the body's block
     * space. The pivot turns with the mount's yaw around the block centre, the point with the gun's yaw and pitch.
     */
    public Vec3 local(MachineGunProfile p, float mountYaw, float yaw, float pitch, Vec3 point) {
        return local(p, mountYaw, yaw, pitch, point, 1);
    }

    public Vec3 local(MachineGunProfile p, float mountYaw, float yaw, float pitch, Vec3 point, float partialTick) {
        Vec3 pivot = p.pivot().scale(1 / 16.0).subtract(0.5, 0.5, 0.5);
        Vector3f mount = aim(mountYaw, 0, partialTick).transform(new Vector3f((float) pivot.x, (float) pivot.y, (float) pivot.z));
        Vector3f gun = aim(yaw, pitch, partialTick).transform(new Vector3f((float) point.x, (float) point.y, (float) point.z));
        return entity.centerLocal(partialTick).add(mount.x + gun.x, mount.y + gun.y, mount.z + gun.z);
    }

    /** Yaw and pitch, degrees, that lay the barrel from its pivot on a world point; null without a profile. */
    public float[] anglesTo(Vec3 point) {
        MachineGunProfile p = profile().orElse(null);
        if (p == null) return null;
        Vec3 local = point;
        SubLevel body = Sable.HELPER.getContaining(level(), pos());
        if (body != null) local = body.logicalPose().transformPositionInverse(point);
        Vec3 d = local.subtract(local(p, yaw - swivel, yaw, 0, Vec3.ZERO)).normalize();
        Vector3f flat = entity.turn().conjugate().transform(new Vector3f((float) d.x, (float) d.y, (float) d.z));
        d = new Vec3(flat.x, Mth.clamp(flat.y, -1, 1), flat.z);
        float turn = (float) Math.toDegrees(Math.atan2(-d.x, -d.z));
        return new float[]{Mth.wrapDegrees(180 - turn - entity.facing().toYRot()), (float) Math.toDegrees(Math.asin(d.y))};
    }

    /** Runs this gun outside the level, in the given frame: it no longer syncs itself, see {@link #takeDirty()}. */
    public void carry(Frame frame) {
        this.frame = frame;
    }

    /** True once since the last call if the carried gun changed (rounds, boxes, heat) and should be saved. */
    public boolean takeDirty() {
        boolean was = dirty;
        dirty = false;
        return was;
    }

    // --- control ---

    /** False when someone else is steering the gun. */
    public boolean control(Player player, float yaw, float pitch, boolean fire) {
        return control(player.getUUID(), yaw, pitch, fire);
    }

    /** As {@link #control(Player, float, float, boolean)} for whoever steers it, a player at a sight included. */
    public boolean control(UUID who, float yaw, float pitch, boolean fire) {
        long now = level().getGameTime();
        if (operator != null && !operator.equals(who) && now - operatorTick <= CONTROL_TIMEOUT) return false;
        operator = who;
        operatorTick = now;
        setTarget(yaw, pitch);
        firing = fire;
        return true;
    }

    public void release(Player player) {
        release(player.getUUID());
    }

    /** True unless someone else is steering the gun. */
    public boolean free(UUID who) {
        return operator == null || operator.equals(who) || level().getGameTime() - operatorTick > CONTROL_TIMEOUT;
    }

    public void release(UUID who) {
        if (who.equals(operator)) {
            operator = null;
            firing = false;
        }
    }

    // --- tick ---

    public void tick() {
        prevYaw = yaw;
        prevPitch = pitch;
        prevSwivel = swivel;
        profile().ifPresent(p -> {
            if (holdYaw != 0 || holdPitch != 0) {
                yaw = p.clampYaw(yaw + holdYaw);
                pitch = p.clampPitch(pitch + holdPitch);
            }
            drive(p);
            if (level() != null && level().isClientSide) feed(p);
            if (level() instanceof ServerLevel server) serverTick(server, p);
        });
        holdYaw = holdPitch = 0;
    }

    private void feed(MachineGunProfile p) {
        prevBeltTravel = beltTravel;
        if (feedTicks <= 0) return;
        feedTicks--;
        beltTravel += p.rpm() / 1200.0;
    }

    /**
     * The drives turn the gun toward its target. On a rail the carriage rides the ring toward the target while the
     * gun swivels on it over the rest, so the swivel runs out as the carriage comes round.
     */
    private void drive(MachineGunProfile p) {
        float target = p.clampYaw(targetYaw);
        float[] mount = p.yaw().drive(yaw - swivel, yawSpeed, p.yaw().clamp(target));
        yawSpeed = mount[1];
        float[] turn = p.swivel().drive(swivel, swivelSpeed, p.swivel().clamp(Mth.wrapDegrees(target - mount[0])));
        swivel = turn[0];
        swivelSpeed = turn[1];
        yaw = p.yaw().full() ? Mth.wrapDegrees(mount[0] + swivel) : mount[0] + swivel;
        float[] tip = p.pitch().drive(pitch, pitchSpeed, p.clampPitch(targetPitch));
        pitch = tip[0];
        pitchSpeed = tip[1];
    }

    private void serverTick(ServerLevel level, MachineGunProfile p) {
        long now = level.getGameTime();
        if (operator != null && now - operatorTick > CONTROL_TIMEOUT) {
            operator = null;
            firing = false;
        }
        boolean wasHot = heat > 0;
        fireTick(level, p, firing || level.hasNeighborSignal(pos()));
        if ((operator != null || wasHot) && now % SYNC_INTERVAL == 0) syncGun();
    }

    /** One tick of the trigger: cooling, and the shots due at the profile's rate while held and not overheated. */
    public void fireTick(ServerLevel level, MachineGunProfile p, boolean trigger) {
        heat = Math.max(0, heat - p.cooling() / 20F);
        if (overheated && heat <= MachineGunProfile.HEAT_RESUME) overheated = false;

        double perTick = p.rpm() / 1200.0;
        if (trigger && !overheated) {
            shotCredit += perTick;
            while (shotCredit >= 1) {
                shotCredit -= 1;
                if (!shoot(level, p)) {
                    shotCredit = 0;
                    break;
                }
            }
        } else {
            // the first tick of a burst fires at once
            shotCredit = 1 - perTick;
        }
    }

    private boolean shoot(ServerLevel level, MachineGunProfile p) {
        if (!(magazine.getItem() instanceof MagazineItem box) || !box.fits(p.caliber()) || !MagazineItem.take(magazine)) {
            return false;
        }
        Quaternionf aim = aim(yaw, pitch);
        // spread as a gaussian cone, wider as the gun heats up
        double cone = Math.toRadians(p.spread()) * (1 + heat / MachineGunProfile.HEAT_LIMIT);
        Vector3f dir = aim.transform(new Vector3f(
                (float) (level.random.nextGaussian() * cone), (float) (level.random.nextGaussian() * cone), -1)).normalize();
        Vec3 muzzle = local(p, yaw - swivel, yaw, pitch, new Vec3(0, 0, -p.muzzle()));

        if (frame != null) {
            muzzle = frame.position(muzzle);
            dir = frame.direction(dir).normalize();
        } else {
            SubLevel body = Sable.HELPER.getContaining(level, pos());
            if (body != null) {
                muzzle = body.logicalPose().transformPosition(muzzle);
                new Quaternionf(body.logicalPose().orientation()).transform(dir);
            }
        }
        Player owner = operator == null ? null : level.getPlayerByUUID(operator);
        Vec3 velocity = new Vec3(dir.x, dir.y, dir.z).scale(p.speed());
        if (!Bullets.fire(level, p.round(), muzzle, velocity, p.damage(), p.breaking(), frame == null ? pos() : null, shots++ % TRACER_EVERY == 0, owner)) {
            if (!creativeMagazine()) magazine.setDamageValue(magazine.getDamageValue() - 1);
            return false;
        }
        Vec3 at = muzzle;
        BuiltInRegistries.SOUND_EVENT.getOptional(p.sound()).ifPresent(sound -> level.playSound(null, at.x, at.y,
                at.z, sound, SoundSource.BLOCKS, 4F, 0.95F + level.random.nextFloat() * 0.1F));
        heat += p.heatPerShot();
        if (heat >= MachineGunProfile.HEAT_LIMIT) overheated = true;
        if (rounds() <= 0) ejectMagazine();
        entity.setChanged();
        dirty = true;
        return true;
    }

    // --- magazine ---

    /** An empty box goes to the spent slot (for an arm or a funnel to take); if that is taken, it drops. */
    private void ejectMagazine() {
        if (spent.isEmpty()) spent = magazine;
        else drop(magazine);
        magazine = ItemStack.EMPTY;
        syncGun();
    }

    /** Puts the box in and returns the one that was in, or the box itself when it does not fit this gun. */
    public ItemStack swapMagazine(ItemStack box) {
        if (!fits(box)) return box;
        ItemStack old = magazine;
        magazine = box;
        syncGun();
        return old;
    }

    /** Takes the box out: the loaded one, or else the spent one. */
    public ItemStack takeMagazine() {
        ItemStack out = magazine.isEmpty() ? spent : magazine;
        if (magazine.isEmpty()) spent = ItemStack.EMPTY;
        else magazine = ItemStack.EMPTY;
        syncGun();
        return out;
    }

    private boolean fits(ItemStack stack) {
        return stack.getItem() instanceof MagazineItem box && MagazineItem.rounds(stack) > 0
                && profile().map(p -> box.fits(p.caliber())).orElse(false);
    }

    public List<ItemStack> contents() {
        return Stream.of(magazine, spent).filter(s -> !s.isEmpty()).toList();
    }

    public void dropContents() {
        drop(magazine);
        drop(spent);
        magazine = ItemStack.EMPTY;
        spent = ItemStack.EMPTY;
    }

    private void drop(ItemStack stack) {
        if (level() == null || stack.isEmpty()) return;
        Vec3 at = frame != null ? frame.position(Vec3.atCenterOf(pos())) : Vec3.atCenterOf(pos());
        Containers.dropItemStack(level(), at.x, at.y, at.z, stack);
    }

    /** Slot 0 takes a full box when empty and gives it back only once spent; slot 1 holds the spent box. */
    private final class Belt implements IItemHandler {

        @Override
        public int getSlots() {
            return 2;
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return slot == 0 ? magazine : spent;
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (slot != 0 || !magazine.isEmpty() || !fits(stack)) return stack;
            if (!simulate) {
                magazine = stack.copyWithCount(1);
                syncGun();
            }
            return stack.copyWithCount(stack.getCount() - 1);
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            ItemStack stack = slot == 0 ? magazine : spent;
            if (amount <= 0 || stack.isEmpty() || (slot == 0 && (creativeMagazine() || rounds() > 0))) return ItemStack.EMPTY;
            if (!simulate) {
                if (slot == 0) magazine = ItemStack.EMPTY;
                else spent = ItemStack.EMPTY;
                syncGun();
            }
            return stack;
        }

        @Override
        public int getSlotLimit(int slot) {
            return 1;
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return slot == 0 && fits(stack);
        }
    }

    // --- sync and save ---

    private void syncGun() {
        if (frame != null) {
            dirty = true;
            return;
        }
        entity.setChanged();
        if (level() != null && !level().isClientSide) send.run();
    }

    public void write(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putFloat("yaw", yaw);
        tag.putFloat("pitch", pitch);
        tag.putFloat("swivel", swivel);
        if (variant != null) tag.putString("variant", variant.toString());
        if (arcCenter != 0) tag.putFloat("arcCenter", arcCenter);
        if (!Float.isNaN(radius)) tag.putFloat("radius", radius);
        for (int i = 0; i < DRIVE_IDS.length; i++) if (!Float.isNaN(drives[i])) tag.putFloat(DRIVE_IDS[i], drives[i]);
        if (sensitivity != 1) tag.putFloat("sensitivity", sensitivity);
        if (!fittings.equals(Fittings.DEFAULT)) tag.putInt("fittings", fittings.bits());
        if (!followSight) tag.putBoolean("ignoreSight", true);
        if (!Float.isNaN(arcMin)) tag.putFloat("arcMin", arcMin);
        if (!Float.isNaN(arcMax)) tag.putFloat("arcMax", arcMax);
        tag.putFloat("targetYaw", targetYaw);
        tag.putFloat("targetPitch", targetPitch);
        tag.putFloat("heat", heat);
        tag.putBoolean("overheated", overheated);
        if (!magazine.isEmpty()) tag.put("magazine", magazine.save(registries));
        if (!spent.isEmpty()) tag.put("spent", spent.save(registries));
    }

    public void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        float syncedYaw = tag.getFloat("yaw");
        float syncedPitch = tag.getFloat("pitch");
        boolean fresh = !clientPacket;
        if (fresh || Math.abs(Mth.wrapDegrees(syncedYaw - yaw)) > SNAP || Math.abs(syncedPitch - pitch) > SNAP) {
            yaw = prevYaw = syncedYaw;
            pitch = prevPitch = syncedPitch;
            swivel = prevSwivel = tag.getFloat("swivel");
        }
        variant = tag.contains("variant") ? ResourceLocation.tryParse(tag.getString("variant")) : null;
        arcCenter = tag.getFloat("arcCenter");
        radius = tag.contains("radius") ? tag.getFloat("radius") : Float.NaN;
        for (int i = 0; i < DRIVE_IDS.length; i++) drives[i] = tag.contains(DRIVE_IDS[i]) ? tag.getFloat(DRIVE_IDS[i]) : Float.NaN;
        sensitivity = tag.contains("sensitivity") ? tag.getFloat("sensitivity") : 1;
        fittings = tag.contains("fittings") ? Fittings.of(tag.getInt("fittings")) : Fittings.DEFAULT;
        followSight = !tag.getBoolean("ignoreSight");
        arcMin = tag.contains("arcMin") ? tag.getFloat("arcMin") : Float.NaN;
        arcMax = tag.contains("arcMax") ? tag.getFloat("arcMax") : Float.NaN;
        if (fresh || !(steeredHere || localGunner.test(this))) {
            targetYaw = tag.getFloat("targetYaw");
            targetPitch = tag.getFloat("targetPitch");
        }
        // the server sends a hot gun every few ticks: hotter than last time means it is firing
        if (clientPacket && tag.getFloat("heat") > heat) feedTicks = SYNC_INTERVAL + 1;
        heat = tag.getFloat("heat");
        overheated = tag.getBoolean("overheated");
        magazine = tag.contains("magazine") ? ItemStack.parseOptional(registries, tag.getCompound("magazine")) : ItemStack.EMPTY;
        spent = tag.contains("spent") ? ItemStack.parseOptional(registries, tag.getCompound("spent")) : ItemStack.EMPTY;
    }
}
