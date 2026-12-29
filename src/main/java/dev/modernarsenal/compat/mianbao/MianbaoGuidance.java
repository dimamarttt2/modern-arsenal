package dev.modernarsenal.compat.mianbao;

import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.optics.fcs.Guidance;
import net.mcreator.myfirstmod.init.MianbaosModernwarfareModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Mianbao's guided rounds steered from the sight. A round that leaves next to a channel's weapon is bound to that
 * channel ({@link Guidance#claim}); before the entities tick, it is told the crosshair point both ways mianbao's own
 * guidance reads one: as a target in coordinate mode (AGM, cruise missiles, guided bombs: {@code target_x/y/z} in its
 * data), as a laser spot ({@code laserpoint_4}, which lives one tick: ATGMs 1–2, laser-guided rockets, JDAMs) and
 * as the locked target of the lock-on ATGMs ({@code target}: the UUID of a living entity, here an invisible marker
 * armour stand kept on the point while the channel guides).
 */
final class MianbaoGuidance {

    private static final String NAMESPACE = "mianbaos_modernwarfare";
    private static final String LOCK_MODE = "锁定模式";
    private static final String COORDINATE_MODE = "坐标模式";

    private record Bound(ServerLevel level, BlockPos channel) {}

    private static final String MARKER_TAG = "modernarsenal_guidance";

    private static final Map<Entity, Bound> BOUND = new WeakHashMap<>();
    private static final Map<Bound, ArmorStand> MARKERS = new HashMap<>();

    private MianbaoGuidance() {}

    static void onJoin(EntityJoinLevelEvent event) {
        // a marker saved with its chunk outlived its guidance
        if (event.getEntity() instanceof ArmorStand stand && stand.getTags().contains(MARKER_TAG)
                && !MARKERS.containsValue(stand)) {
            event.setCanceled(true);
            return;
        }
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof Projectile round)) return;
        if (!NAMESPACE.equals(round.getType().builtInRegistryHolder().key().location().getNamespace())) return;
        Guidance.claim(level, round.position()).ifPresent(channel -> BOUND.put(round, new Bound(level, channel)));
    }

    static void steer(ServerTickEvent.Pre event) {
        if (BOUND.isEmpty() && MARKERS.isEmpty()) return;
        Set<Bound> spotted = new HashSet<>();
        for (Iterator<Map.Entry<Entity, Bound>> it = BOUND.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Entity, Bound> e = it.next();
            Entity round = e.getKey();
            if (round.isRemoved()) {
                it.remove();
                continue;
            }
            Bound bound = e.getValue();
            Guidance.point(bound.level(), bound.channel()).ifPresent(point -> {
                CompoundTag data = round.getPersistentData();
                data.putBoolean(LOCK_MODE, false);
                data.putBoolean(COORDINATE_MODE, true);
                data.putDouble("target_x", point.x);
                data.putDouble("target_y", point.y);
                data.putDouble("target_z", point.z);
                if (spotted.add(bound)) spot(bound.level(), point);
                if (seeksLaser(round) && bound.level().getBlockEntity(bound.channel()) instanceof OpticsModuleBlockEntity channel) {
                    channel.illuminate();
                }
                data.putString("target", marker(bound, point).getStringUUID());
            });
        }
        MARKERS.entrySet().removeIf(e -> {
            if (spotted.contains(e.getKey()) && !e.getValue().isRemoved()) return false;
            e.getValue().discard();
            return true;
        });
    }

    /** The rounds that fly at the laser spot; the others are only bound to the channel. */
    private static boolean seeksLaser(Entity round) {
        String id = round.getType().builtInRegistryHolder().key().location().getPath();
        return id.contains("laserguided") || id.contains("antitankmissile_1") || id.contains("antitankmissile_2")
                || id.contains("jdam");
    }

    /** The channel's marker on the point, made when it has none. */
    private static ArmorStand marker(Bound bound, Vec3 point) {
        ArmorStand stand = MARKERS.get(bound);
        if (stand == null || stand.isRemoved()) {
            stand = new ArmorStand(bound.level(), point.x, point.y, point.z);
            CompoundTag look = new CompoundTag();
            look.putBoolean("Marker", true);
            look.putBoolean("Invisible", true);
            stand.readAdditionalSaveData(look);
            stand.setNoGravity(true);
            stand.setInvulnerable(true);
            stand.setSilent(true);
            stand.addTag(MARKER_TAG);
            MARKERS.put(bound, stand);
            bound.level().addFreshEntity(stand);
        } else {
            stand.teleportTo(point.x, point.y, point.z);
        }
        return stand;
    }

    private static void spot(ServerLevel level, Vec3 point) {
        Entity spot = MianbaosModernwarfareModEntities.LASERPOINT_4.get().create(level);
        if (spot == null) return;
        spot.moveTo(point.x, point.y, point.z);
        spot.setNoGravity(true);
        level.addFreshEntity(spot);
    }
}
