package dev.modernarsenal.weapons.atgm;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.weapons.navy.Hulls;
import dev.modernarsenal.weapons.navy.UnderwaterBlast;
import dev.modernarsenal.weapons.navy.Water;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.UUID;

/**
 * A torpedo ({@link AtgmType.Torpedo}): falls into the water, takes its depth and runs. A straight one takes its
 * course from the sight once, right after it is in the water, to meet a locked target; one with a seeker goes where
 * the sight shows until it hears a hull ahead, then homes on that. It goes off on a hit, or under a keel.
 */
public final class Torpedo extends AtgmMissile {

    private static final double GRAVITY = 0.04, AIR_DRAG = 0.99, BRAKE = 0.08;
    /** How steeply it dives and climbs to its depth, and how close to the surface and the bottom it keeps. */
    private static final double DIVE = 0.35, UNDER_SURFACE = 1, OVER_BOTTOM = 2;
    /** Ticks in the water a straight one waits for its course, and between two looks of a seeker. */
    private static final int AIMING = 40, LISTEN = 5;
    /** A hull that is not moving is heard at half the range, blocks a second. */
    private static final double SILENT = 0.6;

    /** The body it was launched from, never homed on. */
    private UUID own;
    private Vec3 course;
    private int swam;
    private UUID contact;
    private Vec3 contactAt;

    public Torpedo(EntityType<? extends Torpedo> type, Level level) {
        super(type, level);
    }

