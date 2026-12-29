package dev.modernarsenal.optics.sight;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeMap;
import java.util.function.DoubleUnaryOperator;

/**
 * Which ranges a scale marks, picked from the flight itself (the same as {@code ranges} of tools/sight/core.js, with the
 * same outcome). A round that falls or stops sooner gets the real sight's marks at finer ranges, a flat one coarser.
 * Left out: what the round does not reach, what leaves the scale's room and what stands too close. A sight far from the
 * barrel sees near ranges fold back over the far ones: of those only long marks stay, where there is room.
 *
 * @param flight whose: {@code gun}, {@code mg}, AP, HEAT, HE
 * @param every  metres between the marks of each level, long marks first
 * @param last   the last range, NaN: all the flight
 * @param room   pixels behind and ahead of the zero line
 * @param gap    least pixels between ticks and between long marks
 * @param side   how far marks may go to the left and right
 * @param show   the level drawn, -1: all
 * @param zero   the zero line is a mark too
 */
record SightRanges(String flight, double[] every, double last, double[] room, double[] gap, double[] side, int show, boolean zero) {

    private static final double[] FINER = {1, 0.5, 0.2, 0.1, 0.05, 0.02}, COARSER = {2, 5, 10}, NICE = {10, 20, 25, 50};

    /** @param set the side angle taken off at the range set */
    double[] pick(SightData.Flight f, DoubleUnaryOperator px, double set) {
        return new Pick(f, px, set).run();
    }

    private static boolean nice(double v) {
        while (v >= 100) v /= 10;
        double x = v;
        return Arrays.stream(NICE).anyMatch(q -> Math.abs(x - q) < 1e-6);
    }

    private boolean fits(double f) {
        return f == 1 || Arrays.stream(every).allMatch(v -> nice(v * f));
    }

    private double[] steps(double f) {
        return Arrays.stream(every).map(v -> Math.floor(v * f * 1000 + 0.5) / 1000).toArray();
    }

    private final class Pick {

        private final SightData.Flight f;
        private final DoubleUnaryOperator px;
        private final double set, unit, end;
        private double reach, turn;

        Pick(SightData.Flight f, DoubleUnaryOperator px, double set) {
            this.f = f;
            this.px = px;
            this.set = set;
            unit = f.step();
            end = f.drops().length * unit;
        }

        /** Where the mark of a range stands from the zero line; null when it has none. */
        private double[] seen(double r) {
            if (r < unit || r > end) return null;
            double y = px.applyAsDouble(f.drop(r)), x = px.applyAsDouble(f.side(r) - set);
            return y >= -room[0] && y <= room[1] && !Double.isNaN(x) ? new double[]{Math.max(-side[0], Math.min(side[1], x)), y} : null;
        }

        /** How far apart marks this many metres apart stand on the whole. */
        private double space(double s) {
            double a = Math.ceil(Math.max(turn, unit) / s - 1e-6), b = Math.floor(reach / s + 1e-6);
            double[] p = seen(a * s), q = seen(b * s);
            return b > a && p != null && q != null ? (q[1] - p[1]) / (b - a) : Double.POSITIVE_INFINITY;
        }

        private boolean tight(double k) {
            double[] s = steps(k);
            return space(s[s.length - 1]) < gap[0] * 0.75 || space(s[0]) < gap[1] * 0.75;
        }

        private double factor(double last) {
            double k = 1, want = Math.min(3, last / every[0]);
            for (double x : FINER) {
                if (!fits(x)) continue;
                k = x;
                if (reach / (every[0] * x) >= want - 1e-6) break;
            }
            if (k == 1 && tight(1)) for (double x : COARSER) {
                if (!fits(x) || reach / (every[0] * x) < 1) continue;
                k = x;
                if (!tight(x)) break;
            }
            return k;
        }

        double[] run() {
            double least = Double.POSITIVE_INFINITY;
            for (int i = 4; i <= f.drops().length * 4; i++) {
                double r = i * unit / 4;
                double[] p = seen(r);
                if (p == null) continue;
                reach = r;
                if (p[1] < least) {
                    least = p[1];
                    turn = r;
                }
            }
            TreeMap<Double, Integer> marks = new TreeMap<>();
            marks.put(0.0, 0);
            if (reach > 0) {
                if (turn <= unit) turn = 0;
                double to = Double.isNaN(last) ? end : last;
                reach = Math.min(reach, to);
                mark(marks, steps(factor(to)));
            }
            if (!zero) marks.remove(0.0);
            return marks.entrySet().stream().filter(m -> show < 0 || m.getValue() == show).mapToDouble(m -> m.getKey()).toArray();
        }

        private void mark(TreeMap<Double, Integer> marks, double[] step) {
            double whole = step[0];
            List<double[]> at = new ArrayList<>();
            for (int i = (int) Math.floor(reach / whole + 1e-6); i >= 1; i--) {
                double[] p = seen(i * whole);
                if (p == null || Math.abs(p[1]) < gap[1]
                        || at.stream().anyMatch(q -> Math.abs(p[1] - q[1]) < gap[1] && Math.abs(p[0] - q[0]) < 3 * gap[1])) continue;
                at.add(p);
                marks.put(i * whole, 0);
            }
            for (int i = 0; i * whole < reach; i++) {
                double next = (i + 1) * whole;
                if (!marks.containsKey(i * whole) || i * whole < turn || next <= reach && !marks.containsKey(next)) continue;
                for (int level = 1; level < step.length; level++) {
                    double s = step[level];
                    int n = (int) Math.floor(whole / s + 0.5);
                    List<Double> found = new ArrayList<>(), ys = new ArrayList<>();
                    ys.add(i == 0 ? 0 : seen(i * whole)[1]);
                    for (int j = i * n + 1; j < (i + 1) * n; j++) {
                        double[] p = j * s <= reach ? seen(j * s) : null;
                        if (p == null) continue;
                        found.add(j * s);
                        ys.add(p[1]);
                    }
                    if (marks.containsKey(next)) ys.add(seen(next)[1]);
                    boolean apart = true;
                    for (int j = 1; j < ys.size(); j++) apart &= ys.get(j) - ys.get(j - 1) >= gap[0];
                    if (!apart) break;
                    for (double r : found) marks.putIfAbsent(r, level);
                }
            }
        }
    }
}
