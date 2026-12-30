package dev.modernarsenal.optics.fcs;

import java.util.UUID;
import dev.modernarsenal.weapons.atgm.AtgmScript;
import dev.modernarsenal.weapons.atgm.AtgmMissile;
import com.verr1.synaxis.foundation.cimulink.game.body.PlantRecord;
import com.verr1.synaxis.foundation.cimulink.game.runtime.CimulinkExecutionOwner;
import com.verr1.synaxis.foundation.cimulink.game.runtime.CimulinkWorldRuntimes;
import dev.modernarsenal.optics.TurretDrive;
import dev.modernarsenal.optics.ballistics.Ballistics;
import dev.modernarsenal.optics.ballistics.GunLayer;
import dev.modernarsenal.optics.block.FireControl;
import dev.modernarsenal.optics.laser.Lasers;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.optics.block.SightBlockEntity;
import dev.modernarsenal.optics.loader.ArmJob;
import dev.modernarsenal.optics.loader.LoaderArm;
import dev.modernarsenal.optics.loader.Loaders;
import dev.modernarsenal.synaxis.cable.LuacuitCables;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The server side of {@code fcs}: the calls scripts made since the last tick, worked out on the server thread with
 * the sight's own code, and the answers each Luacuit reads on its next step.
 */
public final class Fcs {

    /** Laid, as the sight's «ГОТ». */
    static final double READY_DEGREES = 0.15;
    /** Before a round's name in a loading order: bring one and stop. */
    static final String SINGLE = "1:";

    private record Pending(CimulinkExecutionOwner owner, FcsRequest request) {}

    private static final Map<GlobalPos, Map<String, Pending>> PENDING = new ConcurrentHashMap<>();
    private static final Map<GlobalPos, Map<String, Object[]>> ANSWERS = new ConcurrentHashMap<>();
    /** A solver per script call: each keeps its last solution, as the sight's does. */
    private static final Map<String, GunLayer.Solver> SOLVERS = new HashMap<>();