    Torpedo(ServerLevel level, AtgmType type, ItemStack round, Vec3 muzzle, Vec3 dir, Vec3 anchor) {
        super(Atgm.TORPEDO.get(), level, type, round, muzzle, dir, anchor);
        motor(COASTING);
        SubLevel body = Sable.HELPER.getContaining(level, BlockPos.containing(anchor));
        own = body == null ? null : body.getUniqueId();
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide && gas() && Water.at(level(), position())) wake();
    }

    private boolean gas() {
        return getItem().is(Atgm.STRAIGHT_TORPEDO.get())
                || getItem().is(Atgm.MODULAR_TORPEDO.get()) && !TorpedoItem.build(getItem()).electric();
    }

    /** How far a sonar hears it run, as a share of a gas torpedo. */
    public double noise() {
        return type().map(t -> t.torpedo().noise()).orElse(1.0);
    }

    /** Goes off where it is, if its fuse takes commands and it is armed. */
    boolean command(ServerLevel level) {
        AtgmType type = type().orElse(null);
        if (type == null || !type.torpedo().remote() || flown() <= type.torpedo().arm()) return false;
        detonate(level, type, position(), "on command");
        return true;
    }

    /** The bubbles of a gas engine: behind it and on the surface over it. An electric one leaves none. */
    private void wake() {
        Vec3 tail = position().subtract(heading().scale(2));
        double surface = Water.surface(level(), position());
        for (int i = 0; i < 4; i++) {
            double x = tail.x + random.nextGaussian() * 0.25, z = tail.z + random.nextGaussian() * 0.25;
            level().addAlwaysVisibleParticle(ParticleTypes.BUBBLE, x, tail.y, z, 0, 0.05, 0);
            level().addAlwaysVisibleParticle(ParticleTypes.FISHING, x, surface + 0.05, z, 0, 0.02, 0);
        }
    }

    @Override
    void expire(ServerLevel level) {
        discard();
    }

    @Override
    Vec3 fly(ServerLevel level, AtgmType type) {
        Vec3 at = position(), motion = getDeltaMovement();
        if (!Water.at(level, at)) return motion.scale(AIR_DRAG).add(0, -GRAVITY, 0);
        if (swam++ == 0) {
            speed = motion.length();
            course = flat(motion.horizontalDistanceSqr() > 1e-4 ? motion : heading());
            level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_SPLASH, SoundSource.BLOCKS, 2, 0.7f);
        }
        AtgmType.Torpedo kind = type.torpedo();
        speed += Mth.clamp(type.maxSpeed() - speed, -BRAKE, type.sustainAccel());
        double surface = Water.surface(level, at);
        AtgmScript.Order order = AtgmScript.of(getUUID(), level.getGameTime());
        Vec3 want = null;
        if (order != null) {
            speed = Math.min(speed, order.speed());
            want = order.point().subtract(at);
        } else if (kind.seekerRange() > 0) {
            want = home(level, kind, surface);
            if (want == null) Atgm.guide().target(level, getUUID()).ifPresent(t -> course = flat(mark(t).subtract(at)));
        } else if (swam <= AIMING) {
            Atgm.guide().target(level, getUUID()).ifPresent(t -> {
                course = flat(lead(new Atgm.Target(mark(t), t.velocity(), t.locked(), t.mark())));
                swam = AIMING + 1;
            });
        }
        if (want == null || want.lengthSqr() < 1e-6) {
            double depth = Math.min(surface - UNDER_SURFACE, Math.max(surface - kind.depth(), bottom(level, at) + OVER_BOTTOM));
            want = course.add(0, Mth.clamp((depth - at.y) * 0.15, -DIVE, DIVE), 0);
        } else {
            course = flat(want);
        }
        return turn(motion.normalize(), want.normalize(), type.maxG() * G / Math.max(speed, 0.1)).scale(speed);
    }

    private static Vec3 mark(Atgm.Target target) {
        return target.mark() != null ? target.mark() : target.point();
    }

    /** The level way of {@code v}; the course as it is when there is none. */
    private Vec3 flat(Vec3 v) {
        Vec3 level = new Vec3(v.x, 0, v.z);
        return level.lengthSqr() < 1e-6 ? course == null ? new Vec3(0, 0, 1) : course : level.normalize();
    }

    private static double bottom(ServerLevel level, Vec3 at) {
        BlockPos pos = BlockPos.containing(at);
        for (int i = 1; i <= OVER_BOTTOM + 1; i++) if (level.getBlockState(pos.below(i)).blocksMotion()) return pos.getY() - i + 1;
        return Double.NEGATIVE_INFINITY;
    }

    /** The way to meet the hull it hears, null while there is none. */
    private Vec3 home(ServerLevel level, AtgmType.Torpedo kind, double surface) {
        if (flown() > kind.arm() && swam % LISTEN == 0) {
            SubLevel heard = listen(level, kind);
            UUID now = heard == null ? null : heard.getUniqueId();
            if (now == null || !now.equals(contact)) contactAt = null;
            contact = now;
        }
        SubLevel hull = contact == null ? null : SubLevelContainer.getContainer(level).getSubLevel(contact);
        if (hull == null || hull.isRemoved()) return null;
        AABB box = hull.boundingBox().toMojang();
        Vec3 centre = box.getCenter();
        Vec3 motion = contactAt == null ? Vec3.ZERO : centre.subtract(contactAt);
        contactAt = centre;
        // the part of the hull under water; one that draws too little is passed under, for the fuse
        double top = Math.min(surface - UNDER_SURFACE, box.maxY - 0.5), y = Math.min(top, Math.max(box.minY + 0.5, surface - kind.depth()));
        return lead(new Atgm.Target(new Vec3(centre.x, y, centre.z), motion, true, null));
    }

    /** The nearest hull in the water ahead, not its own ship and not behind land. */
    private SubLevel listen(ServerLevel level, AtgmType.Torpedo kind) {
        Vec3 at = position(), nose = heading();
        return Hulls.near(level, at, kind.seekerRange(), own).stream().filter(h -> {
            Vec3 way = h.mark().subtract(at);
            boolean heard = h.body().getUniqueId().equals(contact) || h.speed() > SILENT;
            return way.length() < kind.seekerRange() * (heard ? 1 : 0.5) && way.normalize().dot(nose) > kind.seekerCos();
        }).sorted(Comparator.comparingDouble(h -> h.mark().distanceToSqr(at))).filter(h -> Water.open(level, at, h.mark()))
                .findFirst().map(Hulls.Hull::body).orElse(null);
    }

    /** Launched from this body or one joined to it. */
    public boolean from(UUID body) {
        return own != null && own.equals(body);
    }

    @Override
    boolean hit(ServerLevel level, AtgmType type, Vec3 from, Vec3 to, boolean above) {
        AtgmType.Torpedo kind = type.torpedo();
        BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        boolean armed = flown() > kind.arm();
        if (hit.getType() != HitResult.Type.MISS) {
            Vec3 at = toWorld(level, hit);
            if (armed) detonate(level, type, at, "into a block");
            else {
                level.playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 1, 0.6f);
                discard();
            }
            return true;
        }
        if (!armed || kind.fuse() <= 0 || !Water.at(level, to)) return false;
        BlockHitResult keel = level.clip(new ClipContext(to, to.add(0, kind.fuse(), 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        SubLevel hull = keel.getType() == HitResult.Type.MISS ? null : Sable.HELPER.getContaining(level, keel.getBlockPos());
        if (hull == null || Hulls.joined(hull, own)) return false;
        detonate(level, type, to, "under a keel");
        return true;
    }

    private void detonate(ServerLevel level, AtgmType type, Vec3 at, String how) {
        ModernArsenal.LOGGER.debug("[navy] {} went off {} after {} blocks", type.id(), how, Math.round(flown()));
        discard();
        UnderwaterBlast.detonate(level, this, at, type.torpedo().charge());
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("Swam", swam);
        if (own != null) tag.putUUID("Own", own);
        if (course != null) {
            tag.putDouble("CourseX", course.x);
            tag.putDouble("CourseZ", course.z);
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        swam = tag.getInt("Swam");
        own = tag.hasUUID("Own") ? tag.getUUID("Own") : null;
        course = tag.contains("CourseX") ? new Vec3(tag.getDouble("CourseX"), 0, tag.getDouble("CourseZ")) : null;
    }
}
