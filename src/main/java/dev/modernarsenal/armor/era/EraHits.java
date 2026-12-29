package dev.modernarsenal.armor.era;

import dev.modernarsenal.solid.SolidCell;
import dev.modernarsenal.core.era.EraShape;
import dev.modernarsenal.core.era.EraSpec;
import dev.modernarsenal.core.era.Threat;
import dev.modernarsenal.fx.Blast;
import dev.modernarsenal.fx.BlastPacket;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/** Finds ERA modules on a shot's way, sets their cells off and wears their covers. */
public final class EraHits {

    /** Layers of modules one round can meet before the armour behind them. */
    private static final int LAYERS = 2;
    /** Rounds this weak (fragments, pistol-calibre bullets) stop in the cover. */
    private static final double STOPPED = 5;
    /** A rod that keeps less than this is broken: its pieces tumble and pierce nothing. */
    private static final double BROKEN = 0.25;

    /**
     * A part met on a segment: where (world and node block space), the face normal (node block space), the cell and
     * how far along the segment.
     */
    public record Pick(EraNodeBlockEntity node, EraPart part, @Nullable EraSpec spec, int cell, Vec3 world, Vec3 local,
                       Vec3 localNormal, double distance) {}

    /**
     * The first part on the segment {@code from → to} (world coordinates) beyond {@code after} blocks. With
     * {@code shots}, stands, dead modules and spent cells are passed through, as a round passes them.
     */
    public static Optional<Pick> pick(Level level, Vec3 from, Vec3 to, double after, boolean shots) {
        return pick(level, from, to, after, shots, node -> true, part -> true, List.of());
    }

    /** {@link #pick(Level, Vec3, Vec3, double, boolean)} among the nodes {@code nodes} lets through. */
    public static Optional<Pick> pick(Level level, Vec3 from, Vec3 to, double after, boolean shots,
                                      Predicate<EraNodeBlockEntity> nodes) {
        return pick(level, from, to, after, shots, nodes, part -> true, List.of());
    }

    /** The first of the parts {@code among} lets through on the segment, as the workspace's mouse meets them. */
    public static Optional<Pick> pick(Level level, Vec3 from, Vec3 to, Predicate<EraPart> among) {
        return pick(level, from, to, 0, false, node -> true, among, List.of());
    }

    private static Optional<Pick> pick(Level level, Vec3 from, Vec3 to, double after, boolean shots,
                                       Predicate<EraNodeBlockEntity> nodes, Predicate<EraPart> among, List<EraPart> met) {
        double length = from.distanceTo(to);
        if (length < 1e-6) return Optional.empty();
        Pick best = null;
        for (EraNodeBlockEntity node : EraNodeBlockEntity.loaded(level)) {
            if (node.isRemoved() || node.parts().isEmpty() || !nodes.test(node)) continue;
            Vec3 a = node.toLocal(from);
            Vec3 b = node.toLocal(to);
            AABB box = node.bounds().move(Vec3.atLowerCornerOf(node.getBlockPos()).reverse());
            if (!box.contains(a) && box.clip(a, b).isEmpty()) continue;
            Vector3d va = new Vector3d(a.x, a.y, a.z);
            Vector3d vb = new Vector3d(b.x, b.y, b.z);
            for (EraPart part : node.parts()) {
                if (shots && part.stand() || !among.test(part) || met.stream().anyMatch(m -> m == part || part.beside(m))) continue;
                EraSpec spec = EraPreset.spec(level.registryAccess(), part);
                if (shots && part.dead(spec)) continue;
                EraShape shape = part.shape(spec);
                EraShape.Entry entry = shape.enter(va, vb);
                if (entry == null) continue;
                double t = entry.t();
                int cell = shape.cell(entry.local());
                if (shots && spec != null) {
                    EraShape.Met working = shape.meet(va, vb, entry, c -> working(part, spec, c));
                    if (working == null) continue;
                    t = working.t();
                    cell = working.cell();
                }
                double distance = t * length;
                if (distance <= after || best != null && distance >= best.distance) continue;
                best = new Pick(node, part, spec, cell, from.add(to.subtract(from).scale(t)),
                        a.add(b.subtract(a).scale(t)), new Vec3(entry.normal().x, entry.normal().y, entry.normal().z),
                        distance);
            }
        }
        return Optional.ofNullable(best);
    }

    /** The cell that meets a round crossing {@code cell}, or -1: cutting charges cover the spent strips next to theirs. */
    private static int working(EraPart part, EraSpec spec, int cell) {
        if (part.layersLeft(cell, spec) > 0) return cell;
        if (!spec.cutting() || spec.jets() > 1) return -1;
        int above = cell + spec.columns();
        int below = cell - spec.columns();
        if (above < spec.cells() && part.layersLeft(above, spec) > 0) return above;
        return below >= 0 && part.layersLeft(below, spec) > 0 ? below : -1;
    }

