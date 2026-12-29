package dev.modernarsenal.armor.client;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.modernarsenal.armor.era.EraHits;
import dev.modernarsenal.armor.era.EraNodeBlockEntity;
import dev.modernarsenal.armor.era.EraPart;
import dev.modernarsenal.armor.era.EraPlacement;
import dev.modernarsenal.armor.era.EraPreset;
import dev.modernarsenal.armor.era.EraWorkspace;
import dev.modernarsenal.core.era.EraCells;
import dev.modernarsenal.core.era.EraShape;
import dev.modernarsenal.core.era.EraSpec;
import dev.modernarsenal.offset.client.Lines;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * An open node workspace as the world sees it: the orbiting camera, the selection with its gizmo and the outlines
 * drawn over the world. {@link EraWorkspaceScreen} drives it.
 */
public final class EraWorkspaceView {

    /** Vertical field of view while the workspace is open, so a mouse position gives an exact ray. */
    public static final float FOV = 60;
    private static final int[] AXIS = {0xFF5050, 0x60E060, 0x5090FF};
    private static final int HOT = 0xFFFF60;
    private static final int SELECTED = 0xFFC830;
    private static final int HOVERED = 0xFFFFFF;
    private static final int BOX = 0x7A8A9A;
    private static final int GHOST = 0x7CFF6B;
    private static final double ARROW = 0.16;
    private static final double RING = 0.12;
    private static final double GRAB = 0.02;
    /** The share of that left to an arrow over the selected part itself, which is there to be carried. */
    private static final double OVER_PART = 0.4;

    enum Tool { MOVE, ROTATE, STRETCH }

    /** A tile of a module, picked on its own; it becomes a part once it is changed ({@link #settle}). */
    private record Piece(UUID part, int cell) {}

    /**
     * A drag of the gizmo: where it started, what it holds ({@link #grip}) and the selected parts as they were. With
     * axis {@link #CARRY} the parts themselves are held and go over the faces under the mouse.
     */
    private record Drag(int axis, Tool tool, Vec3 origin, Vec3 axisWorld, Vector3f axisLocal, Vector3f pivot,
                        double start, EraPart grip, Map<UUID, EraPart> before) {}

    private static final int CARRY = -1;
    /** From the ray through the mouse to the one through where the carried parts stand, so that they do not jump to the mouse. */
    private static final Quaternionf HOLD = new Quaternionf();

    @Nullable
    private static BlockPos node;
    static float yaw;
    static float pitch;
    static double distance;
    /** The orbit's centre, in the node's block space. */
    static Vec3 target = Vec3.ZERO;
    /** Selected parts, and cells by the ids they would have as parts ({@link #PIECES}). */
    static final Set<UUID> selected = new LinkedHashSet<>();
    private static final Map<UUID, Piece> PIECES = new HashMap<>();
    /** How deep in its groups a click picks a part: 0 the outermost group, past them all the part, then its tile. */
    static int depth;
    @Nullable
    static UUID hovered;
    /** The tile of it under the mouse ({@link EraPart#piece}); -1 for none. */
    static int hoveredCell;
    /** What the list's line under the mouse stands for. */
    static List<UUID> outlined = List.of();
    /** Parts about to be put down. */
    static List<EraPart> ghosts = List.of();
    static Tool tool = Tool.MOVE;
    static boolean nodeFrame;
    static int hotAxis = -1;
    @Nullable
    private static Drag drag;
    /** Whether the drag pulls past the largest module that can be built. */
    static boolean blocked;

    static void open(EraNodeBlockEntity at, float playerYaw) {
        node = at.getBlockPos();
        selected.clear();
        PIECES.clear();
        depth = 0;
        hovered = null;
        ghosts = List.of();
        drag = null;
        hotAxis = -1;
        yaw = playerYaw;
        pitch = 30;
        distance = 9;
        target = at.parts().isEmpty() ? new Vec3(0.5, 0.5, 0.5)
                : at.bounds().move(Vec3.atLowerCornerOf(at.getBlockPos()).reverse()).getCenter();
    }

