package dev.modernarsenal.core.era;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * How far the panels go that covered parts make together. Parts of one cover, turned alike and flush with each other
 * edge to edge, are one panel: the cover's texture is laid from the panel's edges, not from each part's.
 */
public final class EraPanels {

    /** Gaps and steps this small, in blocks, do not part a panel. */
    private static final float EPS = 4E-3F;

    /** Where a panel ends along one axis of a part, from the part's middle. */
    public record Run(float low, float high) {}

    private static final class Box {
        final EraShape shape;
        final float[] low = new float[3], high = new float[3];
        final Float[] ends = new Float[6];

        Box(EraShape shape, Quaternionf back) {
            this.shape = shape;
            Vector3f centre = back.transform(new Vector3f(shape.centre()));
            for (int a = 0; a < 3; a++) {
                low[a] = centre.get(a) - shape.half().get(a);
                high[a] = centre.get(a) + shape.half().get(a);
            }
        }

        float front(float x, float y) {
            float cx = (low[0] + high[0]) / 2, cy = (low[1] + high[1]) / 2, cz = (low[2] + high[2]) / 2;
            return cz + (float) shape.front(x - cx, y - cy);
        }
    }

    /** The boxes of one panel's cover and turn, by where they end along each axis: low ends, then high ones. */
    private static final class Set {
        final Quaternionf turn;
        final List<Integer> parts = new ArrayList<>();
        final List<TreeMap<Float, List<Box>>> ends = new ArrayList<>();

        Set(Quaternionf turn) {
            this.turn = turn;
            for (int i = 0; i < 6; i++) ends.add(new TreeMap<>());
        }
    }

    /** The runs along x, y and z of each shape; those with the same key, not null, may join. */
    public static Run[][] of(List<EraShape> shapes, List<?> keys) {
        Run[][] out = new Run[shapes.size()][3];
        Map<Object, List<Set>> sets = new HashMap<>();
        for (int i = 0; i < out.length; i++) {
            Vector3f half = shapes.get(i).half();
            if (keys.get(i) == null) {
                for (int a = 0; a < 3; a++) out[i][a] = new Run(-half.get(a), half.get(a));
                continue;
            }
            Quaternionf turn = shapes.get(i).rotation();
            List<Set> alike = sets.computeIfAbsent(keys.get(i), k -> new ArrayList<>());
            Set set = alike.stream().filter(s -> Math.abs(s.turn.dot(turn)) > 0.99999F).findFirst().orElse(null);
            if (set == null) alike.add(set = new Set(turn));
            set.parts.add(i);
        }
        for (List<Set> alike : sets.values()) for (Set set : alike) measure(set, shapes, out);
        return out;
    }

    private static void measure(Set set, List<EraShape> shapes, Run[][] out) {
        Quaternionf back = new Quaternionf(set.turn).conjugate();
        Box[] boxes = new Box[set.parts.size()];
        for (int i = 0; i < boxes.length; i++) {
            Box box = boxes[i] = new Box(shapes.get(set.parts.get(i)), back);
            for (int a = 0; a < 3; a++) {
                set.ends.get(a).computeIfAbsent(box.low[a], k -> new ArrayList<>()).add(box);
                set.ends.get(a + 3).computeIfAbsent(box.high[a], k -> new ArrayList<>()).add(box);
            }
        }
        for (int i = 0; i < boxes.length; i++) {
            Box box = boxes[i];
            for (int a = 0; a < 3; a++) {
                float middle = (box.low[a] + box.high[a]) / 2;
                out[set.parts.get(i)][a] = new Run(end(set, box, a, false) - middle, end(set, box, a, true) - middle);
            }
        }
    }

    /** Where the panel ends from the box on along the axis: at the box itself unless others take on its whole side. */
    private static float end(Set set, Box box, int axis, boolean up) {
        int slot = axis + (up ? 3 : 0);
        if (box.ends[slot] != null) return box.ends[slot];
        float own = up ? box.high[axis] : box.low[axis];
        box.ends[slot] = own;
        int b = axis == 0 ? 1 : 0, c = axis == 2 ? 1 : 2;
        float covered = 0, end = up ? Float.MAX_VALUE : -Float.MAX_VALUE;
        for (List<Box> at : set.ends.get(up ? axis : axis + 3).subMap(own - EPS, true, own + EPS, true).values()) {
            for (Box next : at) {
                float wide = Math.min(box.high[b], next.high[b]) - Math.max(box.low[b], next.low[b]);
                if (next == box || wide <= EPS) continue;
                if (axis == 2) {
                    float tall = Math.min(box.high[c], next.high[c]) - Math.max(box.low[c], next.low[c]);
                    if (tall <= EPS) continue;
                    covered += wide * tall;
                } else {
                    if (!flush(box, next, axis, own)) continue;
                    covered += wide;
                }
                float further = end(set, next, axis, up);
                end = up ? Math.min(end, further) : Math.max(end, further);
            }
        }
        float side = box.high[b] - box.low[b];
        float whole = axis == 2 ? side * (box.high[c] - box.low[c]) : side;
        if (covered >= whole * 0.98F) box.ends[slot] = end;
        return box.ends[slot];
    }

    /** Whether the backs and the fronts of the two go on into each other over the edge at {@code at}. */
    private static boolean flush(Box one, Box other, int axis, float at) {
        if (Math.abs(one.low[2] - other.low[2]) > EPS) return false;
        int along = 1 - axis;
        for (float t : new float[] {Math.max(one.low[along], other.low[along]), Math.min(one.high[along], other.high[along])}) {
            float x = axis == 0 ? at : t, y = axis == 0 ? t : at;
            if (Math.abs(one.front(x, y) - other.front(x, y)) > EPS) return false;
        }
        return true;
    }

    private EraPanels() {}
}
