package dev.modernarsenal.weapons.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.modernarsenal.offset.client.Cover;
import dev.modernarsenal.weapons.Fittings;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.IntPredicate;

/**
 * A machine gun built from boxes and prisms, from {@code assets/<ns>/gun_models/<model>.json}: parts in a colour the
 * palette gives a texture ({@code textures}) wear it on a 16 px grid, the rest are flat. Millimetres of the real gun, the origin on the trunnion, x right,
 * y up, z back (the barrel along -z). Drawn at {@code scale} times life size; only the barrel follows the profile's
 * muzzle: parts marked {@code barrel} grow or shrink in length to it, parts marked {@code muzzle} move with it. The
 * mount is two more groups about the same origin: {@code base} turns with the mount only, {@code cradle} also with
 * the gun's swivel on its carriage; a part marked {@code post} reaches down to the floor under the pivot. Parts in
 * a colour the palette lists under {@code material} take the texture of the material the mount is covered with.
 * A part may also be a mesh: {@code vertices} and {@code faces} (3 or 4 vertex indices each), drawn from both sides
 * unless {@code closed} (wound counter-clockwise seen from outside); a mesh has no role and gets no bevels. A part
 * with {@code when} is there only with that fitting of a station ({@link Fittings#has}). {@code belt} is the
 * cartridge belt as a few frames of one link's travel; it turns with the mount.
 *
 * @param muzzle the muzzle's distance ahead of the trunnion, mm
 */
public record GunModel(float scale, float muzzle, List<Part> gun, List<Part> cradle, List<Part> base, List<List<Part>> belt) {

    public enum Role { NONE, BARREL, MUZZLE, POST }

    /**
     * A box {from, to} turned by {@code rotate} (degrees about x, y, z, in that order) about its centre, a prism of
     * {@code sides} sides from one end's centre to the other's, radius {@code r0} there and {@code r1} here, or a mesh
     * of {@code faces} (corners in order; null for the others).
     */
    public record Part(boolean prism, Vector3f from, Vector3f to, Vector3f rotate, float r0, float r1, int sides,
                       int color, boolean paint, Role role, List<Vector3f[]> faces, boolean closed, String when) {}

    /**
     * One face: four corners in model pixels and the outward normal; a triangle repeats its last corner. A painted face
     * has the {@code extent} of its patch in blocks ({@link Cover#extents}). {@code light} brightens or darkens it: the
     * rims of a bevel.
     */
    public record Quad(Vector3f[] corners, Vector3f normal, int color, float @Nullable [] extent, float light) {

        Quad(Vector3f[] corners, Vector3f normal, int color) {
            this(corners, normal, color, null, 1);
        }

        /** The corners in blocks. */
        Vector3f[] blocks() {
            Vector3f[] out = new Vector3f[corners.length];
            for (int i = 0; i < out.length; i++) out[i] = new Vector3f(corners[i]).div(16);
            return out;
        }
    }

    /**
     * The hatch ring under a rail or a pintle, in model pixels about the block's centre line on its floor: an arc
     * {@code from}..{@code to} degrees (0 ahead, clockwise from above), {@code width} wide and {@code height} high
     * round {@code radius}, in the colour the material covers.
     */
    public static List<Quad> ring(float radius, float from, float to, float width, float height, float step, int color) {
        int steps = Math.max(1, (int) Math.ceil((to - from) / step));
        float r0 = radius - width / 2, r1 = radius + width / 2;
        List<Quad> faces = new ArrayList<>();
        for (int i = 0; i < steps; i++) {
            double a = Math.toRadians(from + (to - from) * i / steps), b = Math.toRadians(from + (to - from) * (i + 1) / steps);
            Vector3f ia = at(a, r0, 0), ib = at(b, r0, 0), oa = at(a, r1, 0), ob = at(b, r1, 0);
            Vector3f iA = at(a, r0, height), iB = at(b, r0, height), oA = at(a, r1, height), oB = at(b, r1, height);
            Vector3f mid = at((a + b) / 2, 1, 0);
            quad(faces, new Vector3f(0, 1, 0), color, iA, oA, oB, iB);
            quad(faces, new Vector3f(0, -1, 0), color, ia, oa, ob, ib);
            quad(faces, mid, color, oa, ob, oB, oA);
            quad(faces, new Vector3f(mid).negate(), color, ia, ib, iB, iA);
            if (i == 0 && to - from < 360) quad(faces, at(a - Math.PI / 2, 1, 0), color, ia, oa, oA, iA);
            if (i == steps - 1 && to - from < 360) quad(faces, at(b + Math.PI / 2, 1, 0), color, ib, ob, oB, iB);
        }
        List<Quad> out = new ArrayList<>();
        paint(out, faces, Collections.nCopies(faces.size(), 0), part -> false);
        return List.copyOf(out);
    }

