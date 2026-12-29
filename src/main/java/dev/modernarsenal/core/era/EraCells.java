package dev.modernarsenal.core.era;

import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * Which cells of a module have gone off, as the bits of one long: {@code cells} bits for the outer layer, then as many
 * for the one behind it. All bits set means the whole module is gone, however many cells it has.
 */
public final class EraCells {

    /** Elements (cells × layers) one module can hold. */
    public static final int MAX = 63;
    public static final long GONE = -1L;

    /** Layers of the cell already gone. */
    public static int spentLayers(long spent, int cell, int cells, int layers) {
        if (spent == GONE) return layers;
        int gone = 0;
        for (int l = 0; l < layers; l++) gone += (int) (spent >>> l * cells + cell & 1);
        return gone;
    }

    /** {@code spent} with {@code count} more layers of the cell gone, the outer ones first. */
    public static long spend(long spent, int cell, int cells, int layers, int count) {
        for (int l = 0; l < layers && count > 0; l++) {
            long bit = 1L << l * cells + cell;
            if ((spent & bit) != 0) continue;
            spent |= bit;
            count--;
        }
        return spent;
    }

    /** {@code spent} with {@code count} layers of the cell filled anew, the inner ones first. */
    public static long restore(long spent, int cell, int cells, int layers, int count) {
        if (spent == GONE) spent = (1L << Math.min(MAX, cells * layers)) - 1;
        for (int l = layers - 1; l >= 0 && count > 0; l--) {
            long bit = 1L << l * cells + cell;
            if ((spent & bit) == 0) continue;
            spent &= ~bit;
            count--;
        }
        return spent;
    }

    /** Elements of the module still whole. */
    public static int left(long spent, int cells, int layers) {
        if (spent == GONE) return 0;
        int all = Math.min(MAX, cells * layers);
        return all - Long.bitCount(spent & (1L << all) - 1);
    }

    /**
     * The spent cells of a module whose size or layers change from {@code was} to {@code now}: a new cell is as spent
     * as the old one its middle falls in, and whole where the module did not reach before.
     */
    public static long remap(long spent, EraShape was, int wasLayers, EraShape now, int layers) {
        if (spent == 0) return 0;
        int wasCells = was.columns() * was.rows();
        int cells = now.columns() * now.rows();
        long out = 0;
        for (int cell = 0; cell < cells; cell++) {
            Vector3f middle = now.world(now.cellMiddle(cell));
            Vector3d local = was.toLocal(new Vector3d(middle.x, middle.y, middle.z));
            if (Math.abs(local.x) > was.half().x || Math.abs(local.y) > was.half().y) continue;
            out = spend(out, cell, cells, layers, spentLayers(spent, was.cell(local), wasCells, wasLayers));
        }
        return out;
    }

    private EraCells() {}
}
