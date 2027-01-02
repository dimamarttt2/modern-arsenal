package dev.modernarsenal.compat.qmodeling;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.mount.Mount;
import dev.modernarsenal.solid.Pose;
import dev.modernarsenal.solid.Solid;
import dev.modernarsenal.solid.Solids;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import qwxon.qmodeling.block.WorkspaceBlock;
import qwxon.qmodeling.block.entity.WorkspaceCollisionMode;
import qwxon.qmodeling.block.entity.WorkspacePartData;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** What of a mount's model is solid, in the groups it moves by. */
final class MountSolids {

    /** A part larger than this, blocks, is scenery and stays open. */
    private static final double MAX_PART = 16;

    /** The plain mount, as its models are. */
    private static final List<AABB> BASE = List.of(box(1, 0, 1, 15, 3, 15));
    private static final List<AABB> FEET = List.of(box(3, 0, 2, 5.5, 3, 14), box(10.5, 0, 2, 13, 3, 14), box(5.5, 1, 6, 10.5, 3, 10));
    private static final List<AABB> TURRET = List.of(box(3, 3, 3, 13, 4.6, 13), box(2, 4.6, 5.5, 4.4, 10.5, 10.5),
            box(11.6, 4.6, 5.5, 14, 10.5, 10.5), box(5.4, 4.6, 10.4, 10.6, 6.8, 12.6));
    private static final List<AABB> CRADLE = List.of(box(4.4, 6.4, 4.6, 11.6, 9.6, 9.8), box(7.2, 7.4, 3.4, 8.8, 8.6, 4.6));

    private static final Map<BlockState, List<AABB>> SHAPES = new ConcurrentHashMap<>();

    /** What the block is with nothing said about it: its stock base. */
    static VoxelShape foot(boolean full) {
        return Solid.shape(Solid.voxels(List.of(new Solid(full ? BASE : FEET, new Quaternionf(), Vec3.ZERO))).get(BlockPos.ZERO));
    }

    private static AABB box(double x0, double y0, double z0, double x1, double y1, double z1) {
        return new AABB(x0 / 16, y0 / 16, z0 / 16, x1 / 16, y1 / 16, z1 / 16);
    }

    static List<Solids.Piece> of(MountBlockEntity be) {
        if (be.getBlockState().getValue(WorkspaceBlock.COLLISION_MODE) != WorkspaceCollisionMode.NONE) return List.of();
        Mount mount = be.mount();
        Pose turn = mount.model(false), lift = mount.model(true);
        List<WorkspacePartData> parts = be.getRenderedPartsView();
        if (parts.isEmpty()) {
            Quaternionf headed = mount.frame().mul(mount.headed());
            Solids.Piece foot = stock(mount.full ? BASE : FEET, mount.frame(), null), cradle = stock(CRADLE, headed, lift);
            return mount.full ? List.of(foot, stock(TURRET, headed, turn), cradle) : List.of(foot, cradle);
        }
        return List.of(new Solids.Piece(folder(parts, mount.full, null), null),
                new Solids.Piece(folder(parts, mount.full, MountFolders.YAW), turn),
                new Solids.Piece(folder(parts, mount.full, MountFolders.PITCH), lift));
    }

    private static Solids.Piece stock(List<AABB> boxes, Quaternionf turn, Pose pose) {
        return new Solids.Piece(List.of(new Solid(boxes, turn, Vec3.ZERO)), pose);
    }

    /** The blocks of one of the mount's own folders, or with null all that stands. */
    private static List<Solid> folder(List<WorkspacePartData> parts, boolean full, String folder) {
        return parts.stream().filter(MountSolids::solid)
                .filter(p -> (MountFolders.of(full).contains(p.getFolder()) ? p.getFolder().equals(folder) : folder == null))
                .map(MountSolids::solidOf).filter(s -> !s.boxes().isEmpty()).toList();
    }

    /** Blocks only; one hung on a bone is moved by animations, which the server does not play. */
    private static boolean solid(WorkspacePartData p) {
        return p.isVisible() && !p.isBillboard() && p.getParentBoneId() == null && !p.isBonePart() && !p.isTextDisplayPart()
                && !p.isImageDisplayPart() && !p.isItemDisplayPart() && !p.isParticleEmitterPart() && !p.isSoundEmitterPart()
                && !p.getBlockState().isAir();
    }

    /** As qModeling places it: scaled and turned about its centre, then moved. */
    private static Solid solidOf(WorkspacePartData p) {
        Vec3 scale = p.getScale(), turn = p.getRotation();
        List<AABB> boxes = SHAPES.computeIfAbsent(p.getBlockState(), MountSolids::shape).stream()
                .map(b -> new AABB(b.getMinPosition().subtract(0.5, 0.5, 0.5).multiply(scale).add(0.5, 0.5, 0.5),
                        b.getMaxPosition().subtract(0.5, 0.5, 0.5).multiply(scale).add(0.5, 0.5, 0.5)))
                .filter(b -> Math.max(b.getXsize(), Math.max(b.getYsize(), b.getZsize())) <= MAX_PART).toList();
        return new Solid(boxes, new Quaternionf().rotationZYX((float) Math.toRadians(turn.z), (float) Math.toRadians(turn.y),
                (float) Math.toRadians(turn.x)), p.getPosition());
    }

    /** Another mod's block may not bear being asked with no world around it: then it stays open. */
    private static List<AABB> shape(BlockState state) {
        try {
            return state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs();
        } catch (RuntimeException e) {
            ModernArsenal.LOGGER.warn("No collision shape of {} for a mount's model", state, e);
            return List.of();
        }
    }

    private MountSolids() {}
}
