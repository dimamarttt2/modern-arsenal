package dev.modernarsenal.offset.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.offset.Assembly;
import dev.modernarsenal.offset.ContraptionParts;
import dev.modernarsenal.offset.OffsetBlock;
import dev.modernarsenal.offset.OffsetFeature;
import dev.modernarsenal.offset.OffsetBlockEntity;
import dev.modernarsenal.offset.OffsetPacket;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * The adjuster, like a gizmo in a 3D editor: arrows move a part, rings turn it (5 degree steps, 1 with sneak). The player's view ray picks offset parts (sights, optics modules, machine guns)
 * through walls, so a part buried in blocks can still be selected: right-click picks the part under the crosshair,
 * left-click on an axis arrow drags it along the axis in 1/16 steps, on a ring turns it about that axis, sneak +
 * right-click puts it back to the centre, unturned.
 * A second right-click on a selected assembly (a tube bundle) picks one of its pieces, moved in the assembly's frame.
 * Arrows run along the axes of the body the module stands on and are drawn over everything.
 * An optics channel selected, the small cube at its lens is its viewpoint: right-click picks it and the arrows shift
 * the camera away from the channel, which can then hide under decor.
 * Parts carried by a contraption (a coaxial gun on a CBC barrel) are picked and moved the same way, in its block space.
 */
public final class AdjusterClient {

    public static final ResourceLocation HUD = ModernArsenal.id("adjuster_hud");

    private static final double REACH = 24.0;
    private static final double ARROW = 0.8;
    private static final double HANDLE_RADIUS = 0.07;
    private static final double RING = 0.6;
    private static final int RING_STEPS = 40;
    private static final float THICK = 1 / 32F;
    private static final int[] AXIS_COLOR = {0xE84848, 0x4CD84C, 0x4C8CF0};
    private static final int HOT = 0xFFE040;
    private static final int EYE_COLOR = 0x40E0FF;
    private static final double EYE_HALF = 1.5 / 16;
    private static final float HOME_THICK = 1 / 160F;
    private static final int HOME_ALPHA = 80;
    private static final int SEND_INTERVAL_MS = 50;

    /** A part in the level ({@code entity} -1) or one carried by the contraption entity {@code entity}. */
    private record Part(int entity, BlockPos pos, int piece) {
        boolean sameBlock(Part other) {
            return other != null && entity == other.entity && pos.equals(other.pos);
        }
    }

    private static Part selected;
    private static Part hovered;
    private static int hoveredAxis = -1;
    private static boolean hoveredRing;

    /** {@code dir} is the dragged axis in the world; {@code start} the grabbed distance along it or angle around it. */
    private record Drag(Part module, int axis, boolean ring, Vec3 origin, Vec3 dir, double start, int[] from, Quaternionf turned) {}

    private static Drag drag;
    private static int[] preview;
    private static int[] sent;
    private static Quaternionf previewTurn;
    private static Quaternionf sentTurn;
    private static long sentAt;

