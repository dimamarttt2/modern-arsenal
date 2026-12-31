package dev.modernarsenal.optics.sight;

/**
 * Many lines or filled quads whose places never change, as a drawing of thousands of strokes: a painter may keep them
 * ready instead of taking them one by one. Compared by identity.
 */
public final class SightBulk {

    private final float[] points;
    private final boolean filled;

    /** @param points four numbers a line, eight a filled quad */
    SightBulk(float[] points, boolean filled) {
        this.points = points;
        this.filled = filled;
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