    static void close() {
        node = null;
        ghosts = List.of();
        drag = null;
    }

    /** Whether the workspace screen is up: the camera and the field of view are ours. */
    public static boolean active() {
        return node != null && Minecraft.getInstance().screen instanceof EraWorkspaceScreen;
    }

    static @Nullable EraNodeBlockEntity node() {
        Minecraft mc = Minecraft.getInstance();
        if (node == null || mc.level == null) return null;
        return mc.level.getBlockEntity(node) instanceof EraNodeBlockEntity n ? n : null;
    }

    public static float yaw() {
        return yaw;
    }

    public static float pitch() {
        return pitch;
    }

    /** Where the camera stands: back from the orbit's centre along the view. */
    public static Vec3 eye() {
        EraNodeBlockEntity n = node();
        Vec3 centre = n == null ? Vec3.ZERO : n.toWorld(target);
        return centre.subtract(Vec3.directionFromRotation(pitch, yaw).scale(distance));
    }

    /** The view ray through a point of the screen (GUI coordinates). */
    static Vec3 ray(double mouseX, double mouseY) {
        Minecraft mc = Minecraft.getInstance();
        Window window = mc.getWindow();
        Camera camera = mc.gameRenderer.getMainCamera();
        double nx = 2 * mouseX / window.getGuiScaledWidth() - 1;
        double ny = 1 - 2 * mouseY / window.getGuiScaledHeight();
        double tan = Math.tan(Math.toRadians(FOV) / 2);
        double aspect = (double) window.getWidth() / window.getHeight();
        Vector3f look = camera.getLookVector();
        Vector3f up = camera.getUpVector();
        Vector3f left = camera.getLeftVector();
        double sx = -nx * tan * aspect;
        double sy = ny * tan;
        return new Vec3(look.x + up.x * sy + left.x * sx, look.y + up.y * sy + left.y * sx,
                look.z + up.z * sy + left.z * sx).normalize();
    }

    static Vec3 cameraPos() {
        return Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
    }

    static List<EraPart> selection(EraNodeBlockEntity n) {
        selected.removeIf(id -> resolve(n, id) == null);
        return selected.stream().map(id -> resolve(n, id)).toList();
    }

    /** The part of this id, or the module's cell that would get it. */
    private static @Nullable EraPart resolve(EraNodeBlockEntity n, UUID id) {
        EraPart part = n.find(id).orElse(null);
        Piece piece = PIECES.get(id);
        if (part != null || piece == null) return part;
        EraPart source = n.find(piece.part).orElse(null);
        EraSpec spec = source == null ? null : spec(source);
        return spec == null || piece.cell >= source.pieces(spec) ? null : source.piece(spec, piece.cell);
    }

    static @Nullable EraSpec spec(EraPart part) {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? null : EraPreset.spec(mc.level.registryAccess(), part);
    }

    /** Tiles the part divides into; 1 when it does not. */
    static int pieces(EraPart part) {
        EraSpec spec = stretches(part) ? spec(part) : null;
        return spec == null ? 1 : part.pieces(spec);
    }

    static int pieceAt(EraHits.Pick hit) {
        return hit.spec() == null ? hit.cell() : hit.part().pieceAt(hit.spec(), hit.cell(), hit.local().x, hit.local().y, hit.local().z);
    }

    /** The id to select a tile of a module by; the part's own when it cannot be divided. */
    static UUID piece(EraPart part, int cell) {
        if (cell < 0 || pieces(part) < 2) return part.id;
        UUID id = EraPart.pieceId(part.id, cell);
        PIECES.put(id, new Piece(part.id, cell));
        return id;
    }

    /** The part a selected id lies in. */
    static UUID source(EraNodeBlockEntity n, UUID id) {
        Piece piece = PIECES.get(id);
        return piece == null || n.find(id).isPresent() ? id : piece.part;
    }

