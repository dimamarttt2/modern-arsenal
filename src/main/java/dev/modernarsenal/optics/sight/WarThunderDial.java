package dev.modernarsenal.optics.sight;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * A range dial an author drew by hand, circle by circle or line by line: rows of circles 100 m apart that turn under an index. Their
 * spacing is the drop of one War Thunder shell, so the dial is turned to the range set instead, whatever is loaded.
 * Angles are degrees, clockwise from the right, as the marks stand at range 0.
 */
final class WarThunderDial {

    private static final int STEP = 100, MIN_MARKS = 8, MAX_MARKS = 300, MAX_LINES = 12_000;
    /** Neighbouring marks draw apart slowly; a wider gap is the end of a row. */
    private static final double GAP = 1.7, POINTER = 15;
    private static final double TOP = 270, SAME_RADIUS = 0.0015, MARK_SIZE = 0.02;

    private final double rate;
    private final int way;
    private final List<double[]> rows;
    /** The row read under the index at the top. */
    private final int main;
    /** The rows with a pointer of their own, which goes along the marks while the dial turns as one. */
    private final boolean[] pointed;

    private WarThunderDial(double rate, int way, List<double[]> rows, List<Double> moving, List<Double> standing) {
        this.rate = rate;
        this.way = way;
        this.rows = rows;
        int top = 0;
        for (int i = 1; i < rows.size(); i++) if (apart(rows.get(i)[0], TOP) < apart(rows.get(top)[0], TOP)) top = i;
        main = top;
        pointed = new boolean[rows.size()];
        for (double p : moving) if (pointer(p) >= 0) pointed[pointer(p)] = true;
        // read at a line that stands, a row has to turn by itself
        for (double p : standing) if (pointer(p) >= 0) pointed[pointer(p)] = false;
    }

    private record Mark(double angle, double radius, double rate) {}

    /** The dial of a sight, null when it has none that can be read. */
    static WarThunderDial of(Blk root) {
        List<Mark> marks = ring(circles(root));
        if (marks.size() < MIN_MARKS) marks = ring(drawn(root));
        if (marks.size() < MIN_MARKS) return null;
        double rate = marks.getFirst().rate;
        List<Double> moving = new ArrayList<>(), standing = new ArrayList<>(), indexes = new ArrayList<>(List.of(TOP));
        for (Blk b : root.all("drawLines", "line")) {
            double[] l = b.numbers("line", 0, 0, 0, 0);
            double x = (l[0] + l[2]) / 2, y = (l[1] + l[3]) / 2;
            if (!b.flag("moveRadial", false) || b.flag("thousandth", false) || belongs(rate(b, x, y), rate)) continue;
            indexes.add(angle(b, x, y));
            (rate(b, x, y) != 0 ? moving : standing).add(angle(b, x, y));
        }
        // the dial turns towards the index, so the marks of longer ranges stand the other way
        int way = rate < 0 ? 1 : -1;
        List<double[]> rows = rows(marks, way, indexes);
        return rows.isEmpty() ? null : new WarThunderDial(rate, way, rows, moving, standing);
    }

    /** The marks of the radius most of them stand at. */
    private static List<Mark> ring(List<Mark> marks) {
        List<Mark> best = List.of();
        for (Mark m : marks) {
            List<Mark> same = marks.stream().filter(o -> Math.abs(o.radius - m.radius) < SAME_RADIUS).toList();
            if (same.size() > best.size()) best = same;
        }
        return best;
    }

    private static List<Mark> circles(Blk root) {
        List<Mark> marks = new ArrayList<>();
        for (Blk b : root.all("drawCircles", "circle")) {
            double[] pos = b.numbers("pos", 0, 0);
            double rate = rate(b, pos[0], pos[1]);
            if (rate != 0 && marks.size() < MAX_MARKS) marks.add(new Mark(angle(b, pos[0], pos[1]), radius(b, pos[0], pos[1]), rate));
        }
        return marks;
    }

    /** Small closed outlines of turning lines, laid end to end. */
    private static List<Mark> drawn(Blk root) {
        Map<String, List<double[]>> ends = new LinkedHashMap<>();
        List<double[]> lines = new ArrayList<>();
        for (Blk b : root.all("drawLines", "line")) {
            double[] l = b.numbers("line", 0, 0, 0, 0);
            double rate = rate(b, (l[0] + l[2]) / 2, (l[1] + l[3]) / 2);
            if (rate == 0 || b.number("radialAngle", 0) != 0 || lines.size() >= MAX_LINES) continue;
            double[] line = {l[0], l[1], l[2], l[3], rate};
            lines.add(line);
            ends.computeIfAbsent(end(l[0], l[1]), k -> new ArrayList<>()).add(line);
            ends.computeIfAbsent(end(l[2], l[3]), k -> new ArrayList<>()).add(line);
        }
        List<Mark> marks = new ArrayList<>();
        Set<double[]> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (double[] first : lines) {
            if (!seen.add(first)) continue;
            List<double[]> shape = new ArrayList<>(List.of(first));
            boolean closed = true;
            double x0 = 9, y0 = 9, x1 = -9, y1 = -9;
            for (int i = 0; i < shape.size(); i++) {
                double[] l = shape.get(i);
                for (int e = 0; e < 4; e += 2) {
                    x0 = Math.min(x0, l[e]);
                    x1 = Math.max(x1, l[e]);
                    y0 = Math.min(y0, l[e + 1]);
                    y1 = Math.max(y1, l[e + 1]);
                    List<double[]> joined = ends.get(end(l[e], l[e + 1]));
                    closed &= joined.size() == 2;
                    for (double[] o : joined) if (seen.add(o)) shape.add(o);
                }
            }
            double x = (x0 + x1) / 2, y = (y0 + y1) / 2;
            if (closed && shape.size() >= 6 && Math.max(x1 - x0, y1 - y0) < MARK_SIZE && marks.size() < MAX_MARKS) {
                marks.add(new Mark(turned(Math.toDegrees(Math.atan2(y, x))), Math.hypot(x, y), first[4]));
            }
        }
        return marks;
    }

