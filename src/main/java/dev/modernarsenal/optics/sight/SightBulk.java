package dev.modernarsenal.optics.sight;

/**
 * Many lines or filled quads whose places never change, as a drawing of thousands of strokes: a painter may keep them
 * ready instead of taking them one by one. Compared by identity.
 */
public final class SightBulk {

    private final float[] points;
    private final boolean filled;
    private final int[] colors;

    /**
     * @param points four numbers a line, eight a filled quad
     * @param colors one for each figure, 0: the element's; null: all the element's
     */
    SightBulk(float[] points, boolean filled, int[] colors) {
        this.points = points;
        this.filled = filled;
        this.colors = colors;
    }

    /** Whether some figures have colours of their own. */
    public boolean colored() {
        return colors != null;
    }

    /** The figure's own colour, 0: none. */
    public int color(int figure) {
        return colors == null ? 0 : colors[figure];
    }

    public float[] points() {
        return points;
    }

    public boolean filled() {
        return filled;
    }

    public int count() {
        return points.length / (filled ? 8 : 4);
    }
}
