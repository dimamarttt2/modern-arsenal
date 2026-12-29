package dev.modernarsenal.offset.client;

import dev.modernarsenal.core.era.EraPanels.Run;
import dev.modernarsenal.offset.client.Painted.Frame;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Cuts a face into pieces that each show a part of one texture. The texture is laid on from the low end of
 * a panel, but its frame at the high end is taken from the texture's own end, so that no end of a panel is cut off.
 * A texture that is framed and does not connect repeats without its frame inside the panel.
 */
public final class GridCut {

    /** Floats a corner takes: x, y, z, u, v. */
    public static final int STRIDE = 5;
    private static final float EPS = 1e-3F;

    /** Corners with u and v within 0..1 of a texture, and the neighbours it joins: bits for −u, +u, −v, +v. */
    public record Piece(float[] corners, int joins) {}

    /** The convex face {@code corners}, whose u and v are places on the runs. */
    public static List<Piece> cut(float[] corners, Run across, Run down, Frame frame) {
        List<Piece> out = new ArrayList<>();
        for (Piece column : along(corners, 3, across, frame.u(), frame.repeats())) {
            for (Piece cell : along(column.corners, 4, down, frame.v(), frame.repeats())) out.add(new Piece(cell.corners, column.joins | cell.joins << 2));
        }
        return out;
    }

    private static List<Piece> along(float[] face, int axis, Run run, float frame, boolean repeats) {
        float inset = repeats ? 0 : frame, period = 1 - 2 * inset;
        float split = Math.max((run.low() + run.high()) / 2, run.high() - frame);
        float min = Float.MAX_VALUE, max = -Float.MAX_VALUE;
        for (int i = axis; i < face.length; i += STRIDE) {
            min = Math.min(min, face[i]);
            max = Math.max(max, face[i]);
        }
        boolean one = run.high() - run.low() <= 1 + EPS;
        List<Piece> out = new ArrayList<>();
        if (min < split - EPS || max <= split + EPS) {
            float end = max <= split + EPS ? max : split;
            // past the panel's end there are whole textures again
            int cell = min < run.low() - EPS ? (int) Math.floor(min - run.low() + EPS)
                    : Math.max(0, (int) Math.floor((min - run.low() - inset + EPS) / period));
            float from;
            do {
                from = cell > 0 ? run.low() + inset + cell * period : run.low() + cell;
                float to = cell < 0 ? from + 1 : run.low() + inset + (cell + 1) * period;
                piece(out, face, axis, min, max, from, Math.min(to, end), cell > 0 ? from - inset : from, (cell == 0 ? 0 : 1) | (one ? 0 : 2));
                from = to;
                cell++;
            } while (from < end - EPS);
        }
        if (max > split + EPS) {
            float start = Math.max(min, split);
            for (int cell = (int) Math.floor(run.high() - max + EPS); run.high() - cell > start + EPS; cell++) {
                piece(out, face, axis, min, max, Math.max(run.high() - cell - 1, start), run.high() - cell, run.high() - cell - 1,
                        (one ? 0 : 1) | (cell == 0 ? 0 : 2));
            }
        }
        return out;
    }

    /** What of the face lies between the two lines, its texture starting at {@code zero}. */
    private static void piece(List<Piece> out, float[] face, int axis, float min, float max, float from, float to,
                              float zero, int joins) {
        float[] piece = from > min + EPS ? half(face, axis, from, 1) : face.clone();
        if (to < max - EPS) piece = half(piece, axis, to, -1);
        if (piece.length < 3 * STRIDE) return;
        for (int i = axis; i < piece.length; i += STRIDE) piece[i] = Math.clamp(piece[i] - zero, 0, 1);
        out.add(new Piece(piece, joins));
    }

    /** What of the face lies over {@code line} ({@code side} 1) or under it (-1). */
    private static float[] half(float[] face, int axis, float line, int side) {
        float[] out = new float[face.length + 2 * STRIDE];
        int n = 0;
        for (int i = 0; i < face.length; i += STRIDE) {
            int next = (i + STRIDE) % face.length;
            float a = (face[i + axis] - line) * side, b = (face[next + axis] - line) * side;
            if (a >= 0) {
                System.arraycopy(face, i, out, n, STRIDE);
                n += STRIDE;
            }
            if (a > 0 && b < 0 || a < 0 && b > 0) {
                float t = a / (a - b);
                for (int k = 0; k < STRIDE; k++) out[n + k] = face[i + k] + (face[next + k] - face[i + k]) * t;
                n += STRIDE;
            }
        }
        return Arrays.copyOf(out, n);
    }

    /** A texture that just goes on. */
    public static final Frame PLAIN = new Frame(0, 0, true);

    /** A run on whole blocks round {@code low..high}. */
    public static Run grid(float low, float high) {
        return new Run((float) Math.floor(low), (float) Math.ceil(high));
    }

    /** A corner of a piece: where its floats start. */
    @FunctionalInterface
    public interface Corner {
        void at(int index);
    }

    /** The corners of a convex piece as quads, four at a time; a triangle repeats its last one. */
    public static void quads(float[] piece, Corner out) {
        int n = piece.length / STRIDE;
        for (int k = 1; k < n - 1; k += 2) {
            out.at(0);
            out.at(k * STRIDE);
            out.at((k + 1) * STRIDE);
            out.at(Math.min(k + 2, n - 1) * STRIDE);
        }
    }

    private GridCut() {}
}
