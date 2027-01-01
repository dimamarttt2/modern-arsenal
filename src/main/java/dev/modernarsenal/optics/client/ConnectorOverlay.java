package dev.modernarsenal.optics.client;

import dev.modernarsenal.mount.Mount;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.verr1.synaxis.content.blocks.motor.AbstractDynamicMotorBlockEntity;
import dev.modernarsenal.optics.OpticsRegistries;
import dev.modernarsenal.optics.block.LinkType;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.optics.block.SightBlockEntity;
import dev.modernarsenal.optics.item.ConnectorTool;
import dev.modernarsenal.optics.item.OpticsConnectorItem;
import dev.modernarsenal.weapons.atgm.launcher.AtgmLauncherBlockEntity;
import dev.modernarsenal.weapons.navy.MonitorBlockEntity;
import dev.modernarsenal.weapons.navy.Station;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.createmod.catnip.outliner.Outliner;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.net.ConnectorScrollPacket;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;
import java.util.Locale;
import java.util.Optional;

/**
 * While the optics connector is held, like the mechanical arm: the picked sight and its links are outlined
 * (Create's outliner, which Sable already draws on moving bodies), and arrows show which way things turn:
 * the turret bearing's turn that moves the barrel right (X+), the gun bearing's turn that raises it (Y+),
 * the module's line of sight. Arrows and labels follow the interpolated body pose every frame.
 */
public final class ConnectorOverlay {

    public static final float OUTLINE = 1 / 16F;
    private static final float ARROW = 1 / 16F;
    private static final int WHITE = 0xFFFFFF;
    private static final int LIGHT = 0xF000F0;
    private static final double HOVER = 1.5;
    /** Height of one label line in the world: several labels over one block stack up instead of overlapping. */
    private static final double LINE = 0.27;

    /** Top of the labels already drawn over each block this frame. */
    private static final Map<BlockPos, Double> STACK = new HashMap<>();