    /**
     * A round of {@code threat} flies {@code from → to}. Each module it meets before the armour behind either goes off
     * in the cell it was hit (taking its share of the round) or takes the hit on its cover. Returns the share of the
     * round's penetration left: 1 when nothing worked, 0 when the modules stopped it or broke the rod.
     */
    public static double strike(ServerLevel level, Vec3 from, Vec3 to, Threat threat) {
        Vec3 dir = to.subtract(from).normalize();
        double left = 1;
        double after = 0;
        List<EraPart> met = new ArrayList<>();
        Map<UUID, Double> shares = new HashMap<>();
        while (true) {
            Optional<Pick> found = pick(level, from, to, after, true, node -> true, part -> true, met);
            if (found.isEmpty()) break;
            Pick hit = found.get();
            // tiles of one module behind each other are one obstacle, and take no more together than it could whole
            UUID module = hit.part().module();
            if (!shares.containsKey(module) && shares.size() == LAYERS) break;
            after = hit.distance() + 1e-3;
            met.add(hit.part());
            if (hit.spec() == null || blocked(level, from, hit)) break;
            EraSpec spec = hit.spec();
            if (!spec.triggers(threat)) {
                hit.node().damage(hit.part(), spec, hit.cell(), (float) threat.power());
                return threat.power() < STOPPED || threat.kind() == Threat.Kind.BULLET ? 0 : left;
            }
            Vec3 normal = hit.node().normalToWorld(hit.localNormal());
            double incidence = Math.acos(Math.min(1, Math.abs(dir.dot(normal))));
            double share = cell(level, hit, spec, threat, incidence, dir);
            Double before = shares.get(module);
            if (before != null) share = Math.max(Math.min(before, 1 - spec.most(threat.kind())), before * share);
            shares.put(module, share);
            left = 1;
            for (double kept : shares.values()) left *= kept;
            if (threat.kind() == Threat.Kind.ROD && left < BROKEN) return 0;
        }
        return left;
    }

    /** The hit cell goes off; the share of the round it leaves. */
    private static double cell(ServerLevel level, Pick hit, EraSpec spec, Threat threat, double incidence, Vec3 dir) {
        EraPart part = hit.part();
        int layers = part.layersLeft(hit.cell(), spec);
        if (spec.jets() > 1 && threat.kind() != Threat.Kind.HE) return jets(level, hit, spec, threat.kind(), incidence, dir);
        // a tandem's precursor clears the outer layer; the main charge meets the one behind it as a plain jet
        boolean both = threat.kind() == Threat.Kind.HEAT_TANDEM && layers > 1;
        EraSpec there = spec.worn(layers);
        detonate(level, hit, spec, both ? 2 : 1);
        return 1 - (both ? there.heat(incidence, false) : there.reduction(threat, incidence));
    }

    /** The hit cell of jets goes off, and those the round flies on into while it is whole; the share of it they leave. */
    private static double jets(ServerLevel level, Pick hit, EraSpec spec, Threat.Kind kind, double incidence, Vec3 dir) {
        EraPart part = hit.part();
        EraShape shape = part.shape(spec);
        Vec3 way = hit.node().normalToLocal(dir);
        Vector3d in = new Vector3d(shape.axis(0).dot(way.x, way.y, way.z), shape.axis(1).dot(way.x, way.y, way.z),
                shape.axis(2).dot(way.x, way.y, way.z)).normalize();
        Vector3d from = new Vector3d(hit.local().x, hit.local().y, hit.local().z);
        Vector3d to = new Vector3d(way.x, way.y, way.z).normalize(2 * shape.half().length()).add(from);
        Vector3d at = shape.toLocal(from);
        double broken = kind == Threat.Kind.ROD ? BROKEN : 0;
        double left = 1;
        Set<Integer> done = new HashSet<>();
        for (int cell = hit.cell(); ; ) {
            // the first cell has already spent a tandem's precursor
            EraSpec.Cut cut = spec.cut(shape, cell, at, in, part.layersLeft(cell, spec),
                    done.isEmpty() || kind != Threat.Kind.HEAT_TANDEM ? kind : Threat.Kind.HEAT, incidence, broken / left);
            if (cut.spent() > 0 || done.isEmpty()) hit.node().spendCell(part, spec, cell, Math.max(1, cut.spent()));
            if (done.isEmpty()) burst(level, hit, spec, Math.max(1, cut.spent()));
            left *= 1 - cut.taken();
            done.add(cell);
            if (left < broken) break;
            EraShape.Met next = shape.meet(from, to, new EraShape.Entry(0, null, at),
                    c -> !done.contains(c) && part.layersLeft(c, spec) > 0 ? c : -1);
            if (next == null) break;
            cell = next.cell();
            at = shape.toLocal(new Vector3d(from).lerp(to, next.t()));
            from = new Vector3d(from).lerp(to, next.t());
        }
        return Math.max(1 - spec.most(kind), left);
    }

