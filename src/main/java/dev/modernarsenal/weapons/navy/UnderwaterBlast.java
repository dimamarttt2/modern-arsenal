package dev.modernarsenal.weapons.navy;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.armor.ArmorRegistries;
import dev.modernarsenal.weapons.atgm.Atgm;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * A charge going off in water. The game's own explosion does nothing there: water takes its rays, and Sable looks for
 * a body only where the world has air. This one opens each hull in reach from the nearest block on: a block tougher
 * than the pressure at its distance stands, the rest are gone until the energy is spent, all at once and without
 * drops, so that a hit does not stall the server.
 */
public final class UnderwaterBlast {

    /**
     * @param pressure armour toughness that gives way right at the charge, none at {@code radius}
     * @param energy   toughness of all the blocks a hull loses at most
     */
    public record Charge(double radius, double pressure, double energy) {}

    /** Speed the blow gives a hull at most, blocks a second: 2 g in a tick, sable-g-limit allows 3. */
    private static final double MAX_KICK = 1;
    /** Impulse for a unit of energy. */
    private static final double PUSH = 6;
    /** What even a block without toughness takes. */
    private static final double LEAST = 0.5;
    private static final float HURT = 60;
    private static final double SEEN = 512;
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    public static void detonate(ServerLevel level, Entity source, Vec3 at, Charge charge) {
        boolean wet = Water.at(level, at);
        double surface = wet ? Water.surface(level, at) : at.y;
        AABB reach = AABB.ofSize(at, 2 * charge.radius, 2 * charge.radius, 2 * charge.radius);
        int broken = breach(level, source, null, at, charge, surface);
        int hulls = 0;
        for (SubLevel body : List.copyOf(SubLevelContainer.getContainer(level).getAllSubLevels())) {
            if (body.isRemoved() || !body.boundingBox().toMojang().intersects(reach)) continue;
            int lost = breach(level, source, body, body.logicalPose().transformPositionInverse(at), charge, surface);
            broken += lost;
            if (lost > 0) hulls++;
        }
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, reach)) {
            double near = 1 - e.getBoundingBox().getCenter().distanceTo(at) / charge.radius;
            if (near > 0) e.hurt(level.damageSources().explosion(source, null), (float) (HURT * near));
        }
        show(level, at, surface, wet);
        ModernArsenal.LOGGER.debug("[navy] blast at {}, {} blocks gone, {} hulls opened", at, broken, hulls);
    }

    /** Opens one body, or the world's own blocks without one; {@code at} is in its space. Returns the blocks gone. */
    private static int breach(ServerLevel level, Entity source, @Nullable SubLevel body, Vec3 at, Charge charge, double surface) {
        record Cell(BlockPos pos, double distance) {}
        List<Cell> cells = new ArrayList<>();
        double r = charge.radius;
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(at.subtract(r, r, r)), BlockPos.containing(at.add(r, r, r)))) {
            BlockState state = level.getBlockState(pos);
            if (state.isAir() || state.getDestroySpeed(level, pos) < 0 || state.is(ArmorRegistries.ERA_COLLIDER.get())
                    || state.liquid()) continue;
            double distance = pos.getCenter().distanceTo(at);
            if (distance < r) cells.add(new Cell(pos.immutable(), distance));
        }
        if (cells.isEmpty()) return 0;
        cells.sort(Comparator.comparingDouble(Cell::distance));
        double nearest = cells.getFirst().distance, left = charge.energy * (1 - nearest / r);
        List<BlockPos> gone = new ArrayList<>();
        for (Cell cell : cells) {
            double toughness = Atgm.toughness(level, level.getBlockState(cell.pos), cell.pos);
            if (toughness > charge.pressure * (1 - cell.distance / r)) continue;
            left -= Math.max(toughness, LEAST);
            if (left < 0) break;
            gone.add(cell.pos);
        }
        // claims and other mods have their say as with any explosion
        Explosion explosion = new Explosion(level, source, at.x, at.y, at.z, (float) r, false, Explosion.BlockInteraction.DESTROY);
        if (EventHooks.onExplosionStart(level, explosion)) return 0;
        explosion.getToBlow().addAll(gone);
        EventHooks.onExplosionDetonate(level, explosion, new ArrayList<>(), 2 * r);
        for (BlockPos pos : explosion.getToBlow()) {
            boolean flooded = body == null && pos.getY() < surface - 1;
            level.setBlock(pos, (flooded ? Blocks.WATER : Blocks.AIR).defaultBlockState(), QUIET);
        }
        if (body instanceof ServerSubLevel hull) push(hull, at, cells.getFirst().pos.getCenter(), charge.energy * (1 - nearest / r));
        return explosion.getToBlow().size();
    }

    private static void push(ServerSubLevel hull, Vec3 at, Vec3 met, double energy) {
        if (hull.isRemoved() || hull.getMassTracker().isInvalid() || met.distanceToSqr(at) < 1e-6) return;
        RigidBodyHandle handle = RigidBodyHandle.of(hull);
        if (handle == null || !handle.isValid()) return;
        double impulse = Math.min(PUSH * energy, hull.getMassTracker().getMass() * MAX_KICK);
        handle.applyImpulseAtPoint(met, met.subtract(at).normalize().scale(impulse));
    }

    /** The column of water: one packet a kind, whatever the size of the hole. */
    private static void show(ServerLevel level, Vec3 at, double surface, boolean wet) {
        level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 12, 0.55f);
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(at) > SEEN * SEEN) continue;
            puff(level, player, ParticleTypes.EXPLOSION_EMITTER, at, 1, 0, 0);
            if (!wet) continue;
            Vec3 top = new Vec3(at.x, surface, at.z);
            puff(level, player, ParticleTypes.SPLASH, top.add(0, 1, 0), 250, 2, 0.5);
            puff(level, player, ParticleTypes.CLOUD, top.add(0, 3, 0), 90, 0.8, 0.15);
            puff(level, player, ParticleTypes.CLOUD, top.add(0, 8, 0), 60, 0.6, 0.1);
        }
    }

    private static void puff(ServerLevel level, ServerPlayer to, ParticleOptions kind, Vec3 at, int count, double spread, double speed) {
        level.sendParticles(to, kind, true, at.x, at.y, at.z, count, spread, 2 * spread, spread, speed);
    }

    private UnderwaterBlast() {}
}
