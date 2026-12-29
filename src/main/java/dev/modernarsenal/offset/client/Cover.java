package dev.modernarsenal.offset.client;

import dev.modernarsenal.core.era.EraPanels.Run;
import dev.modernarsenal.offset.OffsetBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.NyliumBlock;
import net.minecraft.world.level.block.SnowyDirtBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The block a part is covered with, as every covered part of ours shows it: reactive armour, machine guns, channels.
 * Each side of the part wears that side of the block, every layer of its model, at its own scale; how the texture lies
 * on a panel is up to {@link GridCut}.
 */
public record Cover(BlockState material, Painted.Skins skins, BlockAndTintGetter level, BlockPos at) {

    /** One vertex of a covered face: its place, colour, atlas u and v, and the way it faces. */
    public record Vertex(float x, float y, float z, int color, float u, float v, Vector3f normal) {}

    /** A piece of a face, its corners as {@link GridCut} leaves them, in one layer of the block's model. */
    @FunctionalInterface
    public interface Out {
        void piece(float[] corners, Painted.Skin skin);
    }

    public static Cover of(BlockState material, BlockAndTintGetter level, BlockPos at) {
        return new Cover(material, Painted.skins(material), level, at);
    }

    /** The host's cover, null when it has none. */
    public static @Nullable Cover of(OffsetBlockEntity host) {
        return host.material() == null || host.getLevel() == null ? null : of(host.material(), host.getLevel(), host.getBlockPos());
    }

    public int colour(int tint) {
        return 0xFF000000 | (tint < 0 ? 0xFFFFFF : Minecraft.getInstance().getBlockColors().getColor(material, level, at, tint));
    }

    /** What a mesh in this cover is kept by: the block, and its tints where it stands. */
    public Object key() {
        return List.of(material, Arrays.stream(skins.tints()).map(this::colour).boxed().toList());
    }

    /** Whether it grows on top of its sides: below the panel's upper edge there is bare soil, as under turf in the world. */
    private boolean turf() {
        return material.getBlock() instanceof SnowyDirtBlock || material.getBlock() instanceof NyliumBlock;
    }

    /** Lays the block's {@code side} on a convex face whose corners' u and v are places on the panel's runs. */
    public void lay(Direction side, float[] corners, Run across, Run down, Out out) {
        boolean turf = turf() && side.getAxis() != Direction.Axis.Y;
        for (GridCut.Piece piece : GridCut.cut(corners, across, down, skins.frame(side))) {
            Direction shown = turf && (piece.joins() & 4) != 0 ? Direction.DOWN : side;
            for (Painted.Skin skin : skins.layers(shown, piece.joins())) out.piece(piece.corners(), skin);
        }
    }

    /**
     * Covers a face of a model, corners in blocks, on its patch's {@code extent} ({@link #extents}). A texture with no
     * frame lies on one grid instead: it runs on from part to part, and faces of two parts that coincide match.
     */
    public void face(Vector3f[] corners, Vector3f normal, float[] extent, float light, List<Vertex> out) {
        Direction side = side(normal);
        boolean plain = skins.frame(side).equals(GridCut.PLAIN) && !turf();
        Run across = plain ? GridCut.grid(extent[0], extent[1]) : new Run(extent[0], extent[1]);
        Run down = plain ? GridCut.grid(extent[2], extent[3]) : new Run(extent[2], extent[3]);
        lay(side, corners(corners, side), across, down, (piece, skin) -> {
            int color = lit(colour(skin.tint()), light);
            GridCut.quads(piece, i -> out.add(new Vertex(piece[i], piece[i + 1], piece[i + 2], color,
                    skin.u(piece[i + 3], piece[i + 4]), skin.v(piece[i + 3], piece[i + 4]), normal)));
        });
    }

    public static int lit(int color, float light) {
        return 0xFF000000 | Math.min(255, (int) ((color >> 16 & 255) * light)) << 16
                | Math.min(255, (int) ((color >> 8 & 255) * light)) << 8 | Math.min(255, (int) ((color & 255) * light));
    }

    /** The side of the block a face shows: the one it faces most. */
    public static Direction side(Vector3f n) {
        float ax = Math.abs(n.x), ay = Math.abs(n.y), az = Math.abs(n.z);
        if (ax >= ay && ax >= az) return n.x > 0 ? Direction.EAST : Direction.WEST;
        if (ay >= az) return n.y > 0 ? Direction.UP : Direction.DOWN;
        return n.z > 0 ? Direction.SOUTH : Direction.NORTH;
    }