    /** A blast wears the covers of modules around it; light containers are torn off by it, heavy modules hardly feel it. */
    public static void blast(Level level, Explosion explosion) {
        Vec3 centre = explosion.center();
        double reach = explosion.radius() * 1.5 + 0.5;
        for (EraNodeBlockEntity node : EraNodeBlockEntity.loaded(level)) {
            if (node.isRemoved()) continue;
            AABB box = node.bounds().move(Vec3.atLowerCornerOf(node.getBlockPos()).reverse());
            Vec3 local = node.toLocal(centre);
            if (box.distanceToSqr(local) > reach * reach) continue;
            for (EraPart part : node.parts()) {
                if (part.stand()) continue;
                EraSpec spec = EraPreset.spec(level.registryAccess(), part);
                if (spec == null || part.dead(spec)) continue;
                blast(node, part, spec, local, explosion.radius(), reach);
            }
        }
    }

    /** Every cell the blast alone breaks is gone; the nearest of the others takes the wear. */
    private static void blast(EraNodeBlockEntity node, EraPart part, EraSpec spec, Vec3 local, float radius, double reach) {
        EraShape shape = part.shape(spec);
        int nearest = -1;
        float worst = 0;
        for (int cell = 0; cell < spec.cells(); cell++) {
            if (part.layersLeft(cell, spec) == 0) continue;
            Vector3f middle = shape.world(shape.cellMiddle(cell));
            double d = local.distanceTo(new Vec3(middle.x, middle.y, middle.z));
            float power = (float) (radius * 8 * (1 - d / reach) * (spec.fragile() ? 1 : 0.25));
            if (power >= spec.coverStrength()) {
                node.spendCell(part, spec, cell, part.layers);
            } else if (power > worst) {
                worst = power;
                nearest = cell;
            }
        }
        if (nearest >= 0) node.damage(part, spec, nearest, worst);
    }

    /** Whether a block stands between the shot's start and the module. */
    private static boolean blocked(ServerLevel level, Vec3 from, Pick hit) {
        BlockHitResult block = level.clip(new ClipContext(from, hit.world(), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, (Entity) null));
        if (block.getType() == HitResult.Type.MISS || level.getBlockEntity(block.getBlockPos()) instanceof SolidCell) return false;
        return from.distanceTo(world(level, block)) < hit.distance() - 1e-3;
    }

    private static Vec3 world(Level level, BlockHitResult hit) {
        @Nullable SubLevel body = Sable.HELPER.getContaining(level, hit.getBlockPos());
        return body == null ? hit.getLocation() : body.logicalPose().transformPosition(hit.getLocation());
    }

    /** The cell goes off: its blast hurts what stands by and wears the modules around, but leaves blocks whole. */
    private static void detonate(ServerLevel level, Pick hit, EraSpec spec, int layers) {
        hit.node().spendCell(hit.part(), spec, hit.cell(), layers);
        burst(level, hit, spec, layers);
    }

    private static void burst(ServerLevel level, Pick hit, EraSpec spec, int layers) {
        Vec3 at = hit.world();
        // the blast alone: what it looks and sounds like is the clients' own
        level.explode(null, null, null, at.x, at.y, at.z, (float) Math.min(3, 0.6 + spec.charge() * layers * (spec.jets() > 1 ? spec.power() / spec.layers() : 1) * 2.5), false,
                Level.ExplosionInteraction.NONE, ParticleTypes.SMOKE, ParticleTypes.SMOKE,
                BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.EMPTY));
        BlastPacket.Kind kind = spec.cutting() ? BlastPacket.Kind.CUTTING : spec.cover() < 10 ? BlastPacket.Kind.FLYER
                : spec.plates() >= 2 ? BlastPacket.Kind.DUAL : BlastPacket.Kind.HEAVY_LID;
        EraPart part = hit.part();
        int colour = EraPreset.get(level.registryAccess(), part.preset).map(EraPreset::colour).orElse(0x4E5B3C);
        Blast.send(level, new BlastPacket(kind, at, hit.node().normalToWorld(hit.localNormal()),
                part.size.x / Math.max(1, spec.columns()), part.size.y / Math.max(1, spec.rows()), colour, spec.fragile()));
    }

    private EraHits() {}
}