    public static void init() {
        // Before Create, which takes right-clicks aimed at contraptions (a CBC barrel) for itself
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, AdjusterClient::onInteraction);
        NeoForge.EVENT_BUS.addListener(AdjusterClient::onRender);
    }

    /** Offset to draw the module at: the drag preview while it is being moved. */
    public static Vec3 offset(OffsetBlockEntity module, float pt) {
        return module.carried(dragged(module, -1) ? blocks(preview) : module.restOffset(), pt);
    }

    public static Vec3 offset(OffsetBlockEntity module) {
        return offset(module, 1);
    }

    /** Rotation to draw the module with: the drag preview while it is being turned. */
    public static Quaternionf turn(OffsetBlockEntity module, float pt) {
        return module.carried(restTurn(module), pt);
    }

    public static Quaternionf turn(OffsetBlockEntity module) {
        return turn(module, 1);
    }

    private static Quaternionf restTurn(OffsetBlockEntity module) {
        return dragged(module, -1) ? new Quaternionf(previewTurn) : module.restTurn();
    }

    /** As {@link #offset}, for one piece of an assembly, in the assembly's frame. */
    public static Vec3 pieceOffset(OffsetBlockEntity module, int piece) {
        return dragged(module, piece) ? blocks(preview) : blocks(((Assembly) module).at(piece));
    }

    public static Quaternionf pieceTurn(OffsetBlockEntity module, int piece) {
        return dragged(module, piece) ? new Quaternionf(previewTurn) : ((Assembly) module).turnOf(piece);
    }

    private static boolean dragged(OffsetBlockEntity module, int piece) {
        Level level = Minecraft.getInstance().level;
        return drag != null && preview != null && level != null && drag.module.piece == piece
                && resolve(level, drag.module) == module;
    }

    private static Vec3 blocks(int[] sixteenths) {
        return new Vec3(sixteenths[0] / 16.0, sixteenths[1] / 16.0, sixteenths[2] / 16.0);
    }

    /** The frame a part's offset runs in: the body's (turned with what carries the part), or the turned assembly's for a piece of it. */
    private static Quaternionf frame(OffsetBlockEntity module, Part part) {
        return part.piece >= 0 ? turn(module) : module.carried(new Quaternionf(), 1);
    }

    private static Vec3 centre(OffsetBlockEntity module, Part part) {
        if (part.piece == OffsetPacket.EYE) return eyePoint(module, position(module, part));
        Vec3 centre = module.getBlockPos().getCenter().add(offset(module));
        return part.piece < 0 ? centre : around(pieceOffset(module, part.piece), Vec3.ZERO, turn(module)).add(centre);
    }

    /** Where a channel looks from with the given shift, moving with the channel while that is dragged. */
    private static Vec3 eyePoint(OffsetBlockEntity module, int[] shift) {
        return ((OpticsModuleBlockEntity) module).eyeLocal(shift, 1).add(offset(module).subtract(module.offset()));
    }

    private static Quaternionf rotation(OffsetBlockEntity module, Part part) {
        if (part.piece == OffsetPacket.EYE) return frame(module, part);
        return part.piece < 0 ? turn(module) : turn(module).mul(pieceTurn(module, part.piece));
    }

    /** The part's hitbox around its centre, before {@link #rotation}. */
    private static List<AABB> boxes(OffsetBlockEntity module, Part part) {
        if (part.piece == OffsetPacket.EYE) {
            return List.of(new AABB(-EYE_HALF, -EYE_HALF, -EYE_HALF, EYE_HALF, EYE_HALF, EYE_HALF));
        }
        if (part.piece >= 0) return ((Assembly) module).boxes(part.piece);
        BlockState state = module.getBlockState();
        if (!(state.getBlock() instanceof OffsetBlock block)) return List.of();
        return block.partShape(state, module).toAabbs().stream().map(box -> box.move(-0.5, -0.5, -0.5)).toList();
    }

    /** The stored offset of a part, a piece or a viewpoint, the drag preview while it is being dragged. */
    private static int[] position(OffsetBlockEntity module, Part part) {
        if (dragged(module, part.piece)) return preview;
        return stored(module, part);
    }

    private static int[] stored(OffsetBlockEntity module, Part part) {
        if (part.piece == OffsetPacket.EYE) return ((OpticsModuleBlockEntity) module).eyeShift();
        return part.piece < 0 ? new int[]{module.offsetX(), module.offsetY(), module.offsetZ()}
                : ((Assembly) module).at(part.piece).clone();
    }

    private static boolean holding() {
        var player = Minecraft.getInstance().player;
        return player != null && player.isHolding(OffsetFeature.ADJUSTER.get());
    }

    private static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
        if (!holding()) return;
        event.setCanceled(true);
        event.setSwingHand(false);
        Level level = Minecraft.getInstance().level;
        if (level == null) return;
        if (event.isAttack()) {
            if (drag == null && selected != null && hoveredAxis >= 0) startDrag(level);
        } else if (event.isUseItem()) {
            var player = Minecraft.getInstance().player;
            if (player != null && player.isShiftKeyDown()) {
                if (selected != null && resolve(level, selected) instanceof OffsetBlockEntity module) {
                    // a piece of an assembly only turns back: at zero offset it would sit inside another
                    send(selected, selected.piece < 0 ? new int[3] : ((Assembly) module).at(selected.piece), new Quaternionf());
                }
            } else {
                selected = hovered;
            }
        }
    }

    private static void startDrag(Level level) {
        if (!(resolve(level, selected) instanceof OffsetBlockEntity module)) return;
        Vec3 origin = toWorld(level, selected, centre(module, selected), 1F);
        Vec3 dir = axis(level, selected, hoveredAxis, 1F);
        double start = hoveredRing ? angle(origin, dir) : along(origin, dir);
        if (Double.isNaN(start)) return;
        int[] from = stored(module, selected);
        Quaternionf turned = selected.piece < 0 ? module.restTurn() : ((Assembly) module).turnOf(selected.piece);
        drag = new Drag(selected, hoveredAxis, hoveredRing, origin, dir, start, from, turned);
        preview = from.clone();
        sent = from.clone();
        previewTurn = new Quaternionf(turned);
        sentTurn = new Quaternionf(turned);
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        if (level == null || !holding()) {
            selected = null;
            hovered = null;
            hoveredAxis = -1;
            drag = null;
            return;
        }
        float pt = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        if (selected != null && resolve(level, selected) == null) selected = null;

        if (drag != null) updateDrag();
        pick(level, pt);

        Vec3 cam = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();
        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        Matrix4f m = ps.last().pose();
        BufferBuilder quads = Lines.begin();
        if (hovered != null && !hovered.equals(selected) && resolve(level, hovered) instanceof OffsetBlockEntity module) {
            outline(m, quads, module, hovered, p -> toWorld(level, hovered, p, pt), 0xFFFFFF);
        }
        if (selected != null && resolve(level, selected) instanceof OffsetBlockEntity module) {
            Vec3[] axes = new Vec3[3];
            for (int a = 0; a < 3; a++) axes[a] = axis(level, selected, a, pt);
            select(m, quads, module, selected, p -> toWorld(level, selected, p, pt), axes, hoveredAxis, hoveredRing);
            if (module instanceof OpticsModuleBlockEntity && selected.entity < 0) {
                eyeMarker(m, quads, module, selected, p -> toWorld(level, selected, p, pt));
            }
        }
        ps.popPose();
        Lines.draw(quads);
    }

    /** Moves the preview with the view ray and sends it at most every {@link #SEND_INTERVAL_MS}; release ends it. */
    private static void updateDrag() {
        boolean held = Minecraft.getInstance().options.keyAttack.isDown();
        double now = drag.ring ? angle(drag.origin, drag.dir) : along(drag.origin, drag.dir);
        if (!Double.isNaN(now)) {
            if (drag.ring) {
                var player = Minecraft.getInstance().player;
                double step = player != null && player.isShiftKeyDown() ? 1 : 5;
                double turned = Math.round(Math.toDegrees(now - drag.start) / step) * step;
                Vector3f axis = new Vector3f(drag.axis == 0 ? 1 : 0, drag.axis == 1 ? 1 : 0, drag.axis == 2 ? 1 : 0);
                previewTurn = new Quaternionf().rotationAxis((float) Math.toRadians(turned), axis).mul(drag.turned).normalize();
            } else {
                int[] next = drag.from.clone();
                next[drag.axis] = Math.max(-OffsetBlockEntity.MAX_OFFSET, Math.min(OffsetBlockEntity.MAX_OFFSET,
                        drag.from[drag.axis] + (int) Math.round((now - drag.start) * 16)));
                preview = next;
            }
        }
        long time = System.currentTimeMillis();
        boolean changed = !java.util.Arrays.equals(preview, sent) || !previewTurn.equals(sentTurn, 1.0e-4F);
        if (changed && (!held || time - sentAt >= SEND_INTERVAL_MS)) send(drag.module, preview, previewTurn);
        if (!held) drag = null;
    }

    private static void send(Part module, int[] offset, Quaternionf turn) {
        PacketDistributor.sendToServer(new OffsetPacket(module.entity, module.pos, offset[0], offset[1], offset[2],
                new Quaternionf(turn), module.piece));
        sent = offset.clone();
        sentTurn = new Quaternionf(turn);
        sentAt = System.currentTimeMillis();
    }

    /** The angle around the axis of the point the view ray hits in the plane across it; NaN when seen edge on. */
    private static double angle(Vec3 origin, Vec3 axis) {
        Vec3 hit = onPlane(origin, axis);
        if (hit == null) return Double.NaN;
        Vec3 u = across(axis);
        Vec3 r = hit.subtract(origin);
        return Math.atan2(r.dot(axis.cross(u)), r.dot(u));
    }

    private static Vec3 onPlane(Vec3 origin, Vec3 normal) {
        double facing = look().dot(normal);
        if (Math.abs(facing) < 0.08) return null;
        double t = origin.subtract(eye()).dot(normal) / facing;
        return t <= 0 ? null : eye().add(look().scale(t));
    }

    private static Vec3 across(Vec3 axis) {
        return axis.cross(Math.abs(axis.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
    }

    /** The module and, on the selected one, the axis arrow under the crosshair. */
    private static void pick(Level level, float pt) {
        Vec3 eye = eye();
        Vec3 look = look();
        hoveredAxis = -1;
        hoveredRing = false;
        if (drag != null) {
            hoveredAxis = drag.axis;
            hoveredRing = drag.ring;
        } else if (selected != null && resolve(level, selected) instanceof OffsetBlockEntity module) {
            Vec3 origin = toWorld(level, selected, centre(module, selected), pt);
            double best = Double.MAX_VALUE;
            for (int a = 0; a < 3; a++) {
                Vec3 tip = origin.add(axis(level, selected, a, pt).scale(ARROW));
                double d = segmentDistance(eye, look, origin, tip);
                if (d < HANDLE_RADIUS + 0.01 * origin.distanceTo(eye) && d < best) {
                    best = d;
                    hoveredAxis = a;
                }
            }
            // a viewpoint only moves, it has no rings
            for (int a = 0; a < 3 && selected.piece != OffsetPacket.EYE && (hoveredAxis < 0 || hoveredRing); a++) {
                Vec3 hit = onPlane(origin, axis(level, selected, a, pt));
                if (hit == null) continue;
                double d = Math.abs(hit.distanceTo(origin) - RING);
                if (d < HANDLE_RADIUS + 0.01 * origin.distanceTo(eye) && d < best) {
                    best = d;
                    hoveredAxis = a;
                    hoveredRing = true;
                }
            }
        }
        hovered = null;
        double nearest = REACH;
        for (Part part : parts(level, eye)) {
            if (!(resolve(level, part) instanceof OffsetBlockEntity module)) continue;
            // the ray in the part's block space: the frame there is rigid, so its axes give the inverse
            Vec3 base = module.getBlockPos().getCenter();
            Vec3 o = toWorld(level, part, base, pt);
            Vec3 ex = toWorld(level, part, base.add(1, 0, 0), pt).subtract(o);
            Vec3 ey = toWorld(level, part, base.add(0, 1, 0), pt).subtract(o);
            Vec3 ez = toWorld(level, part, base.add(0, 0, 1), pt).subtract(o);
            Vec3 e = eye.subtract(o);
            Vec3 from = base.add(e.dot(ex), e.dot(ey), e.dot(ez));
            Vec3 to = from.add(new Vec3(look.dot(ex), look.dot(ey), look.dot(ez)).scale(nearest));
            // into the unturned part's space, where its boxes stand straight
            Vec3 centre = centre(module, part);
            Quaternionf back = rotation(module, part).conjugate();
            Vec3 a = around(from.subtract(centre), Vec3.ZERO, back);
            Vec3 b = around(to.subtract(centre), Vec3.ZERO, back);
            for (AABB box : boxes(module, part)) {
                var hit = box.clip(a, b);
                if (hit.isEmpty()) continue;
                double t = hit.get().distanceTo(a);
                if (t < nearest) {
                    nearest = t;
                    hovered = part;
                }
            }
        }
    }

    private static Vec3 around(Vec3 point, Vec3 centre, Quaternionf turn) {
        Vector3f v = turn.transform(point.subtract(centre).toVector3f());
        return centre.add(v.x, v.y, v.z);
    }

    /** Parts in the level and on contraptions near the player. */
    private static List<Part> parts(Level level, Vec3 eye) {
        List<Part> all = new ArrayList<>();
        for (OffsetBlockEntity module : List.copyOf(OffsetBlockEntity.clientLoaded())) {
            if (module.getLevel() == level && !module.isRemoved()) add(all, level, new Part(-1, module.getBlockPos(), -1));
        }
        if (!(level instanceof ClientLevel client)) return all;
        for (Entity entity : client.entitiesForRendering()) {
            if (!(entity instanceof AbstractContraptionEntity carrier) || carrier.getContraption() == null) continue;
            if (ContraptionParts.toWorld(carrier, Vec3.ZERO, 1F).distanceTo(eye) > REACH + 64) continue;
            carrier.getContraption().getBlocks().forEach((pos, info) -> {
                if (info.state().getBlock() instanceof OffsetBlock) add(all, level, new Part(carrier.getId(), pos, -1));
            });
        }
        return all;
    }

    /** A part, or, for the assembly already selected, each of its pieces. */
    private static void add(List<Part> all, Level level, Part part) {
        if (part.sameBlock(selected) && resolve(level, part) instanceof Assembly assembly && assembly.count() > 1) {
            for (int i = 0; i < assembly.count(); i++) all.add(new Part(part.entity, part.pos, i));
        } else {
            all.add(part);
        }
        if (part.entity < 0 && part.sameBlock(selected) && resolve(level, part) instanceof OpticsModuleBlockEntity) {
            all.add(new Part(part.entity, part.pos, OffsetPacket.EYE));
        }
    }

    private static OffsetBlockEntity resolve(Level level, Part part) {
        OffsetBlockEntity module = block(level, part);
        if (part.piece == OffsetPacket.EYE) return module instanceof OpticsModuleBlockEntity ? module : null;
        if (part.piece >= 0 && !(module instanceof Assembly assembly && part.piece < assembly.count())) return null;
        return module;
    }

    private static OffsetBlockEntity block(Level level, Part part) {
        if (part.entity < 0) return level.getBlockEntity(part.pos) instanceof OffsetBlockEntity module ? module : null;
        return level.getEntity(part.entity) instanceof AbstractContraptionEntity carrier && carrier.getContraption() != null
                && carrier.getContraption().getBlockEntityClientSide(part.pos) instanceof OffsetBlockEntity module ? module : null;
    }

    private static Vec3 eye() {
        return Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
    }

    private static Vec3 look() {
        Vector3f l = Minecraft.getInstance().gameRenderer.getMainCamera().getLookVector();
        return new Vec3(l.x, l.y, l.z).normalize();
    }

    /** Where on the axis line through {@code origin} the view ray passes closest; NaN when looking along it. */
    private static double along(Vec3 origin, Vec3 dir) {
        Vec3 look = look();
        Vec3 w = origin.subtract(eye());
        double b = dir.dot(look);
        double denom = 1 - b * b;
        if (denom < 1.0e-4) return Double.NaN;
        return (b * look.dot(w) - dir.dot(w)) / denom;
    }

    /** Distance between the view ray and the segment a..b. */
    private static double segmentDistance(Vec3 eye, Vec3 look, Vec3 a, Vec3 b) {
        Vec3 u = b.subtract(a);
        double len = u.length();
        Vec3 dir = u.scale(1 / len);
        Vec3 w = a.subtract(eye);
        double bb = dir.dot(look);
        double denom = 1 - bb * bb;
        double s = denom < 1.0e-6 ? 0 : (bb * look.dot(w) - dir.dot(w)) / denom;
        s = Math.max(0, Math.min(len, s));
        Vec3 p = a.add(dir.scale(s));
        Vec3 q = p.subtract(eye);
        double t = Math.max(0, q.dot(look));
        return q.subtract(look.scale(t)).length();
    }

    /** A selected part with its handles in its own block space, for a scene of a guide; {@code axis} is held, -1 for none. */
    public static void show(Matrix4f m, BufferBuilder quads, OffsetBlockEntity module, int axis, boolean ring) {
        select(m, quads, module, new Part(-1, module.getBlockPos(), -1), UnaryOperator.identity(),
                new Vec3[]{new Vec3(1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, 0, 1)}, axis, ring);
    }

    private static void select(Matrix4f m, BufferBuilder quads, OffsetBlockEntity module, Part part, UnaryOperator<Vec3> place,
                               Vec3[] axes, int axis, boolean ring) {
        home(m, quads, module, place);
        outline(m, quads, module, part, place, HOT);
        gizmo(m, quads, place.apply(centre(module, part)), axes, axis, ring, part.piece != OffsetPacket.EYE);
    }

    /** The viewpoint of the selected channel: a small cube, tied to the lens by a line once shifted away. */
    private static void eyeMarker(Matrix4f m, BufferBuilder quads, OffsetBlockEntity module, Part selected,
                                  UnaryOperator<Vec3> place) {
        Part eye = new Part(selected.entity, selected.pos, OffsetPacket.EYE);
        Vec3 at = centre(module, eye);
        if (selected.piece != OffsetPacket.EYE) outline(m, quads, module, eye, place, EYE_COLOR);
        int[] shift = position(module, eye);
        if (shift[0] == 0 && shift[1] == 0 && shift[2] == 0) return;
        Lines.segment(m, quads, place.apply(eyePoint(module, new int[3])), place.apply(at), THICK / 2, EYE_COLOR);
    }

    private static void gizmo(Matrix4f m, BufferBuilder quads, Vec3 o, Vec3[] axes, int hot, boolean ring, boolean rings) {
        for (int a = 0; a < 3; a++) {
            Vec3 dir = axes[a];
            int color = a == hot && !ring ? HOT : AXIS_COLOR[a];
            Vec3 tip = o.add(dir.scale(ARROW));
            Lines.segment(m, quads, o, tip, THICK, color);
            Lines.segment(m, quads, tip.subtract(dir.scale(0.12)), tip.add(dir.scale(0.06)), THICK * 3, color);
            if (!rings) continue;
            int rim = a == hot && ring ? HOT : AXIS_COLOR[a];
            Vec3 u = across(dir).scale(RING);
            Vec3 v = dir.cross(u);
            Vec3 last = o.add(u);
            for (int i = 1; i <= RING_STEPS; i++) {
                double angle = i * Math.PI * 2 / RING_STEPS;
                Vec3 next = o.add(u.scale(Math.cos(angle))).add(v.scale(Math.sin(angle)));
                Lines.segment(m, quads, last, next, THICK / 2, rim);
                last = next;
            }
        }
    }

    private static void outline(Matrix4f m, BufferBuilder quads, OffsetBlockEntity module, Part part, UnaryOperator<Vec3> place, int color) {
        Vec3 centre = centre(module, part);
        Quaternionf turn = rotation(module, part);
        for (AABB box : boxes(module, part)) {
            Lines.box(m, quads, box, p -> place.apply(around(p, Vec3.ZERO, turn).add(centre)), THICK / 2, color);
        }
    }

    /** The whole part's hitbox where it stands with no offset and no turn: the place it was moved from. */
    private static void home(Matrix4f m, BufferBuilder quads, OffsetBlockEntity module, UnaryOperator<Vec3> place) {
        Vec3 centre = module.getBlockPos().getCenter().add(module.carried(Vec3.ZERO, 1));
        Quaternionf turn = module.carried(new Quaternionf(), 1);
        for (AABB box : boxes(module, new Part(-1, module.getBlockPos(), -1))) {
            Lines.box(m, quads, box, p -> place.apply(around(p, Vec3.ZERO, turn).add(centre)), HOME_THICK, 0xFFFFFF, HOME_ALPHA);
        }
    }

    public static void renderHud(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.level == null || !holding()) return;
        if (selected == null || !(resolve(mc.level, selected) instanceof OffsetBlockEntity module)) {
            hud(graphics, null);
        } else {
            int[] o = position(module, selected);
            if (selected.piece == OffsetPacket.EYE) {
                lines(graphics, Component.translatable("optics.modernarsenal.adjuster.eye", o[0], o[1], o[2]));
                return;
            }
            Component line = readout(o, selected.piece < 0 ? restTurn(module) : pieceTurn(module, selected.piece));
            lines(graphics, selected.piece < 0 ? line
                    : Component.translatable("optics.modernarsenal.adjuster.piece", selected.piece + 1).append(line));
        }
    }

    /** The lines over the hotbar for a part as a whole, null when none is selected. */
    public static void hud(GuiGraphics graphics, OffsetBlockEntity module) {
        lines(graphics, module == null ? Component.translatable("optics.modernarsenal.adjuster.pick")
                : readout(new int[]{module.offsetX(), module.offsetY(), module.offsetZ()}, module.restTurn()));
    }

    private static Component readout(int[] offset, Quaternionf turn) {
        Vector3f angles = turn.getEulerAnglesYXZ(new Vector3f());
        return Component.translatable("optics.modernarsenal.adjuster.offset", offset[0], offset[1], offset[2],
                degrees(angles.x), degrees(angles.y), degrees(angles.z));
    }

    private static void lines(GuiGraphics graphics, Component line) {
        int y = graphics.guiHeight() - 100;
        y = centered(graphics, line, y, 0xFFFFFF);
        centered(graphics, Component.translatable("optics.modernarsenal.adjuster.hint"), y, 0xA0A0A0);
    }

    private static int degrees(float radians) {
        return Math.round((float) Math.toDegrees(radians));
    }

    /** Wraps what is wider than the screen; returns where the next line goes. */
    private static int centered(GuiGraphics graphics, Component text, int y, int color) {
        Font font = Minecraft.getInstance().font;
        for (FormattedCharSequence line : font.split(text, graphics.guiWidth() - 20)) {
            int width = font.width(line);
            int x = (graphics.guiWidth() - width) / 2;
            graphics.fill(x - 3, y - 2, x + width + 3, y + 9, 0x60000000);
            graphics.drawString(font, line, x, y, 0xFF000000 | color, true);
            y += 11;
        }
        return y;
    }

    /** World direction of the block axis {@code a} (0 x, 1 y, 2 z) of the body or contraption carrying the part. */
    private static Vec3 axis(Level level, Part part, int a, float pt) {
        Vec3 plot = new Vec3(a == 0 ? 1 : 0, a == 1 ? 1 : 0, a == 2 ? 1 : 0);
        if (resolve(level, part) instanceof OffsetBlockEntity module) plot = around(plot, Vec3.ZERO, frame(module, part));
        Vec3 at = Vec3.atCenterOf(part.pos);
        if (part.entity >= 0 && level.getEntity(part.entity) instanceof AbstractContraptionEntity carrier) {
            plot = carrier.applyRotation(plot, pt);
            at = carrier.position();
        }
        Vector3f v = new Vector3f((float) plot.x, (float) plot.y, (float) plot.z);
        Pose3dc pose = pose(level, at, pt);
        if (pose != null) new Quaternionf(pose.orientation()).transform(v);
        return new Vec3(v.x, v.y, v.z).normalize();
    }

    private static Vec3 toWorld(Level level, Part part, Vec3 local, float pt) {
        Vec3 plot = local;
        if (part.entity >= 0 && level.getEntity(part.entity) instanceof AbstractContraptionEntity carrier) {
            plot = carrier.toGlobalVector(local, pt);
        }
        Pose3dc pose = pose(level, plot, pt);
        return pose == null ? plot : pose.transformPosition(plot);
    }

    private static Pose3dc pose(Level level, Vec3 plot, float pt) {
        SubLevel body = Sable.HELPER.getContaining(level, plot);
        return body instanceof ClientSubLevel client ? client.renderPose(pt) : null;
    }

    private AdjusterClient() {}
}
