package dev.modernarsenal.weapons.navy;

import dev.modernarsenal.Loaded;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** The world's water around a point. Sable bodies do not push it out: it is there inside a hull too. */
public final class Water {

    private static final int MOST = 96;

    public static boolean at(Level level, Vec3 point) {
        return level.getFluidState(BlockPos.containing(point)).is(FluidTags.WATER);
    }

    /** The height of the water's surface over a point in it. */
    public static double surface(Level level, Vec3 point) {
        BlockPos.MutableBlockPos pos = BlockPos.containing(point).mutable();
        for (int i = 0; i < MOST && level.getFluidState(pos.move(0, 1, 0)).is(FluidTags.WATER); i++) {}
        pos.move(0, -1, 0);
        return pos.getY() + level.getFluidState(pos).getHeight(level, pos);
    }

    /** No land between two points; bodies do not count, and what is not loaded is taken for water. */
    public static boolean open(Level level, Vec3 from, Vec3 to) {
        return BlockGetter.traverseBlocks(from, to, level,
                (l, pos) -> Loaded.at(l, pos.getX(), pos.getZ()) && l.getBlockState(pos).blocksMotion() ? Boolean.FALSE : null, l -> Boolean.TRUE);
    }

    /** As {@link #open}, to a hull: past the sea bed to its middle or to the water at its surface. */
    public static boolean open(Level level, Vec3 from, Hulls.Hull hull) {
        Vec3 mark = hull.mark();
        if (open(level, from, mark)) return true;
        double top = Math.min(hull.box().maxY, surface(level, mark)) - 0.3;
        return top > mark.y && open(level, from, new Vec3(mark.x, top, mark.z));
    }

    private Water() {}
}
