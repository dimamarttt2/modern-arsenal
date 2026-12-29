package dev.modernarsenal.core;

import java.util.ArrayList;
import java.util.List;

/** The 1/16-block voxels of one block cell, a bit each, and the boxes they merge into. */
public final class CellVoxels {

    public static final int RES = 16;
    public static final int WORDS = RES * RES * RES / 64;

    /** A physics collider is made coarser past this many boxes: a turned part is a staircase of them. */
    private static final int MAX_COLLIDER_BOXES = 32;

    public static void set(long[] bits, int x, int y, int z) {
        int i = index(x, y, z);
        bits[i >> 6] |= 1L << (i & 63);
    }

    public static boolean get(long[] bits, int x, int y, int z) {
        int i = index(x, y, z);
        return (bits[i >> 6] >>> (i & 63) & 1) != 0;
    }

    private static int index(int x, int y, int z) {
        return (x * RES + y) * RES + z;
    }

    /** Boxes {x0, y0, z0, x1, y1, z1} in sixteenths that fill the same voxels. */
    public static List<int[]> boxes(long[] bits) {
        return merge(bits, 1);
    }

    /** As {@link #boxes}, on a coarser grid when there would be too many for a physics collider. */
    public static List<int[]> colliderBoxes(long[] bits) {
        List<int[]> boxes = merge(bits, 1);
        for (int step = 2; step <= 4 && boxes.size() > MAX_COLLIDER_BOXES; step *= 2) boxes = merge(coarse(bits, step), step);
        return boxes;
    }

    /** Coarse voxels at least a quarter full, each written into its first fine one. */
    private static long[] coarse(long[] bits, int step) {
        long[] out = new long[WORDS];
        for (int x = 0; x < RES; x += step) {
            for (int y = 0; y < RES; y += step) {
                for (int z = 0; z < RES; z += step) {
                    int full = 0;
                    for (int i = 0; i < step * step * step; i++) {
                        if (get(bits, x + i % step, y + i / step % step, z + i / step / step)) full++;
                    }
                    if (full * 4 >= step * step * step) set(out, x, y, z);
                }
            }
        }
        return out;
    }

    /** Grows a box from each voxel not taken yet: along z, then y, then x. */
    private static List<int[]> merge(long[] bits, int step) {
        long[] left = bits.clone();
        List<int[]> boxes = new ArrayList<>();
        for (int x = 0; x < RES; x += step) {
            for (int y = 0; y < RES; y += step) {
                for (int z = 0; z < RES; z += step) {
                    if (!get(left, x, y, z)) continue;
                    int z1 = z + step, y1 = y + step, x1 = x + step;
                    while (z1 < RES && full(left, x, x1, y, y1, z1, z1 + step, step)) z1 += step;
                    while (y1 < RES && full(left, x, x1, y1, y1 + step, z, z1, step)) y1 += step;
                    while (x1 < RES && full(left, x1, x1 + step, y, y1, z, z1, step)) x1 += step;
                    for (int i = x; i < x1; i += step) {
                        for (int j = y; j < y1; j += step) {
                            for (int k = z; k < z1; k += step) left[index(i, j, k) >> 6] &= ~(1L << (index(i, j, k) & 63));
                        }
                    }
                    boxes.add(new int[] {x, y, z, x1, y1, z1});
                }
            }
        }
        return boxes;
    }

    private static boolean full(long[] bits, int x0, int x1, int y0, int y1, int z0, int z1, int step) {
        for (int x = x0; x < x1; x += step) {
            for (int y = y0; y < y1; y += step) {
                for (int z = z0; z < z1; z += step) if (!get(bits, x, y, z)) return false;
            }
        }
        return true;
    }

    private CellVoxels() {}
}
