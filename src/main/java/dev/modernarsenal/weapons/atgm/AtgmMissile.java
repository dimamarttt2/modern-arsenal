package dev.modernarsenal.weapons.atgm;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.armor.era.EraHits;
import dev.modernarsenal.armor.era.EraNodeBlockEntity;
import dev.modernarsenal.core.era.Threat;
import dev.modernarsenal.core.motion.Playback;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import org.joml.Vector3f;

import java.util.Optional;
import java.util.UUID;

/**
 * A guided missile in flight. Each server tick it asks the guidance where to go, leads that point by its motion and
 * turns toward it no harder than its {@link AtgmType#maxG}; without a point it flies on. It meets reactive armour
 * first, then entities and blocks (on Sable bodies too: Sable's clip finds their blocks), and goes off at the first.
 */
public class AtgmMissile extends Projectile implements ItemSupplier {

    private static final EntityDataAccessor<ItemStack> ROUND = SynchedEntityData.defineId(AtgmMissile.class, EntityDataSerializers.ITEM_STACK);
    /** Where the command wire leaves the tube: a block, in its Sable body's space if on one, and the way from its corner. */
    private static final EntityDataAccessor<Optional<BlockPos>> WIRE = SynchedEntityData.defineId(AtgmMissile.class, EntityDataSerializers.OPTIONAL_BLOCK_POS);
    private static final EntityDataAccessor<Vector3f> WIRE_AT = SynchedEntityData.defineId(AtgmMissile.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Byte> MOTOR = SynchedEntityData.defineId(AtgmMissile.class, EntityDataSerializers.BYTE);
    /** What {@link #motor} says: burnt out, sustaining, boosting. */
    public static final int COASTING = 0, SUSTAIN = 1, BOOST = 2;
    /** Blocks per tick squared one g is, at 20 ticks a second and a block a metre. */
    static final double G = 9.81 / 400;
    /** After the motors: the share of speed kept a tick, and the fall. */
    private static final double GLIDE = 0.99, FALL = 0.04;
    /** Damage a direct hit does to the entity it meets before the warhead goes off (was 30). */
    private static final float DIRECT_DAMAGE = 80;

    private ResourceLocation typeId;
    private int age;
    double speed;
    /** Blocks flown so far. */
    private double flown;
    /** Where the guidance sends it this tick, null without guidance. */
    private Atgm.Target target;
    private boolean passed;
    /** Sable body a fire-and-forget missile follows, and the locked point in its block space; null before the lock. */
    private UUID lockedBody;
    private Vec3 lockedPoint;
    /** Fixed world point a fire-and-forget missile without a body lock flies to; null before it is taken. */
    private Vec3 pointTarget;
    /** Where a fire-and-forget missile began its arch over a target, at the height it left; null before it is taken. */
    private Vec3 arcStart;
    /** The locked point's last world position and speed, blocks a tick. */
    private Vec3 lastPoint;
    private Vec3 lockMotion = Vec3.ZERO;
    /** The client's: the server's positions, shown evenly. */
    private Playback playback;

    public AtgmMissile(EntityType<? extends AtgmMissile> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    AtgmMissile(EntityType<? extends AtgmMissile> entity, ServerLevel level, AtgmType type, ItemStack round, Vec3 muzzle, Vec3 dir, Vec3 anchor) {
        this(entity, level);
        typeId = type.id();
        speed = type.launchSpeed();
        entityData.set(ROUND, round.copyWithCount(1));
        if (type.wire()) {
            BlockPos block = BlockPos.containing(anchor);
            entityData.set(WIRE, Optional.of(block));
            entityData.set(WIRE_AT, anchor.subtract(Vec3.atLowerCornerOf(block)).toVector3f());
        }
        setPos(muzzle);
        setDeltaMovement(dir.scale(speed));
        entityData.set(MOTOR, (byte) BOOST);
        face(dir);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(ROUND, ItemStack.EMPTY);
        builder.define(MOTOR, (byte) SUSTAIN);
        builder.define(WIRE, Optional.empty());
        builder.define(WIRE_AT, new Vector3f());
    }

    /** The point of the launcher's block space the command wire runs from, empty for a missile without a wire. */
    public Optional<Vec3> wireAnchor() {
        return entityData.get(WIRE).map(block -> Vec3.atLowerCornerOf(block).add(new Vec3(entityData.get(WIRE_AT))));
    }

    /** What the engine does, for the client's flame, smoke and sound. */
    public int motor() {
        return entityData.get(MOTOR);
    }

    void motor(int motor) {
        entityData.set(MOTOR, (byte) motor);
    }

    double flown() {
        return flown;
    }

    /** The way the nose points. */
    public Vec3 heading() {
        return heading(1);
    }

    public Vec3 heading(float partial) {
        double yaw = yaw(partial) * Mth.DEG_TO_RAD, pitch = Mth.lerp(partial, xRotO, getXRot()) * Mth.DEG_TO_RAD;
        return new Vec3(Math.sin(yaw) * Math.cos(pitch), Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
    }

    public float yaw(float partial) {
        return Mth.rotLerp(partial, yRotO, getYRot());
    }

    /** Guided by a laser beam from its sight. */
    public boolean laser() {
        return typeId != null && Atgm.type(typeId).map(AtgmType::laser).orElse(false);
    }

    Optional<ResourceLocation> typeId() {
        return Optional.ofNullable(typeId);
    }

    /** Its kind, as its round was built. */
    Optional<AtgmType> type() {
        return typeId == null ? Optional.empty() : Atgm.type(typeId).map(t -> t.of(getItem()));
    }

    @Override
    public ItemStack getItem() {
        return entityData.get(ROUND);
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) {
            if (playback != null) show(playback.next());
            return;
        }
        AtgmType type = type().orElse(null);
        if (type == null) {
            discard();
            return;
        }
        if (++age > type.lifeTicks()) {
            expire(level);
            return;
        }
        Vec3 velocity = fly(level, type);
        Vec3 from = position();
        Vec3 to = from.add(velocity);
        flown += velocity.length();
        if (!type.fireAndForget() && type.overfly() > 0 && flown > type.armDistance() && fireDown(level, type, from, to)) return;
        if (hit(level, type, from, to, false)) return;
        setDeltaMovement(velocity);
        setPos(to);
        face(velocity);
    }

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        if (playback == null) playback = new Playback(getX(), getY(), getZ());
        playback.add(x, y, z);
    }

    /** The nose follows the way it goes: the angles the server sends come in steps of over a degree. */
    private void show(double[] at) {
        Vec3 to = new Vec3(at[0], at[1], at[2]), way = to.subtract(position());
        setPos(to);
        if (way.lengthSqr() > 1e-4) face(way);
    }

    void expire(ServerLevel level) {
        AtgmWarhead.burst(level, this, position(), position(), getDeltaMovement().normalize(), 0, "ran out of time");
    }

    /** A top-attack missile over a vehicle goes off down into its roof, unless it runs into something before that. */
    private boolean fireDown(ServerLevel level, AtgmType type, Vec3 from, Vec3 to) {
        Optional<AtgmOverfly.Shot> shot = AtgmOverfly.over(level, this, from, to, target);
        if (shot.isEmpty()) return false;
        Vec3 at = shot.get().at();
        if (hit(level, type, from, at, false)) return true;
        setPos(at);
        boolean off = false;
        for (Vec3 aim : shot.get().aims()) off |= hit(level, type, at, aim, true);
        if (!off) setPos(from);
        return off;
    }

    /** How far it goes this tick. */
    Vec3 fly(ServerLevel level, AtgmType type) {
        Vec3 dir = getDeltaMovement().normalize();
        if (age <= type.boostTicks()) speed += type.boostAccel();
        else if (age <= type.sustainTicks()) speed += type.sustainAccel();
        speed = Math.min(speed, type.maxSpeed());
        entityData.set(MOTOR, (byte) (age <= type.boostTicks() ? BOOST : age <= type.sustainTicks() ? SUSTAIN : COASTING));
        AtgmScript.Order order = AtgmScript.of(getUUID(), level.getGameTime());
        Atgm.Target guided = order == null ? Atgm.guide().target(level, getUUID()).orElse(null) : null;
        target = type.fireAndForget() && order == null ? follow(level, guided) : guided;
        if (order != null) {
            speed = Math.min(speed, order.speed());
            dir = turn(dir, order.point().subtract(position()).normalize(), type.maxG() * G / Math.max(speed, 0.1));
        } else if (type.fireAndForget() && target != null) {
            // a top-attack one follows its arch, a direct one flies at the target itself
            Atgm.Target aim = target;
            if (type.overfly() > 0) {
                if (arcStart == null) arcStart = position();
                aim = AtgmOverfly.arc(level, type, target, arcStart, position());
            }
            dir = turn(dir, lead(aim), type.maxG() * G / Math.max(speed, 0.1));
        } else if (target != null) {
            Vec3 want = lead(type.overfly() > 0 ? AtgmOverfly.above(level, type, target) : target);
            // one that has flown over its target without going off does not turn back
            if (type.overfly() == 0 || want.dot(dir) > 0) dir = turn(dir, want, type.maxG() * G / Math.max(speed, 0.1));
            else if (!passed && target.point().subtract(position()).multiply(1, 0, 1).length() > 2 * speed) {
                passed = true;
                ModernArsenal.LOGGER.debug("[atgm] {} passed its target {} at {} without going off, {} blocks flown", type.id(),
                        AtgmWarhead.at(target.point()), AtgmWarhead.at(position()), Math.round(flown));
            }
        }
        Vec3 velocity = dir.scale(speed);
        if (age > Math.max(type.boostTicks(), type.sustainTicks())) {
            velocity = velocity.scale(GLIDE).add(0, -FALL, 0);
            speed = velocity.length();
        }
        return velocity;
    }

    /**
     * A fire-and-forget missile's target, taken on first guidance: a lock remembers the Sable body and the point in
     * its block space, after that the point follows the body alone without the sight; a plain point is remembered in
     * the world and stays fixed. Without a target yet there is nothing to follow.
     */
    private Atgm.Target follow(ServerLevel level, Atgm.Target guided) {
        if (lockedBody == null && pointTarget == null) {
            if (guided == null) return null;
            arcStart = position();
            Vec3 mark = guided.mark() != null ? guided.mark() : guided.point();
            if (guided.locked()) {
                SubLevel body = bodyAt(level, guided.point());
                if (body != null) {
                    lockedBody = body.getUniqueId();
                    lockedPoint = body.logicalPose().transformPositionInverse(guided.point());
                    lastPoint = null;
                    lockMotion = Vec3.ZERO;
                } else {
                    pointTarget = mark;
                }
            } else {
                pointTarget = mark;
            }
            if (pointTarget != null) return new Atgm.Target(pointTarget, Vec3.ZERO, false, pointTarget);
        }
        if (lockedBody == null) {
            return pointTarget == null ? null : new Atgm.Target(pointTarget, Vec3.ZERO, false, pointTarget);
        }
        SubLevel body = SubLevelContainer.getContainer(level).getSubLevel(lockedBody);
        if (body == null || body.isRemoved()) {
            lastPoint = null;
            lockMotion = Vec3.ZERO;
            return null;
        }
        Vec3 point = body.logicalPose().transformPosition(lockedPoint);
        if (lastPoint != null) lockMotion = point.subtract(lastPoint);
        lastPoint = point;
        return new Atgm.Target(point, lockMotion, true, point);
    }

    /** The Sable body holding {@code point}, null for none. */
    private static SubLevel bodyAt(ServerLevel level, Vec3 point) {
        for (SubLevel body : SubLevelContainer.getContainer(level).getAllSubLevels()) {
            if (!body.isRemoved() && body.boundingBox().toMojang().inflate(1).contains(point)) return body;
        }
        return null;
    }

    /** The point to fly at to meet a target moving on as it does now. */
    Vec3 lead(Atgm.Target target) {
        Vec3 aim = target.point();
        for (int i = 0; i < 2; i++) {
            double ticks = aim.distanceTo(position()) / Math.max(speed, 0.1);
            aim = target.point().add(target.velocity().scale(ticks));
        }
        return aim.subtract(position()).normalize();
    }

    /** {@code dir} turned toward {@code want} by at most {@code max} radians. */
    static Vec3 turn(Vec3 dir, Vec3 want, double max) {
        double cos = Mth.clamp(dir.dot(want), -1, 1);
        if (Math.acos(cos) <= max) return want;
        Vec3 side = want.subtract(dir.scale(cos));
        if (side.lengthSqr() < 1e-10) side = dir.cross(new Vec3(0, 1, 0)).lengthSqr() > 1e-6 ? dir.cross(new Vec3(0, 1, 0)) : new Vec3(1, 0, 0);
        return dir.scale(Math.cos(max)).add(side.normalize().scale(Math.sin(max))).normalize();
    }

    /**
     * What the missile meets on {@code from → to}: reactive armour, an entity or a block; true if it went off. With
     * {@code above} it goes off at {@code from} already, its jet flying the rest.
     */
    boolean hit(ServerLevel level, AtgmType type, Vec3 from, Vec3 to, boolean above) {
        Vec3 dir = to.subtract(from).normalize();
        String how = above ? "from above into " : "into ";
        double pen = type.penetrationMm() / Atgm.MM_PER_TOUGHNESS;
        if (EraNodeBlockEntity.any(level)) {
            Optional<EraHits.Pick> era = EraHits.pick(level, from, to, 0, true);
            if (era.isPresent()) {
                Threat threat = new Threat(type.tandem() ? Threat.Kind.HEAT_TANDEM : Threat.Kind.HEAT, 8 * speed);
                double left = Math.min(1, EraHits.strike(level, from, to, threat));
                Vec3 at = era.get().world();
                AtgmWarhead.burst(level, this, above ? from : at, at, dir, pen * left, how + "reactive armour");
                return true;
            }
        }
        BlockHitResult block = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Vec3 blockWorld = block.getType() == HitResult.Type.MISS ? to : toWorld(level, block);
        EntityHitResult entity = ProjectileUtil.getEntityHitResult(level, this, from, blockWorld,
                getBoundingBox().expandTowards(to.subtract(from)).inflate(1), this::canHitEntity);
        if (entity != null) {
            Entity victim = entity.getEntity();
            victim.hurt(damageSources().explosion(this, getOwner()), DIRECT_DAMAGE);
            Vec3 at = entity.getLocation();
            AtgmWarhead.burst(level, this, above ? from : at, at, dir, pen, how + victim.getType().toShortString());
            return true;
        }
        if (block.getType() == HitResult.Type.MISS) return false;
        AtgmWarhead.burst(level, this, above ? from : blockWorld, blockWorld, dir, pen, how + "a block");
        return true;
    }

    static Vec3 toWorld(ServerLevel level, BlockHitResult hit) {
        // by the block, not the point: a point on its face may lie outside the body's plot
        SubLevel body = Sable.HELPER.getContaining(level, hit.getBlockPos());
        return body == null ? hit.getLocation() : body.logicalPose().transformPosition(hit.getLocation());
    }

    @Override
    public void remove(RemovalReason reason) {
        super.remove(reason);
        if (!level().isClientSide && reason.shouldDestroy()) Atgm.gone(getUUID());
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        return super.canHitEntity(target) && target != getOwner() && !(target instanceof AtgmMissile);
    }

    private void face(Vec3 dir) {
        setYRot((float) (Mth.atan2(dir.x, dir.z) * Mth.RAD_TO_DEG));
        setXRot((float) (Mth.atan2(dir.y, dir.horizontalDistance()) * Mth.RAD_TO_DEG));
    }

    /** The client's copy of a missile too far for an entity is told what it is. */
    public void round(ItemStack round) {
        entityData.set(ROUND, round);
    }

    /** Farther than this the far shells' renderer draws it, never thinner than a few pixels. */
    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 96 * 96;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (typeId != null) tag.putString("Type", typeId.toString());
        tag.putInt("Age", age);
        tag.putDouble("Speed", speed);
        tag.putDouble("Flown", flown);
        if (lockedBody != null && lockedPoint != null) {
            tag.putUUID("LockBody", lockedBody);
            tag.putDouble("LockX", lockedPoint.x);
            tag.putDouble("LockY", lockedPoint.y);
            tag.putDouble("LockZ", lockedPoint.z);
        }
        if (pointTarget != null) {
            tag.putDouble("PointX", pointTarget.x);
            tag.putDouble("PointY", pointTarget.y);
            tag.putDouble("PointZ", pointTarget.z);
        }
        if (arcStart != null) {
            tag.putDouble("ArcX", arcStart.x);
            tag.putDouble("ArcY", arcStart.y);
            tag.putDouble("ArcZ", arcStart.z);
        }
        HolderLookup.Provider registries = registryAccess();
        if (!getItem().isEmpty()) tag.put("Round", getItem().save(registries));
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        typeId = ResourceLocation.tryParse(tag.getString("Type"));
        age = tag.getInt("Age");
        speed = tag.getDouble("Speed");
        flown = tag.getDouble("Flown");
        lockedBody = tag.hasUUID("LockBody") ? tag.getUUID("LockBody") : null;
        lockedPoint = lockedBody == null ? null : new Vec3(tag.getDouble("LockX"), tag.getDouble("LockY"), tag.getDouble("LockZ"));
        pointTarget = tag.contains("PointX") ? new Vec3(tag.getDouble("PointX"), tag.getDouble("PointY"), tag.getDouble("PointZ")) : null;
        arcStart = tag.contains("ArcX") ? new Vec3(tag.getDouble("ArcX"), tag.getDouble("ArcY"), tag.getDouble("ArcZ")) : null;
        lastPoint = null;
        lockMotion = Vec3.ZERO;
        entityData.set(ROUND, ItemStack.parseOptional(registryAccess(), tag.getCompound("Round")));
    }
}