    private static Vector3f at(double angle, float r, float y) {
        return new Vector3f((float) (r * Math.sin(angle)), y, (float) (-r * Math.cos(angle)));
    }

    /** The width of a face's bevelled rim, model pixels; a face narrower than three of them stays whole. */
    private static final float BEVEL = 0.4F;

    /** The faces of each group, in model pixels about the pivot. */
    public record Baked(List<Quad> base, List<Quad> cradle, List<Quad> gun, List<List<Quad>> belt) {}

    /**
     * The faces for a profile whose muzzle is {@code muzzlePx} model pixels ahead of the pivot and whose mount stands
     * {@code floorPx} below it.
     */
    public Baked bake(float muzzlePx, float floorPx, Fittings fittings) {
        float k = scale * 16 / 1000F;
        float shift = muzzlePx / k - muzzle;
        float floor = -floorPx / k;
        return new Baked(bake(base, k, shift, floor, fittings), bake(cradle, k, shift, floor, fittings),
                bake(gun, k, shift, floor, fittings), belt.stream().map(f -> bake(f, k, shift, floor, fittings)).toList());
    }

    private static List<Quad> bake(List<Part> all, float k, float shift, float floor, Fittings fittings) {
        List<Part> parts = all.stream().filter(p -> fittings.has(p.when)).toList();
        List<Quad> out = new ArrayList<>(), painted = new ArrayList<>();
        List<Integer> of = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            Part p = parts.get(i);
            Vector3f from = new Vector3f(p.from), to = new Vector3f(p.to);
            switch (p.role) {
                case MUZZLE -> {
                    from.z -= shift;
                    to.z -= shift;
                }
                case BARREL -> {
                    if (from.z < to.z) from.z -= shift;
                    else to.z -= shift;
                }
                case POST -> {
                    if (from.y < to.y) from.y = floor;
                    else to.y = floor;
                }
                case NONE -> {}
            }
            List<Quad> part = new ArrayList<>();
            if (p.faces != null) mesh(part, p.faces, p.color, p.closed);
            else if (p.prism) prism(part, from, to, p.r0, p.r1, p.sides, p.color);
            else box(part, from, to, p.rotate, p.color);
            for (Quad q : part) {
                for (Vector3f c : q.corners) c.mul(k);
            }
            if (fittings.mirrored()) part.replaceAll(GunModel::mirror);
            if (p.paint) {
                painted.addAll(part);
                of.addAll(Collections.nCopies(part.size(), i));
            } else if (p.faces != null) out.addAll(part);
            else for (Quad q : part) out.addAll(bevel(q));
        }
        paint(out, painted, of, part -> parts.get(part).faces == null);
        return List.copyOf(out);
    }

    /** Gives painted faces the extent of the patch they are in: a cover is laid over it whole ({@link Cover}). */
    private static void paint(List<Quad> out, List<Quad> faces, List<Integer> parts, IntPredicate bevel) {
        float[][] extents = Cover.extents(faces.stream().map(Quad::blocks).toList(), faces.stream().map(Quad::normal).toList(), parts);
        for (int i = 0; i < extents.length; i++) {
            Quad q = faces.get(i);
            for (Quad piece : bevel.test(parts.get(i)) ? bevel(q) : List.of(q)) out.add(new Quad(piece.corners, piece.normal, piece.color, extents[i], piece.light));
        }
    }

    private static Quad mirror(Quad q) {
        Vector3f[] c = q.corners;
        Vector3f[] out = new Vector3f[4];
        // the first corner stays first, so a triangle still repeats its last one
        for (int i = 0; i < 4; i++) out[i] = new Vector3f(c[(4 - i) % 4]).mul(-1, 1, 1);
        if (c[2].equals(c[3])) {
            out[1] = new Vector3f(c[2]).mul(-1, 1, 1);
            out[2] = new Vector3f(c[1]).mul(-1, 1, 1);
            out[3] = new Vector3f(out[2]);
        }
        return new Quad(out, new Vector3f(q.normal).mul(-1, 1, 1), q.color, q.extent, q.light);
    }

    /**
     * The face with a bevelled rim, as a machined edge catches the light: an inner face and four strips round it, the
     * upper one lighter, the lower darker, the sides a little darker; the rims of a top face lighter, of a bottom face
     * darker. A triangle or a face too narrow for it stays whole.
     */
    private static List<Quad> bevel(Quad q) {
        Vector3f[] c = q.corners;
        for (int i = 0; i < 4; i++) {
            if (c[i].distance(c[(i + 1) % 4]) < 3 * BEVEL) return List.of(q);
        }
        Vector3f centre = new Vector3f(c[0]).add(c[1]).add(c[2]).add(c[3]).mul(0.25F);
        Vector3f[] in = new Vector3f[4];
        for (int i = 0; i < 4; i++) {
            Vector3f next = new Vector3f(c[(i + 1) % 4]).sub(c[i]).normalize(BEVEL);
            Vector3f prev = new Vector3f(c[(i + 3) % 4]).sub(c[i]).normalize(BEVEL);
            in[i] = new Vector3f(c[i]).add(next).add(prev);
        }
        List<Quad> out = new ArrayList<>(5);
        out.add(new Quad(in, q.normal, q.color, null, q.light));
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            Vector3f edge = new Vector3f(c[i]).add(c[j]).mul(0.5F).sub(centre).normalize();
            float light = q.normal.y > 0.7F ? 1.15F : q.normal.y < -0.7F ? 0.8F
                    : edge.y > 0.5F ? 1.2F : edge.y < -0.5F ? 0.7F : 0.88F;
            out.add(new Quad(new Vector3f[]{new Vector3f(c[i]), new Vector3f(c[j]), new Vector3f(in[j]), new Vector3f(in[i])},
                    q.normal, q.color, null, q.light * light));
        }
        return out;
    }

    private static void box(List<Quad> out, Vector3f a, Vector3f b, Vector3f rotate, int color) {
        Vector3f centre = new Vector3f(a).add(b).mul(0.5F);
        Matrix3f turn = new Matrix3f().rotateXYZ((float) Math.toRadians(rotate.x), (float) Math.toRadians(rotate.y),
                (float) Math.toRadians(rotate.z));
        Vector3f[] c = new Vector3f[8];
        for (int i = 0; i < 8; i++) {
            Vector3f v = new Vector3f((i & 1) == 0 ? a.x : b.x, (i & 2) == 0 ? a.y : b.y, (i & 4) == 0 ? a.z : b.z);
            c[i] = turn.transform(v.sub(centre)).add(centre);
        }
        int[][] faces = {{0, 2, 6, 4}, {1, 5, 7, 3}, {0, 4, 5, 1}, {2, 3, 7, 6}, {0, 1, 3, 2}, {4, 6, 7, 5}};
        float[][] normals = {{-1, 0, 0}, {1, 0, 0}, {0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}};
        for (int f = 0; f < 6; f++) {
            Vector3f n = turn.transform(new Vector3f(normals[f][0], normals[f][1], normals[f][2]));
            quad(out, n, color, c[faces[f][0]], c[faces[f][1]], c[faces[f][2]], c[faces[f][3]]);
        }
    }

    private static void prism(List<Quad> out, Vector3f from, Vector3f to, float r0, float r1, int sides, int color) {
        Vector3f axis = new Vector3f(to).sub(from);
        if (axis.lengthSquared() < 1e-6F) return;
        axis.normalize();
        Vector3f u = Math.abs(axis.y) < 0.9F ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
        u.sub(new Vector3f(axis).mul(u.dot(axis))).normalize();
        Vector3f v = new Vector3f(axis).cross(u);
        Vector3f[] ring0 = new Vector3f[sides], ring1 = new Vector3f[sides];
        for (int i = 0; i < sides; i++) {
            // a face, not an edge, on top
            double a = 2 * Math.PI * (i + 0.5) / sides;
            Vector3f d = new Vector3f(u).mul((float) Math.cos(a)).add(new Vector3f(v).mul((float) Math.sin(a)));
            ring0[i] = new Vector3f(d).mul(r0).add(from);
            ring1[i] = new Vector3f(d).mul(r1).add(to);
        }
        for (int i = 0; i < sides; i++) {
            int j = (i + 1) % sides;
            double mid = 2 * Math.PI * (i + 1) / sides;
            Vector3f n = new Vector3f(u).mul((float) Math.cos(mid)).add(new Vector3f(v).mul((float) Math.sin(mid)));
            quad(out, n, color, ring0[i], ring0[j], ring1[j], ring1[i]);
        }
        for (int i = 1; i + 1 < sides; i++) {
            quad(out, new Vector3f(axis).negate(), color, ring0[0], ring0[i], ring0[i + 1], ring0[i + 1]);
            quad(out, new Vector3f(axis), color, ring1[0], ring1[i], ring1[i + 1], ring1[i + 1]);
        }
    }

    /**
     * A mesh's faces: a closed mesh's as wound (counter-clockwise seen from outside), any other's twice, one facing each
     * way, since an open sheet is seen from both sides and a mesh from an editor does not keep one winding.
     */
    private static void mesh(List<Quad> out, List<Vector3f[]> faces, int color, boolean closed) {
        for (Vector3f[] f : faces) {
            Vector3f normal = new Vector3f(f[1]).sub(f[0]).cross(new Vector3f(f[2]).sub(f[0]));
            if (normal.lengthSquared() < 1e-12F) continue;
            Vector3f d = f.length > 3 ? f[3] : f[2];
            quad(out, normal, color, f[0], f[1], f[2], d);
            if (!closed) quad(out, normal.negate(), color, f[0], f[1], f[2], d);
        }
    }

    /** A face wound so it faces along its normal (the solid layer culls the back). */
    private static void quad(List<Quad> out, Vector3f normal, int color, Vector3f a, Vector3f b, Vector3f c, Vector3f d) {
        Vector3f cross = new Vector3f(b).sub(a).cross(new Vector3f(c).sub(a));
        Vector3f[] corners = cross.dot(normal) >= 0
                ? new Vector3f[]{new Vector3f(a), new Vector3f(b), new Vector3f(c), new Vector3f(d)}
                : new Vector3f[]{new Vector3f(a), new Vector3f(d), new Vector3f(c), new Vector3f(b)};
        out.add(new Quad(corners, new Vector3f(normal).normalize(), color));
    }

    /** The shared colours by name, those a material covers, and the size models are drawn at unless they say. */
    record Palette(float scale, Map<String, Integer> colors, java.util.Set<String> material,
                   Map<String, ResourceLocation> textures) {

        /** Whether faces of the colour are cut on the texture grid. */
        boolean painted(String name) {
            return material.contains(name) || textures.containsKey(name);
        }


        static Palette parse(JsonObject json) {
            Map<String, Integer> colors = new java.util.HashMap<>();
            GsonHelper.getAsJsonObject(json, "colors").entrySet()
                    .forEach(e -> colors.put(e.getKey(), Integer.parseInt(e.getValue().getAsString().substring(1), 16)));
            java.util.Set<String> material = new java.util.HashSet<>();
            GsonHelper.getAsJsonArray(json, "material", new JsonArray()).forEach(e -> material.add(e.getAsString()));
            Map<String, ResourceLocation> textures = new java.util.HashMap<>();
            GsonHelper.getAsJsonObject(json, "textures", new JsonObject()).entrySet()
                    .forEach(e -> textures.put(e.getKey(), ResourceLocation.parse(e.getValue().getAsString())));
            return new Palette(GsonHelper.getAsFloat(json, "scale", 1), Map.copyOf(colors), java.util.Set.copyOf(material),
                    Map.copyOf(textures));
        }
    }

    /**
     * A model file: {@code parts} of the gun, {@code cradle} and {@code base} of the mount; {@code parent} lends its
     * parts of each group, scale and muzzle. Colours are names in the palette or #rrggbb.
     */
    static GunModel parse(JsonObject json, Palette palette, java.util.function.Function<String, GunModel> parents) {
        GunModel parent = json.has("parent") ? parents.apply(GsonHelper.getAsString(json, "parent")) : null;
        float scale = GsonHelper.getAsFloat(json, "scale", parent != null ? parent.scale : palette.scale());
        float muzzle = GsonHelper.getAsFloat(json, "muzzle", parent != null ? parent.muzzle : 0);
        if (muzzle <= 0) throw new IllegalArgumentException("a gun model needs its muzzle");
        return new GunModel(scale, muzzle, group(json, "parts", parent == null ? List.of() : parent.gun, palette),
                group(json, "cradle", parent == null ? List.of() : parent.cradle, palette),
                group(json, "base", parent == null ? List.of() : parent.base, palette),
                belt(json, parent == null ? List.of() : parent.belt, palette));
    }

    private static List<List<Part>> belt(JsonObject json, List<List<Part>> inherited, Palette palette) {
        if (!json.has("belt")) return inherited;
        List<List<Part>> frames = new ArrayList<>();
        for (JsonElement frame : GsonHelper.getAsJsonArray(json, "belt")) frames.add(parts(frame.getAsJsonArray(), palette));
        return List.copyOf(frames);
    }

    private static List<Part> parts(JsonArray json, Palette palette) {
        List<Part> parts = new ArrayList<>();
        for (JsonElement e : json) parts.add(part(e.getAsJsonObject(), palette));
        return parts;
    }

    private static List<Part> group(JsonObject json, String key, List<Part> inherited, Palette palette) {
        List<Part> parts = new ArrayList<>(inherited);
        if (json.has(key)) parts.addAll(parts(GsonHelper.getAsJsonArray(json, key), palette));
        return List.copyOf(parts);
    }

    private static Part part(JsonObject p, Palette palette) {
        String color = GsonHelper.getAsString(p, "color");
        String when = GsonHelper.getAsString(p, "when", "");
        Fittings.DEFAULT.has(when);
        if (p.has("faces")) {
            List<Vector3f> vertices = new ArrayList<>();
            for (JsonElement v : GsonHelper.getAsJsonArray(p, "vertices")) vertices.add(vec(v.getAsJsonArray()));
            List<Vector3f[]> faces = new ArrayList<>();
            for (JsonElement f : GsonHelper.getAsJsonArray(p, "faces")) {
                JsonArray idx = f.getAsJsonArray();
                Vector3f[] corners = new Vector3f[idx.size()];
                for (int i = 0; i < corners.length; i++) corners[i] = vertices.get(idx.get(i).getAsInt());
                faces.add(corners);
            }
            return new Part(false, new Vector3f(), new Vector3f(), new Vector3f(), 0, 0, 0, color(color, palette),
                    palette.painted(color), Role.NONE, List.copyOf(faces), GsonHelper.getAsBoolean(p, "closed", false), when);
        }
        boolean prism = p.has("r") || p.has("r0");
        float r0 = GsonHelper.getAsFloat(p, "r0", GsonHelper.getAsFloat(p, "r", 0));
        return new Part(prism, vec(GsonHelper.getAsJsonArray(p, "from")), vec(GsonHelper.getAsJsonArray(p, "to")),
                p.has("rotate") ? vec(GsonHelper.getAsJsonArray(p, "rotate")) : new Vector3f(), r0,
                GsonHelper.getAsFloat(p, "r1", r0), GsonHelper.getAsInt(p, "sides", 8),
                color(color, palette), palette.painted(color),
                Role.valueOf(GsonHelper.getAsString(p, "role", "none").toUpperCase()), null, true, when);
    }

    private static int color(String name, Palette palette) {
        if (name.startsWith("#")) return Integer.parseInt(name.substring(1), 16);
        Integer c = palette.colors().get(name);
        if (c == null) throw new IllegalArgumentException("no colour " + name);
        return c;
    }

    private static Vector3f vec(JsonArray a) {
        return new Vector3f(a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat());
    }
}
