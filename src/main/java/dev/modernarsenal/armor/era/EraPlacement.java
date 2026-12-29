package dev.modernarsenal.armor.era;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.UUID;
import java.util.function.Predicate;

/**
 * What a held module does to the part aimed at (takes it off, fills its spent cell), and where the node's editor, the
 * only way to add parts, puts a new one:
 * <ul>
 * <li>on a block face: snapped to 1/16 of a block, squared to the block grid;</li>
 * <li>on a module's or stand's side: joined edge to edge with it, same turn, backs flush, in whole or half steps
 * along the side, so rows and columns line up as on a real tank;</li>
 * <li>on a module's or stand's face (a stand's top, a second layer): squared to it, snapped to 1/32 of a block.</li>
 * </ul>
 */
public final class EraPlacement {

    public static final double REACH = 6;
    private static final float BLOCK_STEP = 16;
    private static final float PART_STEP = 32;

    public record Place(EraNodeBlockEntity node, EraPart part) {}

    /** The part the player looks at, or null. */
    public static @Nullable EraHits.Pick aim(Level level, Player player) {
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getViewVector(1).scale(REACH));
        return part(level, eye, end, block(level, eye, end), p -> true);
    }

    /** Where the ray {@code eye + look·t} puts the part; null if nowhere. */
    public static @Nullable Place place(Level level, Vec3 eye, Vec3 look, double reach, ItemStack stack, EraPartItem item) {
        Vector3f size = item.size(level, stack);
        return size == null ? null : place(level, eye, look, reach, new EraPart(UUID.randomUUID(), item.kind(), item.preset(stack),
                new Vector3f(), new Quaternionf(), size, 0, 0), false, p -> true);
    }

    /**
     * The same for a part like {@code like}, on blocks and the parts {@code onto} lets through; with {@code keep} it is
     * turned from its own way only as far as the face asks.
     */
    public static @Nullable Place place(Level level, Vec3 eye, Vec3 look, double reach, EraPart like, boolean keep,
                                        Predicate<EraPart> onto) {
        Vec3 end = eye.add(look.scale(reach));
        BlockHitResult block = block(level, eye, end);
        EraHits.Pick part = part(level, eye, end, block, onto);
        if (part != null) return onPart(part, like, keep);
        if (block.getType() == HitResult.Type.MISS) return null;
        EraNodeBlockEntity node = node(level, block.getBlockPos());
        if (node == null) return null;
        Vector3f z = vector(Vec3.atLowerCornerOf(block.getDirection().getNormal()));
        Vector3f x;
        if (Math.abs(z.y) < 0.5F) {
            x = new Vector3f(0, 1, 0).cross(z);
        } else {
            Vec3 l = node.normalToLocal(look);
            x = Math.abs(l.x) >= Math.abs(l.z) ? new Vector3f(Math.signum((float) l.x), 0, 0)
                    : new Vector3f(0, 0, Math.signum((float) l.z));
        }
        Vec3 point = snap(block.getLocation().subtract(Vec3.atLowerCornerOf(node.getBlockPos())), z, BLOCK_STEP);
        return onFace(node, like, point, keep ? turned(like, z) : basis(x, z), z);
    }

    private static BlockHitResult block(Level level, Vec3 eye, Vec3 end) {
        return level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, CollisionContext.empty()));
    }

    /** The part met before the block, or null. */
    private static @Nullable EraHits.Pick part(Level level, Vec3 eye, Vec3 end, BlockHitResult block, Predicate<EraPart> among) {
        double distance = block.getType() == HitResult.Type.MISS ? Double.MAX_VALUE : eye.distanceTo(world(level, block));
        return EraHits.pick(level, eye, end, among).filter(p -> p.distance() < distance).orElse(null);
    }

    /** The node of the body the player looks at, or the nearest one on the ground; null if none. */
    public static @Nullable EraNodeBlockEntity nodeFor(Level level, Player player) {
        Vec3 eye = player.getEyePosition();
        BlockHitResult block = level.clip(new ClipContext(eye, eye.add(player.getViewVector(1).scale(REACH)),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        return node(level, block.getType() == HitResult.Type.MISS ? player.blockPosition() : block.getBlockPos());
    }

    private static @Nullable Place onPart(EraHits.Pick hit, EraPart like, boolean keep) {
        EraPart target = hit.part();
        Quaternionf back = new Quaternionf(target.rotation).conjugate();
        Vector3f n = back.transform(vector(hit.localNormal()));
        Vector3f hitPoint = back.transform(vector(hit.local()).sub(target.centre));
        Vector3f targetHalf = new Vector3f(target.size).mul(0.5F);
        Vector3f half = new Vector3f(like.size).mul(0.5F);
        int axis = Math.abs(n.x) > 0.9F ? 0 : Math.abs(n.y) > 0.9F ? 1 : -1;
        if (axis >= 0) {
            int other = 1 - axis;
            Vector3f offset = new Vector3f();
            offset.setComponent(axis, Math.signum(n.get(axis)) * (targetHalf.get(axis) + half.get(axis)));
            float step = half.get(other);
            offset.setComponent(other, Math.round(hitPoint.get(other) / step) * step);
            offset.z = half.z - targetHalf.z;
            Vector3f centre = new Quaternionf(target.rotation).transform(offset).add(target.centre);
            return inside(hit.node(), part(like, centre, target.rotation));
        }
        Vector3f z = vector(hit.localNormal()).normalize();
        Vector3f x = new Quaternionf(target.rotation).transform(new Vector3f(1, 0, 0));
        x.sub(new Vector3f(z).mul(x.dot(z)));
        if (x.lengthSquared() < 1e-4F) x = new Vector3f(0, 1, 0).cross(z);
        hitPoint.x = Math.round(hitPoint.x * PART_STEP) / PART_STEP;
        hitPoint.y = Math.round(hitPoint.y * PART_STEP) / PART_STEP;
        Vector3f point = new Quaternionf(target.rotation).transform(hitPoint).add(target.centre);
        return onFace(hit.node(), like, new Vec3(point.x, point.y, point.z), keep ? turned(like, z) : basis(x.normalize(), z), z);
    }

    /** Lays the part on the face. */
    private static @Nullable Place onFace(EraNodeBlockEntity node, EraPart like, Vec3 point, Quaternionf rotation, Vector3f z) {
        Vector3f centre = vector(point).add(new Vector3f(z).mul(like.size.z / 2 + 1e-3F));
        return inside(node, part(like, centre, rotation));
    }

    private static @Nullable Place inside(EraNodeBlockEntity node, EraPart part) {
        return EraWorkspace.inside(part.centre) ? new Place(node, part) : null;
    }

    private static EraPart part(EraPart like, Vector3f centre, Quaternionf rotation) {
        EraPart part = like.copy(UUID.randomUUID());
        part.centre.set(centre);
        part.rotation.set(rotation);
        return part;
    }

    /** The part's turn brought onto a face with normal {@code z}: about the vertical first, so that its top stays up. */
    private static Quaternionf turned(EraPart like, Vector3f z) {
        Vector3f from = like.rotation.transform(new Vector3f(0, 0, 1));
        Quaternionf turn = new Quaternionf();
        if (from.x * from.x + from.z * from.z > 0.01F && z.x * z.x + z.z * z.z > 0.01F) {
            turn.rotationY((float) (Math.atan2(z.x, z.z) - Math.atan2(from.x, from.z)));
        }
        return new Quaternionf().rotationTo(turn.transform(from), z).mul(turn).mul(like.rotation).normalize();
    }

    private static Quaternionf basis(Vector3f x, Vector3f z) {
        Vector3f y = new Vector3f(z).cross(x);
        return new Quaternionf().setFromNormalized(new Matrix3f(x, y, z));
    }

    /** The point snapped to {@code 1/steps} of a block along the face. */
    private static Vec3 snap(Vec3 point, Vector3f normal, float steps) {
        double[] p = {point.x, point.y, point.z};
        for (int i = 0; i < 3; i++) if (Math.abs(normal.get(i)) < 0.5F) p[i] = Math.round(p[i] * steps) / steps;
        return new Vec3(p[0], p[1], p[2]);
    }

    /** The node of the body {@code pos} stands on; on the ground, the nearest node within 24 blocks. */
    private static @Nullable EraNodeBlockEntity node(Level level, BlockPos pos) {
        SubLevel body = Sable.HELPER.getContaining(level, pos);
        EraNodeBlockEntity best = null;
        double bestDistance = body == null ? 24 * 24 : Double.MAX_VALUE;
        for (EraNodeBlockEntity node : EraNodeBlockEntity.loaded(level)) {
            if (node.isRemoved() || node.body() != body) continue;
            double d = node.getBlockPos().distSqr(pos);
            if (d < bestDistance) {
                bestDistance = d;
                best = node;
            }
        }
        return best;
    }

    private static Vec3 world(Level level, BlockHitResult hit) {
        SubLevel body = Sable.HELPER.getContaining(level, hit.getBlockPos());
        return body == null ? hit.getLocation() : body.logicalPose().transformPosition(hit.getLocation());
    }

    private static Vector3f vector(Vec3 v) {
        return new Vector3f((float) v.x, (float) v.y, (float) v.z);
    }

    private EraPlacement() {}
}