    /** The cell of a selected id, or -1 for a whole part. */
    private static int cellOf(EraNodeBlockEntity n, UUID id) {
        Piece piece = PIECES.get(id);
        return piece == null || n.find(id).isPresent() ? -1 : piece.cell;
    }

    /** What is picked with the part at a depth: all of its group there, or past its groups the part, then its tile. */
    static List<UUID> level(EraNodeBlockEntity n, EraPart part, int depth, int piece) {
        if (depth > part.groups.size()) return List.of(piece(part, piece));
        if (depth == part.groups.size()) return List.of(part.id);
        UUID group = part.groups.get(depth);
        return n.parts().stream().filter(p -> p.groups.contains(group)).map(p -> p.id).toList();
    }

    /** How deep a click on a part picks: the outermost group first, then one step further in than the selection. */
    static int next(EraNodeBlockEntity n, EraPart part) {
        if (selected.isEmpty()) return 0;
        Set<UUID> parts = new HashSet<>();
        for (UUID id : selected) parts.add(source(n, id));
        int all = part.groups.size();
        if (parts.equals(Set.of(part.id))) return pieces(part) > 1 ? all + 1 : all;
        int within = -1;
        int size = 0;
        for (int d = 0; d < all; d++) {
            List<UUID> level = level(n, part, d, -1);
            if (level.containsAll(parts)) {
                within = d;
                size = level.size();
            } else if (within >= 0 && level.size() < size) return d;
        }
        return within < 0 ? 0 : all;
    }

    /** Selects from the first selected part to this one: cells of one module as a rectangle, parts in list order. */
    static void range(EraNodeBlockEntity n, EraPart part, int cell) {
        UUID first = selected.iterator().next();
        UUID from = source(n, first);
        int start = cellOf(n, first);
        List<UUID> out = new ArrayList<>();
        EraSpec spec = spec(part);
        if (start >= 0 && cell >= 0 && from.equals(part.id) && spec != null) {
            int columns = spec.columns(), rows = spec.rows(), cells = spec.cells();
            int[] a = {start % columns, start / columns % rows, start / cells}, b = {cell % columns, cell / columns % rows, cell / cells};
            out.add(first);
            for (int layer = Math.min(a[2], b[2]); layer <= Math.max(a[2], b[2]); layer++) {
                for (int row = Math.min(a[1], b[1]); row <= Math.max(a[1], b[1]); row++) {
                    for (int column = Math.min(a[0], b[0]); column <= Math.max(a[0], b[0]); column++) {
                        out.add(piece(part, layer * cells + row * columns + column));
                    }
                }
            }
        } else {
            List<UUID> ids = n.parts().stream().map(p -> p.id).toList();
            int a = ids.indexOf(from), b = ids.indexOf(part.id);
            if (a < 0) return;
            for (int i = a; ; i += Integer.signum(b - a)) {
                EraPart next = n.parts().get(i);
                out.addAll(level(n, next, Math.min(depth, next.groups.size()), -1));
                if (i == b) break;
            }
        }
        selected.clear();
        selected.addAll(out);
    }

    /** Splits the modules whose cells are selected, so that those can change on their own; the modules it split. */
    static List<UUID> settle(EraNodeBlockEntity n) {
        List<UUID> split = selected.stream().filter(id -> cellOf(n, id) >= 0).map(id -> source(n, id)).distinct().toList();
        split.forEach(n::split);
        if (!split.isEmpty()) n.previewed();
        return split;
    }

    /** The group the parts are all of; null if they are not one. */
    static @Nullable UUID group(EraNodeBlockEntity n, List<EraPart> parts) {
        if (parts.size() < 2) return null;
        for (UUID group : parts.getFirst().groups) {
            if (parts.stream().allMatch(p -> p.groups.contains(group))
                    && n.parts().stream().filter(p -> p.groups.contains(group)).count() == parts.size()) return group;
        }
        return null;
    }

