package dev.modernarsenal.core.motion;

/**
 * Shows a body along the positions a server sends once a tick, however unevenly they come: a playhead runs along them
 * at the pace they arrive on average, and a little past the last one when the next is late.
 */
public final class Playback {

    private static final int KEPT = 16;
    /** How hard the playhead is pulled to the last position, and how fast its pace learns the server's. */
    private static final double PULL = 0.08, LEARN = 0.003;
    /** Positions it may run ahead of the last one, and past which it gives up catching up and jumps. */
    private static final double AHEAD = 2, LOST = 10;

    private final double[][] points = new double[KEPT][];
    private int last;
    private double head, pace = 1;

    public Playback(double x, double y, double z) {
        points[0] = new double[]{x, y, z};
    }

    /** The next position from the server. */
    public void add(double x, double y, double z) {
        points[++last % KEPT] = new double[]{x, y, z};
    }

    /** One client tick later: where to show the body. */
    public double[] next() {
        double behind = last - head - pace;
        if (Math.abs(behind) > LOST) {
            head = last;
            pace = 1;
        } else {
            pace = Math.clamp(pace + LEARN * behind, 0, 2);
            head = Math.min(last + AHEAD, head + Math.max(0, pace + PULL * behind));
        }
        if (last == 0) return points[0].clone();
        int from = Math.clamp((int) head, 0, last - 1);
        double[] a = points[from % KEPT], b = points[(from + 1) % KEPT], out = new double[3];
        for (int i = 0; i < 3; i++) out[i] = a[i] + (b[i] - a[i]) * (head - from);
        return out;
    }
}
