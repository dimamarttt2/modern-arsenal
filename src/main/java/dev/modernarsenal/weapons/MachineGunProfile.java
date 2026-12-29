package dev.modernarsenal.weapons;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.modernarsenal.ModernArsenal;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;
import java.util.Optional;

/**
 * One real installation of a machine gun (gun + mount), from data/modernarsenal/modernarsenal/machine_gun/&lt;id&gt;.json.
 * A mount block takes any profile of its {@link #mount()} kind as a variant. A datapack registry, so the client has
 * the same sectors and drives for the gunner's own aiming. Angles in degrees, rates in degrees per second,
 * accelerations in degrees per second squared, speed in blocks per tick.
 *
 * @param model  models block/&lt;model&gt;_gun (yaw + pitch), _base (yaw of the mount) and optional _fixed (never turns)
 * @param swivel the gun's own turn on a carriage that rides a ring (rail mount); locked elsewhere
 * @param pivot  where the gun tips up and down, in model pixels (the models face north, barrel along -Z); its
 *               distance from the block centre is the radius the gun swings around the mount's axis
 * @param muzzle from the pivot to the muzzle along the barrel, blocks
 * @param sight  the gunner's eye in the gun's frame from the pivot (x right, y up, z back), blocks
 * @param damage damage to entities per hit; 0 keeps the round's own
 * @param breaking what a bullet does to blocks
 * @param reticle  the sight drawn when a man lays the gun by hand ({@code sights/<id>.json}); none is a plain cross
 */
