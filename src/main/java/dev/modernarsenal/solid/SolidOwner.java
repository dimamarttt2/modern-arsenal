package dev.modernarsenal.solid;

import net.minecraft.core.BlockPos;

/** A block entity with solid parts reaching out of its own cell. */
public interface SolidOwner extends SolidCell {

    Solids solid();

    @Override
    default long[] solidVoxels() {
        Solids.Share own = solid().cells().get(BlockPos.ZERO);
        return own == null ? null : own.still();
    }
}