    static boolean whole(EraNodeBlockEntity n, List<EraPart> parts) {
        return group(n, parts) != null;
    }

    /** What the gizmo and the numbers act on: the first selected part, or for a whole union the box around it. */
    static Optional<EraPart> grip(EraNodeBlockEntity n) {
        List<EraPart> parts = selection(n);
        if (parts.isEmpty()) return Optional.empty();
        return Optional.of(whole(n, parts) ? box(parts) : parts.getFirst());
    }

    /** A part as large as the box around the parts, along the first one that stretches. */
    static EraPart box(List<EraPart> parts) {
        EraPart first = parts.stream().filter(EraWorkspaceView::stretches).findFirst().orElse(parts.getFirst());
        Vector3f min = new Vector3f(Float.MAX_VALUE);
        Vector3f max = new Vector3f(-Float.MAX_VALUE);
        for (EraPart part : parts) {
            for (Vector3f c : EraShape.box(part.centre, part.rotation, new Vector3f(part.size).mul(0.5F)).corners()) {
                first.rotation.transformInverse(c);
                min.min(c);
                max.max(c);
            }
        }
        EraPart grip = first.copy(first.id);
        grip.centre.set(first.rotation.transform(new Vector3f(min).add(max).mul(0.5F)));
        grip.size.set(max.sub(min));
        return grip;
    }

    /** The way of handle {@code a}: 0–2 along the axes, 3–5 against them. */
    private static Vector3f axisLocal(EraPart primary, int a) {
        Vector3f v = new Vector3f();
        v.setComponent(a % 3, a < 3 ? 1 : -1);
        return nodeFrame && tool != Tool.STRETCH ? v : primary.rotation.transform(v);
    }

    static boolean stretches(EraPart part) {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && EraPreset.stretches(mc.level.registryAccess(), part);
    }

    /** Whether the part's size may be changed. */
    static boolean resizes(EraPart part) {
        return part.stand() || stretches(part);
    }

    /** Whether the gizmo has anything to act on: not every module stretches. */
    private static boolean usable(EraPart primary) {
        return tool != Tool.STRETCH || resizes(primary);
    }

    /** Rings turn about three axes; arrows point six ways. */
    private static int handles() {
        return tool == Tool.ROTATE ? 3 : 6;
    }

    /** Where an arrow starts: on the part's side, however large the part is. */
    private static Vec3 root(Vec3 o, Vec3 axis, EraPart primary, int a) {
        Vector3f along = primary.rotation.transformInverse(axisLocal(primary, a));
        float half = (Math.abs(along.x) * primary.size.x + Math.abs(along.y) * primary.size.y
                + Math.abs(along.z) * primary.size.z) / 2;
        return o.add(axis.scale(half));
    }

    /** The gizmo handle under the ray, or -1. */
    static int handleAt(Vec3 from, Vec3 dir) {
        EraNodeBlockEntity n = node();
        if (n == null) return -1;
        Optional<EraPart> primary = grip(n);
        if (primary.isEmpty() || !usable(primary.get())) return -1;
        Vec3 o = n.toWorld(vec(primary.get().centre));
        double grab = GRAB * distance * (tool == Tool.MOVE && onSelected(n, from, dir) ? OVER_PART : 1);
        int best = -1;
        double bestDistance = grab;
        for (int a = 0; a < handles(); a++) {
            Vec3 axis = n.normalToWorld(vec(axisLocal(primary.get(), a)));
            double d;
            if (tool != Tool.ROTATE) {
                Vec3 root = root(o, axis, primary.get(), a);
                d = segmentDistance(from, dir, root, root.add(axis.scale(ARROW * distance)));
            } else {
                Vec3 p = onPlane(o, axis, from, dir);
                d = p == null ? Double.MAX_VALUE : Math.abs(p.distanceTo(o) - RING * distance);
            }
            if (d < bestDistance) {
                bestDistance = d;
                best = a;
            }
        }
        return best;
    }

