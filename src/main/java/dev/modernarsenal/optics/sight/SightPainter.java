package dev.modernarsenal.optics.sight;

/** Takes the figures of a sight, in pixels of a 1080 px high screen from its centre, y down. Colour 0: the picture's own. */
public interface SightPainter {

    void line(double x0, double y0, double x1, double y1, double width, int color, float alpha);

    void box(double x0, double y0, double x1, double y1, int color, float alpha);

    /** A circle or an arc, degrees clockwise from the top. */
    void ring(double x, double y, double radius, double width, double from, double to, int color, float alpha);

    /** A filled shape, {x, y} by turns. */
    void shape(double[] points, int color, float alpha);

    /**
     * @param room  the text shrinks to this width, 0: any width
     * @param angle degrees clockwise it is turned by about its point
     */
    void text(String text, double x, double y, double height, Align align, double room, double angle, int color, float alpha);

    void image(String texture, double x0, double y0, double x1, double y1, float alpha);

    /**
     * @param x     where the figures' own zero is
     * @param scale of their places, the width is in pixels already
     * @param turn  degrees clockwise about their zero
     */
    default void bulk(SightBulk bulk, double x, double y, double scale, double turn, double width, int color, float alpha) {
        double cos = Math.cos(Math.toRadians(turn)) * scale, sin = Math.sin(Math.toRadians(turn)) * scale;
        float[] p = bulk.points();
        double[] at = new double[bulk.filled() ? 8 : 4];
        for (int i = 0; i + at.length <= p.length; i += at.length) {
            for (int j = 0; j < at.length; j += 2) {
                at[j] = x + p[i + j] * cos - p[i + j + 1] * sin;
                at[j + 1] = y + p[i + j] * sin + p[i + j + 1] * cos;
            }
            int own = bulk.color(i / at.length);
            if (bulk.filled()) shape(at, own == 0 ? color : own, alpha);
            else line(at[0], at[1], at[2], at[3], width, color, alpha);
        }
    }

    enum Align { LEFT, CENTER, RIGHT }
}
