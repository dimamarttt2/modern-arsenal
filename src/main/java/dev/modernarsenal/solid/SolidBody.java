package dev.modernarsenal.solid;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.block.BlockSubLevelLiftProvider.LiftProviderContext;
import dev.ryanhcode.sable.api.physics.mass.MassTracker;
import dev.ryanhcode.sable.api.sublevel.KinematicContraption;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.physics.floating_block.FloatingClusterContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.List;
import java.util.Map;

/**
 * A carried piece in Sable's physics, taken there the way a Create contraption is: a collider of the body it stands on,
 * with a pose of its own and no mass. Its cells are those of the piece at rest, counted from its block.
 */
public final class SolidBody implements KinematicContraption, BlockGetter {

    /** Sable turns it about its centre of mass: here the centre of the block's cell. */
    private static final MassTracker MASS = new MassTracker() {

        private static final Vector3dc CENTRE = new Vector3d(0.5);

        @Override
        public Vector3dc getCenterOfMass() {
            return CENTRE;
        }
    };

    private final Level level;
    private final Vec3 centre;
    private final List<Solid> solids;
    private final Map<BlockPos, long[]> cells;
    private Pose pose;
    private boolean present;

    private SolidBody(Level level, BlockPos pos, Solids.Piece piece) {
        this.level = level;
        centre = pos.getCenter();
        solids = piece.solids();
        cells = Solid.voxels(solids);
        pose = piece.pose();
    }

    static SolidBody add(Level level, BlockPos pos, Solids.Piece piece) {
        SolidBody solid = new SolidBody(level, pos, piece);
        SubLevelPhysicsSystem physics = SubLevelPhysicsSystem.get(level);
        SubLevel body = Sable.HELPER.getContaining(level, pos);
        solid.present = physics != null && !solid.cells.isEmpty() && (body == null || !body.isRemoved());
        if (solid.present) physics.getPipeline().add(solid);
        return solid;
    }

    void remove() {
        if (!present) return;
        present = false;
        SubLevelPhysicsSystem physics = SubLevelPhysicsSystem.get(level);
        if (physics != null) physics.getPipeline().remove(this);
    }

    void carry(Pose pose) {
        this.pose = pose;
    }

    List<Solid> solids() {
        return solids;
    }

    /** The voxels of a cell, for its collider. */
    public long[] voxels(BlockPos cell) {
        return cells.get(cell);
    }

    @Override
    public Vector3dc sable$getPosition(double partialTick) {
        return JOMLConversion.toJOML(pose.move(centre, (float) partialTick));
    }

    @Override
    public Quaterniond sable$getOrientation(double partialTick) {
        return new Quaterniond(pose.turn((float) partialTick)).normalize();
    }

    @Override
    public void sable$getLocalBounds(BoundingBox3i bounds) {
        BlockPos first = cells.keySet().iterator().next();
        bounds.set(first.getX(), first.getY(), first.getZ(), first.getX(), first.getY(), first.getZ());
        for (BlockPos cell : cells.keySet()) bounds.expandTo(cell.getX(), cell.getY(), cell.getZ());
    }

    @Override
    public MassTracker sable$getMassTracker() {
        return MASS;
    }

    @Override
    public BlockGetter sable$blockGetter() {
        return this;
    }

    @Override
    public Map<BlockPos, LiftProviderContext> sable$liftProviders() {
        return Map.of();
    }

    @Override
    public FloatingClusterContainer sable$getFloatingClusterContainer() {
        return null;
    }

    @Override
    public boolean sable$shouldCollide() {
        return true;
    }

    @Override
    public boolean sable$isValid() {
        return present;
    }

    @Override
    public BlockState getBlockState(BlockPos cell) {
        return cells.containsKey(cell) ? SolidParts.PART_COLLIDER.get().defaultBlockState() : Blocks.AIR.defaultBlockState();
    }

    @Override
    public BlockEntity getBlockEntity(BlockPos cell) {
        return null;
    }

    @Override
    public FluidState getFluidState(BlockPos cell) {
        return Fluids.EMPTY.defaultFluidState();
    }

    @Override
    public int getHeight() {
        return level.getHeight();
    }

    @Override
    public int getMinBuildHeight() {
        return level.getMinBuildHeight();
    }
}