    /** Corners for {@link GridCut}: u runs along z (x sides) or x, v along -y or z (y sides), as on the block's own faces. */
    public static float[] corners(Vector3f[] corners, Direction side) {
        float[] out = new float[corners.length * GridCut.STRIDE];
        for (int i = 0; i < corners.length; i++) {
            Vector3f c = corners[i];
            int at = i * GridCut.STRIDE;
            out[at] = c.x;
            out[at + 1] = c.y;
            out[at + 2] = c.z;
            out[at + 3] = side.getAxis() == Direction.Axis.X ? c.z : c.x;
            out[at + 4] = side.getAxis() == Direction.Axis.Y ? c.z : -c.y;
        }
        return out;
    }

    /**
     * For each face of a model, corners in blocks, how far its patch goes: least and greatest u, then v. A patch is the
     * faces of one part ({@code parts}, by face) that show the same side and meet edge to edge; a texture is laid over it
     * as a whole. Faces that lie on one another are in one patch whatever their parts, so that they match and do not flicker.
     */
    public static float[][] extents(List<Vector3f[]> faces, List<Vector3f> normals, List<Integer> parts) {
        int[] root = new int[faces.size()];
        Map<String, Integer> edges = new HashMap<>();
        Map<List<Integer>, List<Integer>> planes = new HashMap<>();
        for (int i = 0; i < root.length; i++) {
            root[i] = i;
            Vector3f[] c = faces.get(i);
            for (int e = 0; e < c.length; e++) {
                String a = key(c[e]), b = key(c[(e + 1) % c.length]);
                if (a.equals(b)) continue;
                Integer other = edges.putIfAbsent(parts.get(i) + " " + side(normals.get(i)) + (a.compareTo(b) < 0 ? a + b : b + a), i);
                if (other != null) root[find(root, i)] = find(root, other);
            }
            Vector3f n = normals.get(i);
            planes.computeIfAbsent(List.of(Math.round(n.x * 100), Math.round(n.y * 100), Math.round(n.z * 100), Math.round(n.dot(c[0]) * 1024)),
                    k -> new ArrayList<>()).add(i);
        }
        for (List<Integer> plane : planes.values()) {
            for (int a = 0; a < plane.size(); a++) {
                for (int b = a + 1; b < plane.size(); b++) {
                    int one = plane.get(a), other = plane.get(b);
                    if (find(root, one) != find(root, other) && overlap(faces.get(one), faces.get(other), normals.get(one))) {
                        root[find(root, one)] = find(root, other);
                    }
                }
            }
        }
        float[][] patches = new float[root.length][], out = new float[root.length][];
        for (int i = 0; i < root.length; i++) {
            int patch = find(root, i);
            if (patches[patch] == null) patches[patch] = new float[] {Float.MAX_VALUE, -Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE};
            float[] r = out[i] = patches[patch];
            float[] c = corners(faces.get(i), side(normals.get(i)));
            for (int at = 0; at < c.length; at += GridCut.STRIDE) {
                r[0] = Math.min(r[0], c[at + 3]);
                r[1] = Math.max(r[1], c[at + 3]);
                r[2] = Math.min(r[2], c[at + 4]);
                r[3] = Math.max(r[3], c[at + 4]);
            }
        }
        return out;
    }

    /** Whether two convex faces in one plane lie on one another: no line along an edge parts them. */
    private static boolean overlap(Vector3f[] one, Vector3f[] other, Vector3f normal) {
        for (Vector3f[] face : List.of(one, other)) {
            for (int i = 0; i < face.length; i++) {
                Vector3f across = new Vector3f(face[(i + 1) % face.length]).sub(face[i]).cross(normal);
                if (across.lengthSquared() < 1e-9F) continue;
                across.normalize();
                float low = -Float.MAX_VALUE, high = Float.MAX_VALUE;
                for (Vector3f[] f : List.of(one, other)) {
                    float min = Float.MAX_VALUE, max = -Float.MAX_VALUE;
                    for (Vector3f c : f) {
                        min = Math.min(min, across.dot(c));
                        max = Math.max(max, across.dot(c));
                    }
                    low = Math.max(low, min);
                    high = Math.min(high, max);
                }
                if (high - low < 2e-3F) return false;
            }
        }
        return true;
    }

    private static int find(int[] root, int i) {
        while (root[i] != i) i = root[i] = root[root[i]];
        return i;
    }

    private static String key(Vector3f v) {
        return Math.round(v.x * 1024) + "," + Math.round(v.y * 1024) + "," + Math.round(v.z * 1024) + ";";
    }
}
