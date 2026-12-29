package dev.modernarsenal.weapons.atgm;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.armor.ArmorRegistries;
import dev.modernarsenal.fx.Blast;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A shaped charge going off: a blast where it hit, and a jet that goes on along {@code dir}, from one Sable body to
 * the next. The jet is spent on the blocks it passes, by their armour toughness times the length it goes through each;
 * a block it gets all the way through is gone, the one it stops in stays. Where it comes out behind armour it bursts.
 */
final class AtgmWarhead {

    private static final double STEP = 0.05;
    /** Least length counted through a block, so a clipped corner is not free. */
    private static final double MIN_LENGTH = 0.25;
    private static final double MAX_LENGTH = 24;
    /** How far the jet carries through air, and the gap behind armour that counts as the inside of a vehicle. */
    private static final double AIR = 6, INSIDE = 0.4;
    /** Toughness the jet has to go through for the burst behind it. */
    private static final double ARMOUR = 5;
    /** Damage the jet does to a living being on its path (was 60). */
    private static final float JET_DAMAGE = 120;

    private AtgmWarhead() {}

    /**
     * The warhead of {@code missile} goes off: {@code charge} is where it is then, {@code at} what its jet meets first
     * (both in the world), {@code toughness} what the jet can go through, {@code how} what set it off, for the log.
     */
    static void burst(ServerLevel level, AtgmMissile missile, Vec3 charge, Vec3 at, Vec3 dir, double toughness, String how) {
        String name = missile.typeId().map(Object::toString).orElse("?");
        float blast = missile.typeId().flatMap(Atgm::type).map(AtgmType::blast).orElse(1.5f);
        missile.discard();
        level.explode(missile, at.x, at.y, at.z, blast, Level.ExplosionInteraction.TNT);
        Vec3 end = pierce(level, missile, at, dir, toughness, blast, name + " " + how);
        // farther than the game shows its explosions: a missile is watched through a sight
        Blast.jet(level, charge, end);
    }

    /** Runs the jet and returns where it ended. */
    private static Vec3 pierce(ServerLevel level, AtgmMissile missile, Vec3 at, Vec3 dir, double toughness, float blast, String what) {
        double left = toughness;
        double armour = 0;
        List<String> pierced = new ArrayList<>();
        String stop = "spent in the air";
        Vec3 last = at.add(dir.scale(MAX_LENGTH));
        Vec3 p = at.subtract(dir.scale(STEP));
        Vec3 inside = null;
        Vec3 behind = null;
        Vec3 end;
        while (true) {
            BlockHitResult hit = level.clip(new ClipContext(p, last, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, missile));
            BlockPos pos = hit.getBlockPos();
            SubLevel body = hit.getType() == HitResult.Type.MISS ? null : Sable.HELPER.getContaining(level, pos);
            Vec3 enter = body == null ? hit.getLocation() : body.logicalPose().transformPosition(hit.getLocation());
            double gap = hit.getType() == HitResult.Type.MISS ? Double.MAX_VALUE : enter.distanceTo(p);
            if (inside == null && armour >= ARMOUR && gap > INSIDE) inside = p.add(dir.scale(INSIDE / 2));
            if (gap > AIR || p.distanceTo(at) > MAX_LENGTH - AIR) {
                end = p.add(dir.scale(Math.min(gap, AIR)));
                break;
            }
            double length = through(hit.getLocation(), body == null ? dir : body.logicalPose().transformNormalInverse(dir), pos);
            Vec3 exit = enter.add(dir.scale(length + 1e-3));
            BlockState state = level.getBlockState(pos);
            // the colliders of reactive armour are not armour: the elements themselves were met before the jet
            if (state.is(ArmorRegistries.ERA_COLLIDER.get())) {
                p = exit;
                continue;
            }
            double cost = Atgm.toughness(level, state, pos) * Math.max(length, MIN_LENGTH);
            String block = BuiltInRegistries.BLOCK.getKey(state.getBlock()) + " " + number(cost);
            if (cost > left || state.getDestroySpeed(level, pos) < 0 || !level.destroyBlock(pos, false, missile)) {
                stop = "stopped by " + block + " with " + number(left) + " left";
                end = enter.add(dir.scale(length * Math.min(1, left / Math.max(cost, 1e-6))));
                break;
            }
            left -= cost;
            armour += cost;
            pierced.add(block);
            p = exit;
            if (behind == null && armour >= ARMOUR) behind = p;
        }
        // a vehicle packed solid has no gap: it bursts right behind the armour
        if (inside == null) inside = behind;
        if (inside != null) level.explode(missile, inside.x, inside.y, inside.z, blast, Level.ExplosionInteraction.TNT);
        int hurt = 0;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, end).inflate(1))) {
            AABB box = e.getBoundingBox().inflate(0.4);
            if (!box.contains(at) && box.clip(at, end).isEmpty()) continue;
            if (e.hurt(level.damageSources().explosion(missile, missile.getOwner()), JET_DAMAGE)) hurt++;
        }
        ModernArsenal.LOGGER.debug("[atgm] {} at {}: jet {}, pierced {} {}, {}, burst inside {}, hurt {}", what, at(at), number(toughness),
                pierced.size(), pierced, stop, inside == null ? "no" : at(inside), hurt);
        return end;
    }

    /** How far a ray entering the block's cell at {@code from} goes in it, in the block's own space. */
    private static double through(Vec3 from, Vec3 dir, BlockPos pos) {
        double t = STEP / 2;
        while (t < 2 && BlockPos.containing(from.add(dir.scale(t))).equals(pos)) t += STEP;
        return t;
    }

    static String at(Vec3 v) {
        return String.format(Locale.ROOT, "(%.1f, %.1f, %.1f)", v.x, v.y, v.z);
    }

    private static String number(double v) {
        return String.format(Locale.ROOT, "%.1f", v);
    }
}