    static boolean stretching() {
        return drag != null && drag.tool == Tool.STRETCH;
    }

    static boolean dragging() {
        return drag != null;
    }

    static void startDrag(int axis, Vec3 from, Vec3 dir) {
        EraNodeBlockEntity n = node();
        if (n == null) return;
        blocked = false;
        EraPart primary = grip(n).orElse(null);
        if (primary == null) return;
        Vector3f local = axisLocal(primary, axis);
        Vec3 world = n.normalToWorld(vec(local));
        Vec3 o = n.toWorld(vec(primary.centre));
        double start = tool != Tool.ROTATE ? along(o, world, from, dir) : angle(o, world, from, dir);
        if (Double.isNaN(start)) return;
        Map<UUID, EraPart> before = new HashMap<>();
        for (EraPart part : selection(n)) before.put(part.id, part.copy(part.id));
        drag = new Drag(axis, tool, o, world, local, new Vector3f(primary.centre), start, primary.copy(primary.id), before);
    }

    /** Whether the ray meets a selected part or piece before any other; of parts in one place the selected one counts. */
    static boolean onSelected(EraNodeBlockEntity n, Vec3 from, Vec3 dir) {
        Level level = n.getLevel();
        Vec3 to = from.add(dir.scale(64));
        Set<UUID> parts = new HashSet<>();
        for (UUID id : selected) parts.add(source(n, id));
        EraHits.Pick held = EraHits.pick(level, from, to, p -> parts.contains(p.id)).orElse(null);
        if (held == null || held.node() != n) return false;
        if (!selected.contains(held.part().id) && !selected.contains(piece(held.part(), pieceAt(held)))) return false;
        return EraHits.pick(level, from, to, p -> true).orElse(held).distance() > held.distance() - 1e-3;
    }

    /** Takes hold of the selected parts themselves, by the ray that met them. */
    static void carry(Vec3 from, Vec3 dir) {
        EraNodeBlockEntity n = node();
        List<EraPart> parts = n == null ? List.of() : selection(n);
        if (parts.isEmpty()) return;
        EraPart grip = parts.size() == 1 ? parts.getFirst().copy(parts.getFirst().id) : box(parts);
        Vector3f foot = grip.rotation.transform(new Vector3f(0, 0, -grip.size.z / 2)).add(grip.centre);
        HOLD.rotationTo(dir.toVector3f(), n.toWorld(vec(foot)).subtract(from).normalize().toVector3f());
        Map<UUID, EraPart> before = new HashMap<>();
        for (EraPart part : parts) before.put(part.id, part.copy(part.id));
        drag = new Drag(CARRY, Tool.MOVE, from, dir, new Vector3f(), new Vector3f(grip.centre), 0, grip, before);
    }

    /** Puts the carried parts on the face under the ray; they stay where they were while there is none. */
    private static void carried(EraNodeBlockEntity n, Drag drag, Vec3 from, Vec3 dir) {
        EraPart grip = drag.grip;
        EraPlacement.Place place = EraPlacement.place(n.getLevel(), from, new Vec3(HOLD.transform(dir.toVector3f())), 64, grip, true,
                p -> !drag.before.containsKey(p.id));
        if (place == null || place.node() != n) return;
        Quaternionf turn = new Quaternionf(place.part().rotation).mul(new Quaternionf(grip.rotation).conjugate());
        Map<UUID, Vector3f> centres = new HashMap<>();
        for (EraPart was : drag.before.values()) {
            Vector3f centre = turn.transform(new Vector3f(was.centre).sub(grip.centre)).add(place.part().centre);
            if (!EraWorkspace.inside(centre)) return;
            centres.put(was.id, centre);
        }
        drag.before.forEach((id, was) -> n.find(id).ifPresent(part -> {
            part.rotation.set(new Quaternionf(turn).mul(was.rotation));
            part.centre.set(centres.get(id));
        }));
    }

