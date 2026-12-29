package dev.modernarsenal.optics.sight;

import java.util.ArrayList;
import java.util.List;

/** Passes on only what of the figures shows through windows, convex shapes with clockwise corners, as filled shapes. */
record SightWindow(SightPainter out, List<double[][]> windows) implements SightPainter {

    private static final int ARC = 72;

    static double[][] box(double x0, double y0, double x1, double y1) {
        double a = Math.min(x0, x1), b = Math.min(y0, y1), c = Math.max(x0, x1), d = Math.max(y0, y1);
        return new double[][]{{a, b}, {c, b}, {c, d}, {a, d}};
    }

    static double[][] disc(double x, double y, double r) {
        double[][] p = new double[ARC][];
        for (int i = 0; i < ARC; i++) p[i] = spot(x, y, r, 360.0 * i / ARC);
        return p;
    }

    static double[][] oval(double x, double y, double a, double b) {
        double[][] p = new double[ARC][];
        for (int i = 0; i < ARC; i++) p[i] = new double[]{x + a * Math.sin(2 * Math.PI * i / ARC), y - b * Math.cos(2 * Math.PI * i / ARC)};
        return p;
    }

    private static double[] spot(double x, double y, double r, double degrees) {
        double a = Math.toRadians(degrees);
        return new double[]{x + r * Math.sin(a), y - r * Math.cos(a)};
    }

    @Override
    public void line(double x0, double y0, double x1, double y1, double width, int color, float alpha) {
        double l = Math.hypot(x1 - x0, y1 - y0);
        if (!(l > 1e-6)) return;
        double nx = -(y1 - y0) / l * width / 2, ny = (x1 - x0) / l * width / 2;
        cut(new double[][]{{x0 + nx, y0 + ny}, {x1 + nx, y1 + ny}, {x1 - nx, y1 - ny}, {x0 - nx, y0 - ny}}, color, alpha);
    }

    @Override
    public void box(double x0, double y0, double x1, double y1, int color, float alpha) {
        cut(box(x0, y0, x1, y1), color, alpha);
    }

    @Override
    public void ring(double x, double y, double radius, double width, double from, double to, int color, float alpha) {
        if (width >= radius * 2 - 1e-6 && to - from >= 360 - 1e-6) {
            cut(disc(x, y, radius * 2), color, alpha);
            return;
        }
        int n = Math.max(1, (int) Math.ceil((to - from) / (360.0 / ARC)));
        double in = Math.max(0, radius - width / 2), far = radius + width / 2;
        for (int i = 0; i < n; i++) {
            double a = from + (to - from) * i / n, b = from + (to - from) * (i + 1) / n;
            cut(new double[][]{spot(x, y, far, a), spot(x, y, far, b), spot(x, y, in, b), spot(x, y, in, a)}, color, alpha);
        }
    }

    @Override
    public void shape(double[] points, int color, float alpha) {
        double[][] p = new double[points.length / 2][];
        for (int i = 0; i < p.length; i++) p[i] = new double[]{points[i * 2], points[i * 2 + 1]};
        cut(p, color, alpha);
    }

    @Override
    public void text(String text, double x, double y, double height, Align align, double room, double angle, int color, float alpha) {
        if (inside(x, y)) out.text(text, x, y, height, align, room, angle, color, alpha);
    }

    @Override
    public void image(String texture, double x0, double y0, double x1, double y1, float alpha) {
        if (inside((x0 + x1) / 2, (y0 + y1) / 2)) out.image(texture, x0, y0, x1, y1, alpha);
    }

    private boolean inside(double x, double y) {
        double[] p = {x, y};
        for (double[][] w : windows) for (int i = 0; i < w.length; i++) if (side(p, w[i], w[(i + 1) % w.length]) < 0) return false;
        return true;
    }

    private void cut(double[][] points, int color, float alpha) {
        List<double[]> q = new ArrayList<>(List.of(points));
        double area = 0;
        for (int i = 0; i < points.length; i++) {
            double[] a = points[i], b = points[(i + 1) % points.length];
            area += a[0] * b[1] - b[0] * a[1];
        }
        if (area < 0) q = q.reversed();
        for (double[][] w : windows) for (int i = 0; i < w.length && !q.isEmpty(); i++) q = half(q, w[i], w[(i + 1) % w.length]);
        if (q.size() < 3) return;
        double[] flat = new double[q.size() * 2];
        for (int i = 0; i < q.size(); i++) System.arraycopy(q.get(i), 0, flat, i * 2, 2);
        out.shape(flat, color, alpha);
    }

    /** What of a shape lies to the right of the way from a to b. */
    private static List<double[]> half(List<double[]> q, double[] a, double[] b) {
        List<double[]> next = new ArrayList<>();
        for (int i = 0; i < q.size(); i++) {
            double[] p = q.get(i), n = q.get((i + 1) % q.size());
            double u = side(p, a, b), v = side(n, a, b);
            if (u > -1e-6) next.add(p);
            if (u > 1e-6 && v < -1e-6 || u < -1e-6 && v > 1e-6) next.add(new double[]{p[0] + (n[0] - p[0]) * u / (u - v), p[1] + (n[1] - p[1]) * u / (u - v)});
        }
        return next;
    }

    private static double side(double[] p, double[] a, double[] b) {
        return (b[0] - a[0]) * (p[1] - a[1]) - (b[1] - a[1]) * (p[0] - a[0]);
    }
}
