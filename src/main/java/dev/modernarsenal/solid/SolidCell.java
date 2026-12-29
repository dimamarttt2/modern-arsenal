package dev.modernarsenal.solid;

import org.jetbrains.annotations.Nullable;

/** A block entity whose cell is solid by its own voxels, not by its block state: Sable is told so for each position. */
public interface SolidCell {

    /** The voxels filled ({@link dev.modernarsenal.core.CellVoxels}); null when nothing is solid here. */
    long @Nullable [] solidVoxels();
}