    /**
     * Moves, turns or stretches the selection after the ray, in steps (fine ones with {@code fine}); a preview until
     * released. A stretched module's far side stays where it is, or with {@code both} it grows both ways.
     */
    static void updateDrag(Vec3 from, Vec3 dir, boolean fine, boolean both) {
        EraNodeBlockEntity n = node();
        if (n == null || drag == null) return;
        if (drag.axis == CARRY) {
            carried(n, drag, from, dir);
        } else if (drag.tool == Tool.STRETCH) {
            double s = along(drag.origin, drag.axisWorld, from, dir);
            if (Double.isNaN(s)) return;
            double step = fine ? 1 / 256.0 : 1 / 32.0;
            float delta = (float) (Math.round((s - drag.start) / step) * step);
            List<EraPart> stretched = stretched(n, drag.grip, List.copyOf(drag.before.values()), drag.axis % 3, delta,
                    both ? 0 : drag.axis < 3 ? 1 : -1);
            blocked = stretched.isEmpty() && delta > 0;
            for (EraPart now : stretched) {
                n.find(now.id).ifPresent(part -> {
                    part.build(now);
                    part.centre.set(now.centre);
                    part.spent = now.spent;
                });
            }
        } else if (drag.tool == Tool.MOVE) {
            double s = along(drag.origin, drag.axisWorld, from, dir);
            if (Double.isNaN(s)) return;
            double step = fine ? 1 / 256.0 : 1 / 32.0;
            float delta = (float) (Math.round((s - drag.start) / step) * step);
            drag.before.forEach((id, was) -> n.find(id).ifPresent(part ->
                    part.centre.set(was.centre).add(new Vector3f(drag.axisLocal).mul(delta))));
        } else {
            double s = angle(drag.origin, drag.axisWorld, from, dir);
            if (Double.isNaN(s)) return;
            double step = Math.toRadians(fine ? 1 : 5);
            float delta = (float) (Math.round(wrap(s - drag.start) / step) * step);
            Quaternionf turn = new Quaternionf().fromAxisAngleRad(drag.axisLocal, delta);
            drag.before.forEach((id, was) -> n.find(id).ifPresent(part -> {
                part.rotation.set(new Quaternionf(turn).mul(was.rotation));
                part.centre.set(turn.transform(new Vector3f(was.centre).sub(drag.pivot)).add(drag.pivot));
            }));
        }
        n.previewed();
    }

    /**
     * The parts longer by {@code delta} along an axis: each on its own, or a whole union as one picture, every part of it
     * growing where it stands and dividing at its own tile size. Empty if that cannot be built.
     */
    static List<EraPart> stretched(EraNodeBlockEntity n, EraPart grip, List<EraPart> parts, int axis, float delta, int side) {
        List<EraPart> out = new ArrayList<>();
        if (!whole(n, parts)) {
            for (EraPart was : parts) {
                EraPart now = was.copy(was.id);
                if (resizes(was) && stretch(now, was, axis, delta, side)) out.add(now);
            }
            return out;
        }
        RegistryAccess access = Minecraft.getInstance().level.registryAccess();
        float k = (grip.size.get(axis) + (side == 0 ? 2 * delta : delta)) / grip.size.get(axis);
        if (!(k > 0)) return List.of();
        for (EraPart was : parts) {
            EraPart now = was.copy(was.id);
            Vector3f place = grip.rotation.transformInverse(new Vector3f(was.centre).sub(grip.centre));
            place.setComponent(axis, place.get(axis) * k + side * delta / 2);
            now.centre.set(grip.rotation.transform(place).add(grip.centre));
            if (resizes(was)) {
                // a turned part grows along each of its axes as far as that runs with the stretch
                Vector3f along = new Vector3f();
                along.setComponent(axis, 1);
                was.rotation.transformInverse(grip.rotation.transform(along));
                for (int own = 0; own < 3; own++) {
                    float c = along.get(own) * along.get(own);
                    if (c > 1e-4F) now.size.setComponent(own, was.size.get(own) * (float) Math.sqrt(1 - c + c * k * k));
                }
                EraPreset.divide(access, now);
                if (!EraPreset.buildable(access, now)) return List.of();
                respend(access, now, was);
            }
            out.add(now);
        }
        return out;
    }