    public static void init() {
        FcsLua.register();
        NeoForge.EVENT_BUS.addListener(Fcs::tick);
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> {
            PENDING.clear();
            ANSWERS.clear();
            SOLVERS.clear();
        });
    }

    static Map<String, Object[]> answers(GlobalPos luacuit) {
        return ANSWERS.getOrDefault(luacuit, Map.of());
    }

    /** Any thread: the latest call of each function and devices waits for the tick. */
    static void submit(CimulinkExecutionOwner owner, FcsRequest request) {
        GlobalPos at = GlobalPos.of(owner.address().dimension(), owner.address().pos());
        PENDING.computeIfAbsent(at, k -> new ConcurrentHashMap<>()).put(request.key(), new Pending(owner, request));
    }

    private static void tick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (SOLVERS.size() > 1024) SOLVERS.clear();
        for (GlobalPos at : List.copyOf(PENDING.keySet())) {
            Map<String, Pending> calls = PENDING.remove(at);
            ServerLevel level = server.getLevel(at.dimension());
            if (calls == null || level == null) continue;
            Map<String, Object[]> answers = new HashMap<>(answers(at));
            for (Pending p : calls.values()) {
                Object[] answer;
                try {
                    answer = new Call(level, at, p.owner()).run(p.request());
                } catch (RuntimeException e) {
                    answer = new Object[]{null, e.getMessage()};
                }
                if (answer == null) answers.remove(p.request().key());
                else answers.put(p.request().key(), answer);
            }
            ANSWERS.put(at, Map.copyOf(answers));
        }
    }

    /** One call, from one Luacuit. */
    private record Call(ServerLevel level, GlobalPos luacuit, CimulinkExecutionOwner owner) {

        Object[] run(FcsRequest r) {
            return switch (r.fn()) {
                case "range" -> range(r.vec(0), r.vec(1));
                case "lens" -> lens(channel(r.text(0)));
                case "weapons" -> weapons(r.text(0));
                case "axis" -> axis(gun(r.text(0)));
                case "targets" -> targets(channel(r.text(0)), r.number(1, 180), r.number(2, 1000));
                case "lock" -> new Object[]{channel(r.text(0)).lockOn(r.vec(1))};
                case "point" -> point(channel(r.text(0)));
                case "locked" -> locked(channel(r.text(0)));
                case "unlock" -> unlock(channel(r.text(0)));
                case "launched" -> launched();
                case "steer" -> steer(r.text(0), r.vec(1), r.number(2, 250));
                case "solve" -> solve(r.key(), gun(r.text(0)), r.vec(1));
                case "impact" -> impact(gun(r.text(0)));
                case "ready" -> ready(gun(r.text(0)), r.vec(1), r.number(2, READY_DEGREES));
                case "lay" -> lay(device(r.text(0)), gun(r.text(1)), r.vec(2));
                case "release" -> release(device(r.text(0)));
                case "loader" -> new Object[]{Loaders.describe(arms(r.text(0)))};
                case "move" -> move(arms(r.text(0)), r.args());
                case "load" -> load(arms(r.text(0)), r.text(1), r.number(2, -1));
                default -> null;
            };
        }

        // --- devices ---

        /** The block on a Luacuit cable of that name, else of the first loaded device of that name on the vehicle. */
        private BlockPos device(String name) {
            for (LuacuitCables.Cable c : LuacuitCables.get(level).of(luacuit.pos())) {
                if (c.name().equals(name) && level.isLoaded(c.pos())) return c.pos();
            }
            for (PlantRecord r : CimulinkWorldRuntimes.forLevel(level).runtime().gameServices()
                    .queryOwnerClusterPlantPorts(owner, name)) {
                if (r.loaded() && r.address().dimension().equals(level.dimension())) return r.address().pos();
            }
            throw new IllegalArgumentException("no device " + name);
        }

        /** A channel by its own name, or a sight's: the channel it is designated through, else its first. */
        private OpticsModuleBlockEntity channel(String name) {
            BlockEntity at = level.getBlockEntity(device(name));
            if (at instanceof OpticsModuleBlockEntity module) return module;
            if (at instanceof SightBlockEntity sight && !sight.stations().isEmpty()) {
                BlockPos pos = sight.designated() != null ? sight.designated() : sight.stations().getFirst().module();
                if (level.getBlockEntity(pos) instanceof OpticsModuleBlockEntity module) return module;
            }
            throw new IllegalArgumentException(name + " is not an optics channel or a sight");
        }

        /** A weapon: a device of that name, or {@code channel#n}, the n-th weapon of a channel. */
        private BlockPos gun(String name) {
            int hash = name.lastIndexOf('#');
            if (hash < 0) return device(name);
            List<BlockPos> weapons = channel(name.substring(0, hash)).weapons();
            int n;
            try {
                n = Integer.parseInt(name.substring(hash + 1).trim());
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("bad weapon " + name);
            }
            if (n < 1 || n > weapons.size()) throw new IllegalArgumentException("no weapon " + name);
            return weapons.get(n - 1);
        }

        private GunLayer layer(BlockPos gun) {
            GunLayer layer = GunLayer.of(level, gun);
            layer.readLoaded(level);
            return layer;
        }

        /** The loading arms a name stands for: an arm's own device, a channel's chosen weapon, or {@code channel#n}. */
        private List<LoaderArm> arms(String name) {
            int hash = name.lastIndexOf('#');
            if (hash >= 0) {
                BlockPos weapon = gun(name);
                OpticsModuleBlockEntity module = channel(name.substring(0, hash));
                return module.loaders(module.weapons().indexOf(weapon));
            }
            return switch (level.getBlockEntity(device(name))) {
                case LoaderArm arm -> List.of(arm);
                case OpticsModuleBlockEntity module -> module.loaders(module.weapon());
                case null, default -> throw new IllegalArgumentException(name + " is not a loading arm or a channel");
            };
        }

        /** An errand of the first arm: from, to (points or device names, either may be missing), item, count; neither place frees it. */
        private Object[] move(List<LoaderArm> arms, Object[] args) {
            if (arms.isEmpty()) throw new IllegalArgumentException("no loading arm");
            LoaderArm arm = arms.getFirst();
            Vec3 from = place(arm, args[1]);
            Vec3 to = place(arm, args[2]);
            if (from == null && to == null) arm.modernarsenal$free();
            else arm.modernarsenal$job(new ArmJob(from, to, (String) args[3], (int) Math.clamp((double) args[4], 1, 64)));
            return new Object[]{true};
        }

        private Vec3 place(LoaderArm arm, Object where) {
            Vec3 point = where instanceof String name ? Vec3.atCenterOf(device(name)) : (Vec3) where;
            return point == null ? null : ArmJob.place(level, ((BlockEntity) arm).getBlockPos(), point);
        }

        /** An order to the arms: {@code auto}, {@code hold}, {@code go}, or a round ({@code 1:} before it: one and stop). */
        private Object[] load(List<LoaderArm> arms, String order, double target) {
            if (arms.isEmpty()) throw new IllegalArgumentException("no loading arm");
            switch (order) {
                case "auto" -> Loaders.auto(arms);
                case "hold" -> Loaders.hold(arms, true);
                case "go" -> Loaders.hold(arms, false);
                default -> {
                    boolean single = order.startsWith(SINGLE);
                    Loaders.load(arms, Loaders.named(arms, single ? order.substring(SINGLE.length()) : order), single, (int) target);
                }
            }
            return new Object[]{true};
        }

        // --- the sight's steps ---

        /** The rangefinder: the first thing along the ray, the Luacuit's own vehicle left out; point and distance. */
        private Object[] range(Vec3 eye, Vec3 dir) {
            if (dir.lengthSqr() < 1e-12) throw new IllegalArgumentException("zero direction");
            SubLevel own = Sable.HELPER.getContaining(level, luacuit.pos());
            Collection<SubLevel> crew = own == null ? List.of() : SubLevelHelper.getConnectedChain(own);
            FireControl.Hit hit = Lasers.cast(level, eye, dir.normalize(), crew, Lasers.Kind.RANGEFINDER);
            Vec3 point = hit == null ? null : hit.at(level);
            return point == null ? null : new Object[]{point, eye.distanceTo(point)};
        }

        /** The channel's lens in the world and the way it faces. */
        private Object[] lens(OpticsModuleBlockEntity module) {
            Vec3 eye = module.eyeLocal();
            Vector3f f = module.forwardLocal();
            Vec3 forward = new Vec3(f.x, f.y, f.z);
            SubLevel body = Sable.HELPER.getContaining(level, module.getBlockPos());
            if (body != null) {
                eye = body.logicalPose().transformPosition(eye);
                forward = body.logicalPose().transformNormal(forward);
            }
            return new Object[]{eye, forward.normalize()};
        }

        /** The vehicles the channel sees, nearest first, and their distances. */
        private Object[] targets(OpticsModuleBlockEntity module, double cone, double range) {
            List<Vec3> points = module.targets(cone, range);
            Vec3 eye = (Vec3) lens(module)[0];
            return new Object[]{points, points.stream().map(eye::distanceTo).toList()};
        }

        private Object[] point(OpticsModuleBlockEntity module) {
            Vec3 point = module.designatedPoint();
            return point == null ? null : new Object[]{point};
        }

        private Object[] locked(OpticsModuleBlockEntity module) {
            Vec3 point = module.lockedTarget();
            return point == null ? null : new Object[]{point, module.targetVelocity()};
        }

        private Object[] unlock(OpticsModuleBlockEntity module) {
            module.unlock();
            return new Object[]{true};
        }

        /** The blocks this Luacuit's cables reach. */
        private List<BlockPos> cabled() {
            return LuacuitCables.get(level).of(luacuit.pos()).stream().map(LuacuitCables.Cable::pos).filter(level::isLoaded).toList();
        }

        private Object[] launched() {
            return AtgmScript.launched(level, cabled()).map(m -> new Object[]{m.getUUID().toString()}).orElse(null);
        }

        /** An order to a missile; its position, direction and speed (blocks a second) back, nil once it is gone. */
        private Object[] steer(String id, Vec3 point, double speed) {
            UUID uuid = UUID.fromString(id);
            // never someone else's missile: its launcher has to be on a cable
            if (!(level.getEntity(uuid) instanceof AtgmMissile missile) || !AtgmScript.from(level, uuid, cabled())) return null;
            AtgmScript.order(level, uuid, point, speed / 20);
            Vec3 velocity = missile.getDeltaMovement();
            return new Object[]{missile.position(), velocity.normalize(), velocity.length() * 20};
        }

        /** The channel's weapons as {@code channel#n} names, and their given names. */
        private Object[] weapons(String channel) {
            OpticsModuleBlockEntity module = channel(channel);
            List<String> ids = new ArrayList<>();
            List<String> names = new ArrayList<>();
            for (int i = 0; i < module.weapons().size(); i++) {
                ids.add(channel + "#" + (i + 1));
                names.add(module.weaponName(i));
            }
            return new Object[]{ids, names, (double) (module.weapon() + 1)};
        }

        /** The barrel's world direction now, and the muzzle once the shot is known. */
        private Object[] axis(BlockPos gun) {
            GunLayer layer = layer(gun);
            Vec3 axis = layer.axis(level);
            return axis == null ? null : new Object[]{axis.normalize(), layer.muzzle(level)};
        }

        /** Where the barrel has to point for the shell to land on {@code point}: direction, flight ticks, whether it gets there. */
        private Object[] solve(String key, BlockPos gun, Vec3 point) {
            GunLayer layer = layer(gun);
            GunLayer.Solver solver = SOLVERS.computeIfAbsent(luacuit + "|" + key + "|" + gun.asLong(), k -> layer.solver());
            GunLayer.Aim aim = solver.solve(level, point);
            return aim == null ? null : new Object[]{aim.dir(), aim.ticks(), aim.reaches()};
        }

        /** Where a shell fired now along the live barrel comes down, and when. */
        private Object[] impact(BlockPos gun) {
            Ballistics.Crossing fall = layer(gun).fall(level);
            return fall == null ? null : new Object[]{fall.at(), fall.ticks()};
        }

        /** Whether the barrel lies on {@code dir} within {@code tolerance} degrees, and the angle off. */
        private Object[] ready(BlockPos gun, Vec3 dir, double tolerance) {
            Vec3 axis = layer(gun).axis(level);
            if (axis == null || dir.lengthSqr() < 1e-12) return null;
            double off = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, axis.normalize().dot(dir.normalize())))));
            return new Object[]{off <= tolerance, off};
        }

        /** One drive step of the bearing, as the sight's: the remaining error about its axis, degrees. */
        private Object[] lay(BlockPos bearing, BlockPos gun, Vec3 dir) {
            Vec3 axis = layer(gun).axis(level);
            if (axis == null || dir.lengthSqr() < 1e-12) return null;
            double error = TurretDrive.scriptLay(level, bearing, axis.normalize(), dir.normalize());
            return Double.isNaN(error) ? null : new Object[]{Math.toDegrees(error)};
        }

        private Object[] release(BlockPos bearing) {
            TurretDrive.scriptRelease(level, bearing);
            return new Object[]{true};
        }
    }

    private Fcs() {}
}