    public static final ResourceLocation HUD = ModernArsenal.id("connector_hud");
    private static final int HINT = 0xA0A0A0;

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ConnectorOverlay::onScroll);
        NeoForge.EVENT_BUS.addListener(ConnectorOverlay::onTick);
        NeoForge.EVENT_BUS.addListener(ConnectorOverlay::onRender);
    }

    public static int color(LinkType type) {
        return switch (type) {
            case MODULE -> 0x7FCDE0;
            case TURRET_BEARING -> 0xFFAA33;
            case GUN_BEARING -> 0xFF6666;
            case RESISTOR_X, RESISTOR_Y -> 0xC8A0FF;
            case CANNON -> 0xB0B0B0;
            case MACHINE_GUN -> 0x9ACD32;
            case LOADER -> 0x5FD6A0;
            case LASER_RECEIVER -> 0xFF4FA0;
        };
    }

    private static Optional<ItemStack> connector() {
        var player = Minecraft.getInstance().player;
        if (player == null) return Optional.empty();
        for (ItemStack stack : new ItemStack[]{player.getMainHandItem(), player.getOffhandItem()}) {
            if (stack.is(OpticsRegistries.OPTICS_CONNECTOR.get())) return Optional.of(stack);
        }
        return Optional.empty();
    }

    /** The connector while it links optics: the other tools show nothing of a sight's. */
    private static Optional<ItemStack> optics() {
        return connector().filter(stack -> OpticsConnectorItem.tool(stack) == ConnectorTool.OPTICS);
    }

    /** The sight the connector holds, if it is still there. The server forgets it once the connector leaves the hand. */
    private static Optional<SightBlockEntity> pickedSight(Level level, ItemStack stack) {
        BlockPos pos = OpticsConnectorItem.pickedSight(stack);
        return pos != null && level.getBlockEntity(pos) instanceof SightBlockEntity sight
                ? Optional.of(sight) : Optional.empty();
    }

    /** Shift + wheel: link type, Ctrl + wheel: active module. The plain wheel still scrolls the hotbar. */
    private static void onScroll(InputEvent.MouseScrollingEvent event) {
        boolean shift = Screen.hasShiftDown();
        boolean ctrl = Screen.hasControlDown();
        if (Minecraft.getInstance().screen != null || shift == ctrl || optics().isEmpty()) return;
        double dy = event.getScrollDeltaY();
        if (dy == 0) return;
        PacketDistributor.sendToServer(new ConnectorScrollPacket(ctrl, dy < 0));
        event.setCanceled(true);
    }

    /** Above the hotbar: the tool in use, then for optics the link type and the active module, else what to click next. */
    public static void renderHud(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        Optional<ItemStack> stack = connector();
        if (mc.options.hideGui || mc.level == null || stack.isEmpty() || SightSession.active()) return;
        ConnectorTool tool = OpticsConnectorItem.tool(stack.get());
        LinkType mode = OpticsConnectorItem.mode(stack.get());
        switch (tool) {
            case ATGM -> hud(graphics, tool, mode, OpticsConnectorItem.pickedLauncher(stack.get()) != null, 0, 0);
            case MOUNT -> hud(graphics, tool, mode, OpticsConnectorItem.pickedMount(stack.get()) != null, 0, 0);
            case RADAR -> hud(graphics, tool, mode, OpticsConnectorItem.pickedMonitor(stack.get()) != null, 0, 0);
            case OPTICS -> {
                BlockPos picked = OpticsConnectorItem.pickedSight(stack.get());
                if (picked == null || !(mc.level.getBlockEntity(picked) instanceof SightBlockEntity sight)) {
                    hud(graphics, tool, mode, false, 0, 0);
                } else {
                    int number = OpticsConnectorItem.activeStation(sight, stack.get()).map(s -> OpticsConnectorItem.number(sight, s)).orElse(1);
                    hud(graphics, tool, mode, true, number, sight.stations().size());
                }
            }
        }
    }

    /** {@code picked}: the sight, first launcher or mount is chosen; {@code channel} of {@code channels} is the active one. */
    public static void hud(GuiGraphics graphics, ConnectorTool tool, LinkType mode, boolean picked, int channel, int channels) {
        int y = graphics.guiHeight() - 100;
        hudLine(graphics, y - 11, Component.translatable("optics.modernarsenal.connector.tool", Component.translatable(tool.translationKey())),
                Component.translatable("optics.modernarsenal.hud.tool_hint"), tool.color);
        if (tool != ConnectorTool.OPTICS) {
            hudLine(graphics, y, Component.translatable("optics.modernarsenal.hud." + tool.name().toLowerCase(Locale.ROOT)
                    + (picked ? "_next" : "_first")), null, WHITE);
            return;
        }
        hudLine(graphics, y, Component.translatable("optics.modernarsenal.hud.type", Component.translatable(mode.translationKey())),
                Component.translatable("optics.modernarsenal.hud.type_hint"), color(mode));
        Component module = !picked ? Component.translatable("optics.modernarsenal.hud.no_sight")
                : channels == 0 ? Component.translatable("optics.modernarsenal.hud.no_module")
                : Component.translatable("optics.modernarsenal.hud.module", channel, channels);
        hudLine(graphics, y + 11, module, channels == 0 ? null : Component.translatable("optics.modernarsenal.hud.module_hint"), color(LinkType.MODULE));
    }

    private static void hudLine(GuiGraphics graphics, int y, Component text, Component hint, int color) {
        Font font = Minecraft.getInstance().font;
        int gap = hint == null ? 0 : 6;
        int width = font.width(text) + (hint == null ? 0 : gap + font.width(hint));
        int x = (graphics.guiWidth() - width) / 2;
        graphics.fill(x - 3, y - 2, x + width + 3, y + 9, 0x60000000);
        graphics.drawString(font, text, x, y, 0xFF000000 | color, true);
        if (hint != null) graphics.drawString(font, hint, x + font.width(text) + gap, y, 0xFF000000 | HINT, true);
    }

    private static void onTick(ClientTickEvent.Post event) {
        Level level = Minecraft.getInstance().level;
        Optional<ItemStack> stack = connector();
        if (level == null || stack.isEmpty()) return;
        if (OpticsConnectorItem.tool(stack.get()) == ConnectorTool.RADAR) {
            BlockPos picked = OpticsConnectorItem.pickedMonitor(stack.get()), pos = picked != null ? picked : hovered();
            if (pos != null && level.getBlockEntity(pos) instanceof MonitorBlockEntity monitor) monitor(level, monitor.main(), OpticsConnectorItem.pickedArm(stack.get()));
            return;
        }
        if (OpticsConnectorItem.tool(stack.get()) == ConnectorTool.ATGM) launchers(level, stack.get());
        if (OpticsConnectorItem.tool(stack.get()) != ConnectorTool.OPTICS) return;

        Optional<SightBlockEntity> sight = pickedSight(level, stack.get());
        if (sight.isEmpty()) return;
        sight.ifPresent(s -> {
            outline(level, "sight", s.getBlockPos(), WHITE);
            for (SightBlockEntity.Link link : s.links()) {
                if (SightBlockEntity.stateOf(level, link) != SightBlockEntity.LinkState.VALID) continue;
                outline(level, link, link.pos(), color(link.type()));
            }
        });

        BlockPos hovered = hovered();
        if (hovered == null || level.getBlockEntity(hovered) instanceof SightBlockEntity) return;
        if (OpticsConnectorItem.accepts(level, OpticsConnectorItem.mode(stack.get()), hovered)) {
            outline(level, "hover", hovered, color(OpticsConnectorItem.mode(stack.get())));
        }
    }

    /** The whole screen with its stations, the channels and the guns it lays; the gun in hand has its bearings shown. */
    private static void monitor(Level level, MonitorBlockEntity monitor, BlockPos active) {
        BlockPos far = monitor.mainPos().relative(monitor.right(), monitor.wide() - 1).above(monitor.high() - 1);
        Outliner.getInstance().showAABB("monitor", box(level, monitor.getBlockPos()).minmax(box(level, far))).colored(WHITE).lineWidth(OUTLINE);
        for (BlockPos pos : monitor.stations()) if (level.isLoaded(pos)) outline(level, "station" + pos.asLong(), pos, ConnectorTool.RADAR.color);
        for (BlockPos pos : monitor.guns()) if (level.isLoaded(pos)) outline(level, "laid" + pos.asLong(), pos, color(LinkType.TURRET_BEARING));
        for (BlockPos pos : monitor.arms()) {
            if (!level.isLoaded(pos)) continue;
            outline(level, "arm" + pos.asLong(), pos, color(LinkType.CANNON));
            if (!pos.equals(active)) continue;
            for (BlockPos bearing : monitor.bearings(pos)) if (level.isLoaded(bearing)) outline(level, "turns" + bearing.asLong(), bearing, color(LinkType.GUN_BEARING));
        }
        BlockPos hovered = hovered();
        if (hovered != null && (level.getBlockEntity(hovered) instanceof Station || OpticsConnectorItem.accepts(level, LinkType.GUN_BEARING, hovered)
                || OpticsConnectorItem.accepts(level, LinkType.MACHINE_GUN, hovered) || level.getBlockEntity(hovered) instanceof OpticsModuleBlockEntity)) outline(level, "hover", hovered, WHITE);
    }

    /** The launchers joined so far, or those joined to the one looked at. */
    private static void launchers(Level level, ItemStack stack) {
        BlockPos picked = OpticsConnectorItem.pickedLauncher(stack), hovered = hovered();
        BlockPos first = picked != null ? picked : hovered;
        if (first != null && level.getBlockEntity(first) instanceof AtgmLauncherBlockEntity launcher) {
            for (BlockPos pos : launcher.groupPositions()) outline(level, "atgm" + pos.asLong(), pos, ConnectorTool.ATGM.color);
        }
        if (picked != null && hovered != null && level.getBlockEntity(hovered) instanceof AtgmLauncherBlockEntity) outline(level, "hover", hovered, WHITE);
    }

    private static void outline(Level level, Object key, BlockPos pos, int color) {
        Outliner.getInstance().showAABB(key, box(level, pos)).colored(color).lineWidth(OUTLINE);
    }

    /** What a linked block is framed by. */
    public static AABB box(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        VoxelShape shape = state.getShape(level, pos);
        return shape.isEmpty() ? new AABB(pos) : shape.bounds().move(pos);
    }

    private static BlockPos hovered() {
        HitResult hit = Minecraft.getInstance().hitResult;
        return hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK ? block.getBlockPos() : null;
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        Optional<ItemStack> stack = optics();
        if (level == null || stack.isEmpty() || OpticsConnectorItem.tool(stack.get()) != ConnectorTool.OPTICS || pickedSight(level, stack.get()).isEmpty()) return;
        float pt = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Camera camera = event.getCamera();
        STACK.clear();

        PoseStack ps = event.getPoseStack();
        ps.pushPose();
        Vec3 cam = camera.getPosition();
        ps.translate(-cam.x, -cam.y, -cam.z);
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer quads = buffers.getBuffer(RenderType.debugQuads());
        Matrix4f m = ps.last().pose();

        Optional<SightBlockEntity> sight = pickedSight(level, stack.get());
        BlockPos hovered = hovered();
        if (sight.isPresent()) {
            SightBlockEntity s = sight.get();
            label(level, ps, buffers, camera, s.getBlockPos(), 0.8, Component.translatable("optics.modernarsenal.hint.sight"),
                    WHITE, pt);
            Optional<SightBlockEntity.Station> active = OpticsConnectorItem.activeStation(s, stack.get());
            for (SightBlockEntity.Station station : s.stations()) {
                drawStation(level, ps, m, quads, buffers, camera, s, station, active.orElse(null) == station, pt);
            }
            if (hovered != null && !(level.getBlockEntity(hovered) instanceof SightBlockEntity)) {
                hoverHint(level, ps, buffers, camera, s, active, stack.get(), hovered, pt);
            }
        }

        buffers.endBatch(RenderType.debugQuads());
        buffers.endBatch();
        ps.popPose();
    }

    private static void hoverHint(Level level, PoseStack ps, MultiBufferSource.BufferSource buffers, Camera camera,
                                  SightBlockEntity sight, Optional<SightBlockEntity.Station> active, ItemStack stack,
                                  BlockPos hovered, float pt) {
        LinkType mode = OpticsConnectorItem.mode(stack);
        Optional<SightBlockEntity.Station> station = sight.station(hovered);
        if (OpticsConnectorItem.selects(level, mode, hovered, station.isPresent())) {
            label(level, ps, buffers, camera, hovered, HOVER, Component.translatable("optics.modernarsenal.hint.select",
                    OpticsConnectorItem.number(sight, station.get())), color(LinkType.MODULE), pt);
            return;
        }
        if (!OpticsConnectorItem.accepts(level, mode, hovered)) return;
        Component type = Component.translatable(mode.translationKey());
        Component text;
        if (mode == LinkType.MODULE) {
            text = Component.translatable(station.isPresent() ? "optics.modernarsenal.hint.unlink" : "optics.modernarsenal.hint.link", type);
        } else if (active.isEmpty()) {
            text = Component.translatable("optics.modernarsenal.connector.no_station");
        } else if (OpticsConnectorItem.ownMount(level, active.get(), hovered)) {
            text = Component.translatable("mount.modernarsenal.connector.own");
        } else {
            boolean linked = active.get().parts(mode).contains(hovered);
            text = Component.translatable(linked ? "optics.modernarsenal.hint.unlink" : "optics.modernarsenal.hint.link_to",
                    type, OpticsConnectorItem.number(sight, active.get()));
        }
        label(level, ps, buffers, camera, hovered, HOVER, text, color(mode), pt);
    }

    /** The module's line of sight and its bearings' turn arrows, all against this station's own barrel. */
    private static void drawStation(Level level, PoseStack ps, Matrix4f m, VertexConsumer quads,
                                    MultiBufferSource.BufferSource buffers, Camera camera, SightBlockEntity sight,
                                    SightBlockEntity.Station station, boolean active, float pt) {
        int number = OpticsConnectorItem.number(sight, station);
        Vector3f barrel = null;
        if (stateOk(level, LinkType.MODULE, station.module())
                && level.getBlockEntity(station.module()) instanceof OpticsModuleBlockEntity module) {
            int color = color(LinkType.MODULE);
            Vec3 eye = toWorld(level, station.module(), module.eyeLocal(pt), pt);
            barrel = rotate(level, station.module(), module.forwardLocal(), pt);
            straightArrow(m, quads, eye, barrel, 1.5F, color);
            label(level, ps, buffers, camera, station.module(), 0.9, Component.translatable(
                    active ? "optics.modernarsenal.hint.station_active" : "optics.modernarsenal.hint.station", number),
                    active ? WHITE : color, pt);
        }
        Vector3f up = up(level, station, pt);
        for (LinkType type : LinkType.values()) {
            if (type == LinkType.MODULE) continue;
            for (BlockPos pos : station.parts(type)) {
                if (stateOk(level, type, pos)) drawPart(level, ps, m, quads, buffers, camera, type, pos, number, barrel, up, pt);
            }
        }
    }

    private static boolean stateOk(Level level, LinkType type, BlockPos pos) {
        return SightBlockEntity.stateOf(level, new SightBlockEntity.Link(type, pos)) == SightBlockEntity.LinkState.VALID;
    }

    private static void drawPart(Level level, PoseStack ps, Matrix4f m, VertexConsumer quads,
                                 MultiBufferSource.BufferSource buffers, Camera camera, LinkType type, BlockPos pos,
                                 int number, Vector3f barrel, Vector3f up, float pt) {
        int color = color(type);
        Vec3 c = center(level, pos, pt);
        Component name = Component.translatable(type.translationKey());
        if (type != LinkType.TURRET_BEARING && type != LinkType.GUN_BEARING) {
            label(level, ps, buffers, camera, pos, 0.9, Component.translatable("optics.modernarsenal.hint.part", name, number), color, pt);
            return;
        }
        if (type == LinkType.GUN_BEARING && Mount.at(level, pos).isPresent()) {
            label(level, ps, buffers, camera, pos, 0.9, Component.translatable("optics.modernarsenal.hint.part",
                    level.getBlockState(pos).getBlock().getName(), number), color, pt);
        }
        if (!(level.getBlockEntity(pos) instanceof AbstractDynamicMotorBlockEntity motor)) return;
        Vector3f axis = rotate(level, pos, direction(motor.renderAxis()), pt);
        if (type == LinkType.GUN_BEARING && barrel == null) return;
        turnArrow(m, quads, type, c, axis, barrel, up, color);
        label(level, ps, buffers, camera, pos, 1.2, Component.translatable(
                type == LinkType.TURRET_BEARING ? "optics.modernarsenal.hint.turret" : "optics.modernarsenal.hint.gun",
                name, number), color, pt);
    }

    /** The turn of a bearing at {@code centre} that moves the barrel right, or for the gun's raises it. */
    public static void turnArrow(Matrix4f m, VertexConsumer quads, LinkType type, Vec3 centre, Vector3f axis, Vector3f barrel,
                                 Vector3f up, int color) {
        float sense;
        if (type == LinkType.TURRET_BEARING) {
            // turning right is clockwise seen from above: negative about the upward axis
            sense = axis.dot(up) >= 0 ? -1F : 1F;
        } else {
            // a positive turn moves the barrel along axis x barrel; Y+ is the sense that raises it
            sense = new Vector3f(axis).cross(barrel).dot(up) >= 0 ? 1F : -1F;
        }
        Vec3 hub = centre.add(axis.x * 0.6, axis.y * 0.6, axis.z * 0.6);
        arcArrow(m, quads, hub, axis, 0.9F, sense, color);
    }

    /** The station's turret bearing axis turned to point up, or the world up without one. */
    private static Vector3f up(Level level, SightBlockEntity.Station station, float pt) {
        Optional<BlockPos> pos = station.part(LinkType.TURRET_BEARING);
        if (pos.isPresent() && level.hasChunkAt(pos.get())
                && level.getBlockEntity(pos.get()) instanceof AbstractDynamicMotorBlockEntity motor) {
            Vector3f axis = rotate(level, pos.get(), direction(motor.renderAxis()), pt);
            return axis.y < 0 ? axis.negate() : axis;
        }
        return new Vector3f(0, 1, 0);
    }

    public static void straightArrow(Matrix4f m, VertexConsumer quads, Vec3 from, Vector3f dir, float length, int color) {
        Vec3 d = new Vec3(dir.x, dir.y, dir.z).normalize();
        Vec3 tip = from.add(d.scale(length));
        segment(m, quads, from, tip, color);
        Vec3 side = perpendicular(d);
        Vec3 back = tip.subtract(d.scale(0.3));
        segment(m, quads, tip, back.add(side.scale(0.18)), color);
        segment(m, quads, tip, back.subtract(side.scale(0.18)), color);
    }

    /** Three quarters of a circle about {@code axis}, with its head on the side the turn goes to. */
    private static void arcArrow(Matrix4f m, VertexConsumer quads, Vec3 c, Vector3f axis, float r, float sense, int color) {
        Vec3 n = new Vec3(axis.x, axis.y, axis.z).normalize();
        Vec3 u = perpendicular(n);
        Vec3 v = n.cross(u);
        int steps = 24;
        double sweep = sense * Math.PI * 1.5;
        Vec3 prev = point(c, u, v, r, 0);
        for (int i = 1; i <= steps; i++) {
            Vec3 next = point(c, u, v, r, sweep * i / steps);
            segment(m, quads, prev, next, color);
            prev = next;
        }
        double end = sweep;
        Vec3 tangent = u.scale(-Math.sin(end)).add(v.scale(Math.cos(end))).scale(sense);
        Vec3 radial = u.scale(Math.cos(end)).add(v.scale(Math.sin(end)));
        Vec3 back = prev.subtract(tangent.scale(0.3));
        segment(m, quads, prev, back.add(radial.scale(0.18)), color);
        segment(m, quads, prev, back.subtract(radial.scale(0.18)), color);
    }

    private static Vec3 point(Vec3 c, Vec3 u, Vec3 v, double r, double angle) {
        return c.add(u.scale(r * Math.cos(angle))).add(v.scale(r * Math.sin(angle)));
    }

    /** A thick line: a square prism, each face drawn both ways round so culling never hides it. */
    private static void segment(Matrix4f m, VertexConsumer quads, Vec3 a, Vec3 b, int color) {
        Vec3 d = b.subtract(a);
        if (d.lengthSqr() < 1.0e-8) return;
        Vec3 dir = d.normalize();
        Vec3 p = perpendicular(dir).scale(ARROW / 2);
        Vec3 q = dir.cross(p);
        Vec3[] corners = {p.add(q), p.subtract(q), p.scale(-1).subtract(q), p.scale(-1).add(q)};
        int r = color >> 16 & 0xFF, g = color >> 8 & 0xFF, bl = color & 0xFF;
        for (int i = 0; i < 4; i++) {
            Vec3 c0 = corners[i];
            Vec3 c1 = corners[(i + 1) % 4];
            Vec3[] quad = {a.add(c0), b.add(c0), b.add(c1), a.add(c1)};
            for (Vec3 vtx : quad) quads.addVertex(m, (float) vtx.x, (float) vtx.y, (float) vtx.z).setColor(r, g, bl, 230);
            for (int k = 3; k >= 0; k--) quads.addVertex(m, (float) quad[k].x, (float) quad[k].y, (float) quad[k].z).setColor(r, g, bl, 230);
        }
    }

    private static Vec3 perpendicular(Vec3 d) {
        Vec3 ref = Math.abs(d.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        return d.cross(ref).normalize();
    }

    /** A label over the block, {@code height} above its centre or above the labels already there. */
    private static void label(Level level, PoseStack ps, MultiBufferSource buffers, Camera camera, BlockPos pos,
                              double height, Component text, int color, float pt) {
        double y = Math.max(height, STACK.getOrDefault(pos, Double.NEGATIVE_INFINITY) + LINE);
        STACK.put(pos.immutable(), y);
        Vec3 at = center(level, pos, pt).add(0, y, 0);
        Font font = Minecraft.getInstance().font;
        ps.pushPose();
        ps.translate(at.x, at.y, at.z);
        ps.mulPose(camera.rotation());
        ps.scale(0.025F, -0.025F, 0.025F);
        float x = -font.width(text) / 2F;
        Matrix4f pose = ps.last().pose();
        font.drawInBatch(text, x, 0, 0x40000000 | color, false, pose, buffers, Font.DisplayMode.SEE_THROUGH, 0x50000000, LIGHT);
        font.drawInBatch(text, x, 0, 0xFF000000 | color, false, pose, buffers, Font.DisplayMode.NORMAL, 0, LIGHT);
        ps.popPose();
    }

    private static Vec3 center(Level level, BlockPos pos, float pt) {
        return toWorld(level, pos, Vec3.atCenterOf(pos), pt);
    }

    private static Vec3 toWorld(Level level, BlockPos pos, Vec3 local, float pt) {
        Pose3dc pose = pose(level, pos, pt);
        return pose == null ? local : pose.transformPosition(local);
    }

    private static Vector3f rotate(Level level, BlockPos pos, Vector3f local, float pt) {
        Pose3dc pose = pose(level, pos, pt);
        if (pose != null) new Quaternionf(pose.orientation()).transform(local);
        return local.normalize();
    }

    private static Pose3dc pose(Level level, BlockPos pos, float pt) {
        SubLevel body = Sable.HELPER.getContaining(level, pos);
        return body instanceof ClientSubLevel client ? client.renderPose(pt) : null;
    }

    private static Vector3f direction(Direction d) {
        return new Vector3f(d.getStepX(), d.getStepY(), d.getStepZ());
    }

    private ConnectorOverlay() {}
}