    /** The spent cells stay where they are, as the server will have them. */
    private static void respend(RegistryAccess access, EraPart part, EraPart was) {
        if (was.stand()) return;
        part.spent = EraCells.remap(was.spent, was.shape(EraPreset.spec(access, was)), was.layers,
                part.shape(EraPreset.spec(access, part)), part.layers);
    }

    /**
     * Makes {@code part} as {@code was}, longer by {@code delta} along its axis on the {@code side} (1 or -1), or on
     * either at 0; false, left be, if it cannot be built so.
     */
    private static boolean stretch(EraPart part, EraPart was, int axis, float delta, int side) {
        EraPart now = was.copy(was.id);
        now.size.setComponent(axis, was.size.get(axis) + (side == 0 ? 2 * delta : delta));
        RegistryAccess access = Minecraft.getInstance().level.registryAccess();
        if (now.size.get(axis) <= 0) return false;
        EraPreset.divide(access, now);
        if (!EraPreset.buildable(access, now)) return false;
        part.build(now);
        Vector3f shift = new Vector3f();
        shift.setComponent(axis, side * delta / 2);
        part.centre.set(was.rotation.transform(shift).add(was.centre));
        respend(access, part, was);
        return true;
    }

    /** Units the drag so far adds to the modules (or, below zero, frees). */
    static int dragCost(EraNodeBlockEntity n) {
        if (drag == null || drag.tool != Tool.STRETCH || n.getLevel() == null) return 0;
        int cost = 0;
        for (EraPart was : drag.before.values()) {
            EraPart now = n.find(was.id).orElse(was);
            cost += EraWorkspace.worth(n.getLevel(), now) - EraWorkspace.worth(n.getLevel(), was);
        }
        return cost;
    }

    /** Ends the drag: the parts it moved, as they are now, and as they were (for undo). */
    static @Nullable Map<UUID, EraPart> endDrag() {
        Map<UUID, EraPart> before = drag == null ? null : drag.before;
        drag = null;
        return before;
    }

