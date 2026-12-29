package dev.modernarsenal.solid;

import dev.modernarsenal.MAConfig;
import dev.modernarsenal.core.CellVoxels;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * What is solid of one block entity. A still piece is laid into the block grid by its voxels, for all. A carried one turns:
 * for Sable it is a {@link SolidBody}, exact at any angle, and only entities meet it in the grid, laid there anew once it
 * has moved enough.
 */
public final class Solids {

    /** Solids moving together; {@code pose} is null for those that stand. */
    public record Piece(List<Solid> solids, @Nullable Pose pose) {}

    /** What is filled of a cell: by still pieces and by carried ones, null for nothing. */
    public record Share(long @Nullable [] still, long @Nullable [] carried) {

        long @Nullable [] all() {
            return join(still, carried);
        }

        Share with(Share o) {
            return new Share(join(still, o.still), join(carried, o.carried));
        }

        boolean same(Share o) {
            return Arrays.equals(still, o.still) && Arrays.equals(carried, o.carried);
        }
    }

    /** A carried piece as it was laid into the grid. */
    private record Laid(List<Solid> solids, Vec3 at, Quaternionf turn) {

        static Laid of(Piece piece, Vec3 centre) {
            Vec3 at = piece.solids.isEmpty() ? centre : centre.add(piece.solids.getFirst().move());
            return new Laid(piece.solids, piece.pose.move(at, 1), piece.pose.turn(1));
        }

        boolean near(Laid o) {
            return solids.equals(o.solids) && at.distanceToSqr(o.at) < STEP * STEP && Math.abs(turn.dot(o.turn)) > TURN;
        }
    }

    /** A carried piece is laid anew past this many blocks, or a half turn of this cosine (4 degrees in all). */
    private static final double STEP = 0.1;
    private static final double TURN = Math.cos(Math.toRadians(2));

    private final BlockEntity owner;
    private final Supplier<List<Piece>> source;

    private long checked = Long.MIN_VALUE;
    private List<Piece> pieces = List.of();
    private List<Solid> still = List.of();
    private List<Laid> laid = List.of();
    private Map<BlockPos, long[]> stillCells = Map.of();
    private Map<BlockPos, Share> cells = Map.of();
    private boolean stillChanged;
    @Nullable
    private VoxelShape shape;
    private List<SolidBody> bodies = List.of();

    public Solids(BlockEntity owner, Supplier<List<Piece>> source) {
        this.owner = owner;
        this.source = source;
    }

    /** What is filled, by cell (an offset from the block); looked at no more than once a tick. */
    public Map<BlockPos, Share> cells() {
        Level level = owner.getLevel();
        if (level == null || level.getGameTime() == checked) return cells;
        checked = level.getGameTime();
        pieces = MAConfig.SOLID_PARTS.get() ? source.get() : List.of();
        Vec3 centre = owner.getBlockPos().getCenter();
        List<Solid> stillNow = pieces.stream().filter(p -> p.pose == null).flatMap(p -> p.solids.stream()).toList();
        List<Laid> laidNow = pieces.stream().filter(p -> p.pose != null).map(p -> Laid.of(p, centre)).toList();
        boolean anew = !stillNow.equals(still);
        if (anew) {
            still = stillNow;
            stillCells = Solid.voxels(still);
            stillChanged = true;
        }
        if (anew || !near(laidNow)) {
            laid = laidNow;
            lay(centre);
        }
        return cells;
    }

    private boolean near(List<Laid> now) {
        if (now.size() != laid.size()) return false;
        for (int i = 0; i < now.size(); i++) if (!now.get(i).near(laid.get(i))) return false;
        return true;
    }

    private void lay(Vec3 centre) {
        List<Solid> carried = new ArrayList<>();
        for (Piece piece : pieces) {
            if (piece.pose != null) piece.solids.forEach(solid -> carried.add(solid.carried(piece.pose, centre)));
        }
        Map<BlockPos, Share> all = new HashMap<>();
        stillCells.forEach((at, bits) -> all.put(at, new Share(bits, null)));
        Solid.voxels(carried).forEach((at, bits) -> all.merge(at, new Share(null, bits), (a, b) -> new Share(a.still, b.carried)));
        cells = all;
        shape = null;
    }

    /** Whether the still cells changed since this was last asked. */
    boolean stillChanged() {
        boolean changed = stillChanged;
        stillChanged = false;
        return changed;
    }

    /** What of it lies in the block's own cell. */
    public VoxelShape shape() {
        Share own = cells().get(BlockPos.ZERO);
        if (shape == null) shape = own == null ? Shapes.empty() : Solid.shape(own.all());
        return shape;
    }

    /** Keeps a body in Sable's physics for each carried piece (server side). */
    void embody() {
        List<Piece> carried = pieces.stream().filter(p -> p.pose != null && !p.solids.isEmpty()).toList();
        boolean same = carried.size() == bodies.size();
        for (int i = 0; same && i < bodies.size(); i++) same = bodies.get(i).solids().equals(carried.get(i).solids);
        if (!same) {
            release();
            bodies = carried.stream().map(p -> SolidBody.add(owner.getLevel(), owner.getBlockPos(), p)).toList();
            return;
        }
        for (int i = 0; i < bodies.size(); i++) bodies.get(i).carry(carried.get(i).pose);
    }

    /** Takes the bodies out of the physics. */
    public void release() {
        bodies.forEach(SolidBody::remove);
        bodies = List.of();
    }

    private static long @Nullable [] join(long @Nullable [] a, long @Nullable [] b) {
        if (a == null || b == null) return a == null ? b : a;
        long[] out = new long[CellVoxels.WORDS];
        for (int i = 0; i < out.length; i++) out[i] = a[i] | b[i];
        return out;
    }
}
