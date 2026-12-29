package dev.modernarsenal.core.era;

import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.function.IntUnaryOperator;

/**
 * A turned module or stand: a box whose front face may slope. Local axes: x along, y across, z out of the face it
 * stands on. The depth at (x, y) is the full one × (1 − |slopeX| − |slopeY| + slopeX·x/half.x + slopeY·y/half.y), so the
 * deepest corner always has the full depth.
 */
public record EraShape(Vector3f centre, Quaternionf rotation, Vector3f half, float slopeX, float slopeY, int columns,
                       int rows) {

    /** The slope of a wedge: {@link EraSpec#WEDGE_EDGE} of the depth is left at its thin edge. */
    public static final float WEDGE = (1 - EraSpec.WEDGE_EDGE) / 2;

    /** Where a segment first enters the shape: its fraction along it, the face normal and the local point there. */
    public record Entry(double t, Vector3d normal, Vector3d local) {}

    public static EraShape box(Vector3f centre, Quaternionf rotation, Vector3f half) {
        return new EraShape(centre, rotation, half, 0, 0, 1, 1);
    }

    /** Mean depth of a front with these slopes, as a share of the full one. */
    public static float mean(float slopeX, float slopeY) {
        return 1 - Math.abs(slopeX) - Math.abs(slopeY);
    }

    /** Local front z at a local point. */
    public double front(double x, double y) {
        return -half.z + 2 * half.z * (mean(slopeX, slopeY) + slopeX * x / half.x + slopeY * y / half.y);
    }

    /** The front plane as (nx, ny, nz, d): n·p ≤ d. */
    private double[] frontPlane() {
        double x = -2 * half.z * slopeX / half.x;
        double y = -2 * half.z * slopeY / half.y;
        double len = Math.sqrt(x * x + y * y + 1);
        return new double[] {x / len, y / len, 1 / len, front(0, 0) / len};
    }

    /** The first entry of the segment {@code from → to} into the shape, or null if it misses or starts inside. */
    public Entry enter(Vector3d from, Vector3d to) {
        Vector3d a = toLocal(from);
        Vector3d d = toLocal(to).sub(a);
        double[] f = frontPlane();
        double[][] planes = {
                {1, 0, 0, half.x}, {-1, 0, 0, half.x}, {0, 1, 0, half.y}, {0, -1, 0, half.y},
                {0, 0, -1, half.z}, f};
        double near = 0;
        double far = 1;
        double[] entering = null;
        for (double[] p : planes) {
            double denom = p[0] * d.x + p[1] * d.y + p[2] * d.z;
            double num = p[3] - (p[0] * a.x + p[1] * a.y + p[2] * a.z);
            if (Math.abs(denom) < 1e-12) {
                if (num < 0) return null;
                continue;
            }
            double t = num / denom;
            if (denom < 0) {
                if (t > near) {
                    near = t;
                    entering = p;
                }
            } else {
                far = Math.min(far, t);
            }
            if (near > far) return null;
        }
        if (entering == null) return null;
        Vector3f n = rotation.transform(new Vector3f((float) entering[0], (float) entering[1], (float) entering[2]));
        return new Entry(near, new Vector3d(n.x, n.y, n.z), new Vector3d(d).mul(near).add(a));
    }

    /**
     * Whether the axis-aligned box {@code min..max} (in the centre's space) overlaps the shape. Tested on the six face
     * axes only, so a box by an edge may count: right for collision, which should rather fill a sliver too many.
     */
    public boolean touches(Vector3d min, Vector3d max) {
        Vector3d c = new Vector3d(min).add(max).mul(0.5);
        Vector3d e = new Vector3d(max).sub(min).mul(0.5);
        Vector3d d = new Vector3d(centre.x, centre.y, centre.z).sub(c);
        Vector3d[] u = {axis(0), axis(1), axis(2)};
        double[] h = {half.x, half.y, half.z};
        for (int i = 0; i < 3; i++) {
            double r = h[0] * Math.abs(u[0].get(i)) + h[1] * Math.abs(u[1].get(i)) + h[2] * Math.abs(u[2].get(i));
            if (Math.abs(d.get(i)) > e.get(i) + r) return false;
        }
        for (int j = 0; j < 3; j++) {
            double r = e.x * Math.abs(u[j].x) + e.y * Math.abs(u[j].y) + e.z * Math.abs(u[j].z);
            if (Math.abs(d.dot(u[j])) > h[j] + r) return false;
        }
        if (slopeX == 0 && slopeY == 0) return true;
        double[] f = frontPlane();
        for (int i = 0; i < 8; i++) {
            Vector3d p = toLocal(new Vector3d((i & 1) == 0 ? min.x : max.x, (i & 2) == 0 ? min.y : max.y,
                    (i & 4) == 0 ? min.z : max.z));
            if (f[0] * p.x + f[1] * p.y + f[2] * p.z <= f[3]) return true;
        }
        return false;
    }

    /** The cell a local point falls in, counted along x then across y. */
    public int cell(Vector3d local) {
        int column = Math.clamp((int) Math.floor((local.x + half.x) / (2 * half.x) * columns), 0, columns - 1);
        int row = Math.clamp((int) Math.floor((local.y + half.y) / (2 * half.y) * rows), 0, rows - 1);
        return row * columns + column;
    }

    /** A cell met inside the shape and how far along the segment. */
    public record Met(double t, int cell) {}

    /**
     * The first cell that works on the segment's way through the shape after {@code entry}, or null: a round entering
     * by a spent cell still meets the whole ones it crosses deeper. {@code working} gives the cell that answers for the
     * one crossed, or -1.
     */
    public Met meet(Vector3d from, Vector3d to, Entry entry, IntUnaryOperator working) {
        Vector3d d = toLocal(to).sub(toLocal(from));
        double step = Math.min(half.x / columns, half.y / rows) / (2 * d.length());
        Vector3d p = new Vector3d(entry.local());
        int last = -1;
        for (double t = entry.t(); t <= 1 && inside(p); t += step) {
            int cell = cell(p);
            if (cell != last) {
                int found = working.applyAsInt(cell);
                if (found >= 0) return new Met(t, found);
                last = cell;
            }
            p.fma(step, d);
        }
        return null;
    }

    private boolean inside(Vector3d p) {
        double e = 1e-4;
        return Math.abs(p.x) <= half.x + e && Math.abs(p.y) <= half.y + e && p.z >= -half.z - e && p.z <= front(p.x, p.y) + e;
    }

    /** The middle of a cell on the module's half depth, in local axes. */
    public Vector3f cellMiddle(int cell) {
        return new Vector3f(half.x * ((2 * (cell % columns) + 1F) / columns - 1),
                half.y * ((2 * (cell / columns) + 1F) / rows - 1), 0);
    }

    /** The eight corners in the shape's frame: back face first (-x-y, +x-y, +x+y, -x+y), then the front face. */
    public Vector3f[] corners() {
        Vector3f[] out = new Vector3f[8];
        float[][] xy = {{-half.x, -half.y}, {half.x, -half.y}, {half.x, half.y}, {-half.x, half.y}};
        for (int i = 0; i < 4; i++) {
            out[i] = world(new Vector3f(xy[i][0], xy[i][1], -half.z));
            out[i + 4] = world(new Vector3f(xy[i][0], xy[i][1], (float) front(xy[i][0], xy[i][1])));
        }
        return out;
    }

    /** The shape's own axis {@code i} (0 x, 1 y, 2 z) in its frame. */
    public Vector3d axis(int i) {
        Vector3f v = new Vector3f();
        v.setComponent(i, 1);
        rotation.transform(v);
        return new Vector3d(v.x, v.y, v.z);
    }

    public Vector3f world(Vector3f local) {
        return rotation.transform(new Vector3f(local)).add(centre);
    }

    public Vector3d toLocal(Vector3d p) {
        Vector3f v = new Vector3f((float) (p.x - centre.x), (float) (p.y - centre.y), (float) (p.z - centre.z));
        new Quaternionf(rotation).conjugate().transform(v);
        return new Vector3d(v.x, v.y, v.z);
    }
}