public record MachineGunProfile(Mount mount, String model, String caliber, ResourceLocation round,
                                ResourceLocation sound, int rpm, float speed, float spread, float heatPerShot,
                                float cooling, Sector yaw, Sector pitch, Sector swivel, Vec3 pivot, float muzzle,
                                Vec3 sight, float damage, Bullets.Breaking breaking, Optional<ResourceLocation> reticle) {

    /** How the gun is carried: what the mount block of that kind does with it. */
    public enum Mount implements StringRepresentable {
        /** Locked to the main gun, laid with it. */
        COAX,
        /** Swings about one vertical axis: a pintle, a hatch ring mount, a commander's cupola. */
        PIVOT,
        /** A carriage rides a ring around the hatch, the gun swivels on the carriage. */
        RAIL,
        /** A powered remote weapon station, laid from a sight under armour. */
        STATION;

        public static final Codec<Mount> CODEC = StringRepresentable.fromEnum(Mount::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** Who may lay the gun: a man behind it, a sight it is linked to, or both. Set by the mount, not the variant. */
    public enum Control implements StringRepresentable {
        MANUAL, REMOTE, BOTH;

        public static final Codec<Control> CODEC = StringRepresentable.fromEnum(Control::values);

        public boolean manual() {
            return this != REMOTE;
        }

        public boolean remote() {
            return this != MANUAL;
        }

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** A turning range and its drive; min = max locks the axis. accel 0 reaches the rate at once. */
    public record Sector(float min, float max, float rate, float accel) {
        public static final Sector LOCKED = new Sector(0, 0, 0, 0);

        static final Codec<Sector> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.FLOAT.fieldOf("min").forGetter(Sector::min),
                Codec.FLOAT.fieldOf("max").forGetter(Sector::max),
                Codec.FLOAT.optionalFieldOf("rate", 0F).forGetter(Sector::rate),
                Codec.FLOAT.optionalFieldOf("accel", 0F).forGetter(Sector::accel)
        ).apply(i, Sector::new));

        public boolean full() {
            return max - min >= 360;
        }

        /** Keeps an angle in the sector; a full circle wraps instead of stopping. */
        public float clamp(float angle) {
            return full() ? Mth.wrapDegrees(angle) : Math.max(min, Math.min(max, angle));
        }

        /**
         * One tick of the drive from {@code angle} at {@code speed} (degrees per tick) toward {@code target}:
         * speeds up at accel and brakes in time to stop on the target. A limited sector never turns through its
         * dead zone. Returns {angle, speed}.
         */
        public float[] drive(float angle, float speed, float target) {
            float left = full() ? Mth.wrapDegrees(target - angle) : target - angle;
            float max = rate / 20F;
            if (accel <= 0) {
                float step = Math.abs(left) <= max ? left : Math.signum(left) * max;
                return new float[]{clamp(angle + step), step};
            }
            float a = accel / 400F;
            // the fastest speed that still stops on the target braking by a every tick
            float brake = a * ((float) Math.sqrt(0.25F + 2 * Math.abs(left) / a) - 0.5F);
            float want = Math.signum(left) * Math.min(max, brake);
            float next = speed + Mth.clamp(want - speed, -a, a);
            if (Math.abs(left) <= a && Math.abs(next) <= a) return new float[]{clamp(target), 0};
            return new float[]{clamp(angle + next), next};
        }
    }

    public static final ResourceKey<Registry<MachineGunProfile>> KEY =
            ResourceKey.createRegistryKey(ModernArsenal.id("machine_gun"));

    public static final Codec<MachineGunProfile> CODEC = RecordCodecBuilder.create(i -> i.group(
            RecordCodecBuilder.<Gun>mapCodec(j -> j.group(
                    Mount.CODEC.fieldOf("mount").forGetter(Gun::mount),
                    Codec.STRING.fieldOf("model").forGetter(Gun::model),
                    Codec.STRING.fieldOf("caliber").forGetter(Gun::caliber),
                    ResourceLocation.CODEC.fieldOf("round").forGetter(Gun::round),
                    ResourceLocation.CODEC.fieldOf("sound").forGetter(Gun::sound),
                    Codec.intRange(1, 3000).fieldOf("rpm").forGetter(Gun::rpm),
                    Codec.FLOAT.fieldOf("speed").forGetter(Gun::speed),
                    Codec.FLOAT.fieldOf("spread").forGetter(Gun::spread),
                    Codec.FLOAT.fieldOf("heat_per_shot").forGetter(Gun::heatPerShot),
                    Codec.FLOAT.fieldOf("cooling").forGetter(Gun::cooling)
            ).apply(j, Gun::new)).forGetter(Gun::of),
            Sector.CODEC.optionalFieldOf("yaw", Sector.LOCKED).forGetter(MachineGunProfile::yaw),
            Sector.CODEC.optionalFieldOf("pitch", Sector.LOCKED).forGetter(MachineGunProfile::pitch),
            Sector.CODEC.optionalFieldOf("swivel", Sector.LOCKED).forGetter(MachineGunProfile::swivel),
            Vec3.CODEC.fieldOf("pivot").forGetter(MachineGunProfile::pivot),
            Codec.FLOAT.fieldOf("muzzle").forGetter(MachineGunProfile::muzzle),
            Vec3.CODEC.optionalFieldOf("sight", Vec3.ZERO).forGetter(MachineGunProfile::sight),
            Codec.FLOAT.optionalFieldOf("damage", 0F).forGetter(MachineGunProfile::damage),
            Bullets.Breaking.CODEC.optionalFieldOf("block_breaking", Bullets.Breaking.RIFLE).forGetter(MachineGunProfile::breaking),
            ResourceLocation.CODEC.optionalFieldOf("reticle").forGetter(MachineGunProfile::reticle)
    ).apply(i, (g, yaw, pitch, swivel, pivot, muzzle, sight, damage, breaking, reticle) -> new MachineGunProfile(g.mount,
            g.model, g.caliber, g.round, g.sound, g.rpm, g.speed, g.spread, g.heatPerShot, g.cooling, yaw, pitch,
            swivel, pivot, muzzle, sight, damage, breaking, reticle)));

    /** The first half of the fields: a codec group holds at most 16. */
    private record Gun(Mount mount, String model, String caliber, ResourceLocation round,
                       ResourceLocation sound, int rpm, float speed, float spread, float heatPerShot, float cooling) {
        static Gun of(MachineGunProfile p) {
            return new Gun(p.mount, p.model, p.caliber, p.round, p.sound, p.rpm, p.speed, p.spread,
                    p.heatPerShot, p.cooling);
        }
    }

    /** Heat at which the gun stops, and down to which it has to cool before it fires again. */
    public static final float HEAT_LIMIT = 100;
    public static final float HEAT_RESUME = 40;

    public static Component name(ResourceLocation id) {
        return Component.translatable("weapons." + id.getNamespace() + ".variant." + id.getPath());
    }

    /**
     * The gun's total yaw on its mount: the carriage's sector widened by the swivel. The angle is first taken the
     * way round nearest the sector's middle, which may lie past 180 (a rail arc turned to the rear).
     */
    public float clampYaw(float angle) {
        if (yaw.full()) return Mth.wrapDegrees(angle);
        float min = yaw.min() + swivel.min();
        float max = yaw.max() + swivel.max();
        float middle = (min + max) / 2;
        return Mth.clamp(middle + Mth.wrapDegrees(angle - middle), min, max);
    }

    /** A remote station is laid only from a sight; every other mount by hand or from a sight. */
    public Control control() {
        return mount == Mount.STATION ? Control.REMOTE : Control.BOTH;
    }

    /** The same gun with another traverse, set on the mount itself (the arc of a rail). */
    public MachineGunProfile withYaw(Sector traverse) {
        return new MachineGunProfile(mount, model, caliber, round, sound, rpm, speed, spread, heatPerShot, cooling,
                traverse, pitch, swivel, pivot, muzzle, sight, damage, breaking, reticle);
    }

    /** The same gun with other drive rates and accelerations, degrees per second (squared). */
    public MachineGunProfile withDrives(float yawRate, float yawAccel, float pitchRate, float pitchAccel) {
        return new MachineGunProfile(mount, model, caliber, round, sound, rpm, speed, spread, heatPerShot, cooling,
                new Sector(yaw.min(), yaw.max(), yawRate, yawAccel), new Sector(pitch.min(), pitch.max(), pitchRate, pitchAccel),
                swivel, pivot, muzzle, sight, damage, breaking, reticle);
    }

    /** The same gun with its pivot moved, px in block space. */
    public MachineGunProfile withPivot(Vec3 at) {
        return new MachineGunProfile(mount, model, caliber, round, sound, rpm, speed, spread, heatPerShot, cooling,
                yaw, pitch, swivel, at, muzzle, sight, damage, breaking, reticle);
    }

    /** A rail or a pintle: the gun goes round the block's centre line at a radius the mount may set. */
    public boolean circles() {
        return mount == Mount.RAIL || mount == Mount.PIVOT;
    }

    /** How far the pivot stands from the block's vertical centre line, px: the radius of a rail's ring. */
    public double radius() {
        return Math.hypot(pivot.x - 8, pivot.z - 8);
    }

    public float clampPitch(float angle) {
        return pitch.clamp(angle);
    }

    /** Locked to the main gun: it only turns with what it stands on, nobody stands behind it. */
    public boolean coaxial() {
        return mount == Mount.COAX;
    }
}