    private static String end(double x, double y) {
        return Math.round(x * 1e4) + " " + Math.round(y * 1e4);
    }

    private static List<double[]> rows(List<Mark> marks, int way, List<Double> indexes) {
        double[] a = marks.stream().mapToDouble(m -> turned(m.angle * way)).sorted().distinct().toArray();
        int n = a.length, widest = 0;
        for (int i = 0; i < n; i++) if (gap(a, i) > gap(a, widest)) widest = i;
        List<double[]> rows = new ArrayList<>();
        List<Double> row = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            int at = (widest + i) % n;
            row.add(row.isEmpty() ? a[at] : row.getLast() + gap(a, (at + n - 1) % n));
            double next = gap(a, at), beside = row.size() > 1 ? row.getLast() - row.get(row.size() - 2) : gap(a, (at + 1) % n);
            if (i < n && next <= beside * GAP) continue;
            if (row.size() >= MIN_MARKS) {
                // some rows begin at 100 m, with only the index standing at 0
                double first = row.getFirst(), step = row.get(1) - first;
                for (double index : indexes) {
                    double before = turned(first - index * way);
                    if (before > step / 2 && before < step * GAP) {
                        row.addFirst(first - before);
                        break;
                    }
                }
                rows.add(row.stream().mapToDouble(m -> m * way).toArray());
            }
            row.clear();
        }
        return rows;
    }

    private static double gap(double[] sorted, int i) {
        return i + 1 < sorted.length ? sorted[i + 1] - sorted[i] : sorted[0] + 360 - sorted[i];
    }

    /** How fast a figure goes round. */
    private static double rate(Blk b, double x, double y) {
        double radius = radius(b, x, y);
        return radius > 0 && b.flag("moveRadial", false) && !b.flag("thousandth", false) ? b.number("radialMoveSpeed", 0) / radius : 0;
    }

    private static double radius(Blk b, double x, double y) {
        double[] c = b.numbers("radialCenter", 0, 0);
        return Math.hypot(x - c[0], y - c[1]);
    }

    /** Whether a figure turns together with the marks; a pointer goes at a speed of its own. */
    private static boolean belongs(double rate, double dial) {
        return rate / dial > 0.6 && rate / dial < 1.6;
    }

    /** Where a figure stands on the dial. */
    static double angle(Blk b, double x, double y) {
        double[] c = b.numbers("radialCenter", 0, 0);
        return turned(Math.toDegrees(Math.atan2(y - c[1], x - c[0])) - b.number("radialAngle", 0));
    }

    private static double turned(double a) {
        return ((a % 360) + 360) % 360;
    }

    private static double apart(double a, double b) {
        double d = turned(a - b);
        return Math.min(d, 360 - d);
    }

    private int pointer(double angle) {
        for (int i = 0; i < rows.size(); i++) if (i != main && apart(rows.get(i)[0], angle) < POINTER) return i;
        return -1;
    }

    /** By how much a turning figure standing there is turned at the range set, a formula. */
    String turn(Blk b, double x, double y) {
        double angle = angle(b, x, y);
        if (!belongs(rate(b, x, y), rate)) {
            int row = pointer(angle);
            if (row < 0) return "0";
            // every pointer of a row at one mark: the author set them apart for the zeroes of his shells
            String start = String.format(Locale.ROOT, "%.3f", turned(rows.get(row)[0] - angle + 180) - 180);
            return pointed[row] ? start + "+" + turned(row) + "-" + turned(main) : start;
        }
        int near = main;
        double best = Double.MAX_VALUE;
        for (int i = 0; i < rows.size(); i++) {
            for (double m : rows.get(i)) {
                if (apart(m, angle) >= best) continue;
                best = apart(m, angle);
                near = i;
            }
        }
        return "0-" + turned(pointed[near] ? main : near);
    }

    /** How a row is turned, clockwise when its longer ranges stand that way. */
    private String turned(int row) {
        return (way > 0 ? "" : "-1*") + travel(row);
    }

    private static String travel(int row) {
        return "dial" + row;
    }

    /** How far along each row the range set is, degrees. */
    Map<String, String> vars() {
        Map<String, String> vars = new LinkedHashMap<>();
        vars.put("dialrange", "or(range,0)");
        for (int i = 0; i < rows.size(); i++) vars.put(travel(i), along(rows.get(i), 0, rows.get(i).length - 1));
        return vars;
    }

    private static String along(double[] row, int from, int to) {
        if (to - from > 1) {
            int half = (from + to) / 2;
            return "(dialrange<" + half * STEP + "?" + along(row, from, half) + ":" + along(row, half, to) + ")";
        }
        return String.format(Locale.ROOT, "(%.3f+(%.5f)*(min(dialrange,%d)-%d))", Math.abs(row[from] - row[0]), Math.abs(row[to] - row[from]) / STEP, to * STEP, from * STEP);
    }

    @Override
    public String toString() {
        StringBuilder s = new StringBuilder("way " + way);
        for (int i = 0; i < rows.size(); i++) s.append(String.format(Locale.ROOT, ", %s%s %.0f..%.0f x%d", i == main ? "main" : "row", pointed[i] ? " pointed" : "",
                rows.get(i)[0], rows.get(i)[rows.get(i).length - 1], rows.get(i).length));
        return s.toString();
    }
}