    /** What a click would pick, over the outline of the selection it lies in. */
    private static void hover(Matrix4f m, BufferBuilder quads, EraNodeBlockEntity n, List<UUID> ids, float thick) {
        if (selected.equals(Set.copyOf(ids))) return;
        for (UUID id : ids) {
            EraPart over = resolve(n, id);
            if (over != null) ArmorClient.outline(m, quads, n, over, selected.isEmpty() ? thick : thick * 2, HOVERED);
        }
    }

    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || !active()) return;
        EraNodeBlockEntity n = node();
        if (n == null) return;
        Vec3 cam = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();
        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        Matrix4f m = ps.last().pose();
        BufferBuilder quads = Lines.begin();
        float thick = (float) (0.0022 * distance);
        Lines.box(m, quads, EraWorkspace.box(), n::toWorld, thick * 0.6F, BOX);
        for (EraPart part : selection(n)) ArmorClient.outline(m, quads, n, part, thick, SELECTED);
        if (hovered != null && drag == null) {
            n.find(hovered).ifPresent(part -> hover(m, quads, n, level(n, part, next(n, part), hoveredCell), thick));
        }
        hover(m, quads, n, outlined, thick);
        for (EraPart ghost : ghosts) ArmorClient.outline(m, quads, n, ghost, thick, GHOST);
        Optional<EraPart> primary = grip(n);
        if (primary.isPresent() && ghosts.isEmpty() && usable(primary.get())) {
            Vec3 o = n.toWorld(vec(primary.get().centre));
            for (int a = 0; a < handles(); a++) {
                Vec3 axis = n.normalToWorld(vec(axisLocal(primary.get(), a)));
                int colour = a == hotAxis || drag != null && drag.axis == a ? HOT : AXIS[a % 3];
                if (tool != Tool.ROTATE) {
                    Vec3 root = root(o, axis, primary.get(), a);
                    Vec3 tip = root.add(axis.scale(ARROW * distance));
                    Lines.segment(m, quads, root, tip, thick * 1.5F, colour);
                    boolean stretch = tool == Tool.STRETCH;
                    Lines.segment(m, quads, tip.subtract(axis.scale((stretch ? 0.012 : 0.025) * distance)), tip,
                            thick * (stretch ? 7 : 4), colour);
                } else {
                    ring(m, quads, o, axis, RING * distance, thick * 1.5F, colour);
                }
            }
        }
        ps.popPose();
        Lines.draw(quads);
    }

    private static void ring(Matrix4f m, BufferBuilder quads, Vec3 o, Vec3 axis, double radius, float thick, int colour) {
        Vec3 a = perpendicular(axis);
        Vec3 b = axis.cross(a);
        Vec3 last = null;
        for (int i = 0; i <= 48; i++) {
            double t = Math.PI * 2 * i / 48;
            Vec3 p = o.add(a.scale(Math.cos(t) * radius)).add(b.scale(Math.sin(t) * radius));
            if (last != null) Lines.segment(m, quads, last, p, thick, colour);
            last = p;
        }
    }

    /** Where on the line {@code origin + axis·s} the ray passes closest; NaN when it runs along it. */
    private static double along(Vec3 origin, Vec3 axis, Vec3 from, Vec3 dir) {
        Vec3 w = origin.subtract(from);
        double b = axis.dot(dir);
        double denom = 1 - b * b;
        if (denom < 1.0e-4) return Double.NaN;
        return (b * dir.dot(w) - axis.dot(w)) / denom;
    }

    /** The ray's angle about {@code axis} through {@code origin}, on the plane across it; NaN when edge-on. */
    private static double angle(Vec3 origin, Vec3 axis, Vec3 from, Vec3 dir) {
        Vec3 p = onPlane(origin, axis, from, dir);
        if (p == null) return Double.NaN;
        Vec3 a = perpendicular(axis);
        Vec3 v = p.subtract(origin);
        return Math.atan2(v.dot(axis.cross(a)), v.dot(a));
    }

    private static @Nullable Vec3 onPlane(Vec3 origin, Vec3 normal, Vec3 from, Vec3 dir) {
        double denom = dir.dot(normal);
        if (Math.abs(denom) < 1.0e-3) return null;
        double t = origin.subtract(from).dot(normal) / denom;
        return t <= 0 ? null : from.add(dir.scale(t));
    }

    private static double segmentDistance(Vec3 from, Vec3 dir, Vec3 a, Vec3 b) {
        Vec3 u = b.subtract(a);
        double len = u.length();
        Vec3 axis = u.scale(1 / len);
        double s = along(a, axis, from, dir);
        s = Double.isNaN(s) ? 0 : Math.max(0, Math.min(len, s));
        Vec3 q = a.add(axis.scale(s)).subtract(from);
        return q.subtract(dir.scale(Math.max(0, q.dot(dir)))).length();
    }

    private static Vec3 perpendicular(Vec3 axis) {
        Vec3 ref = Math.abs(axis.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        return axis.cross(ref).normalize();
    }

    private static double wrap(double angle) {
        return Math.IEEEremainder(angle, Math.PI * 2);
    }

    static Vec3 vec(Vector3f v) {
        return new Vec3(v.x, v.y, v.z);
    }

    private EraWorkspaceView() {}
}
