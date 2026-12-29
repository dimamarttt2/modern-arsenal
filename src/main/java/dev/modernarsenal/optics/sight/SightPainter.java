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

    enum Align { LEFT, CENTER, RIGHT }
}
