package dev.modernarsenal.optics.client;

import dev.modernarsenal.optics.loader.RoundStats;
import dev.modernarsenal.weapons.MachineGunProfile;
import dev.modernarsenal.optics.SightSystem;
import dev.modernarsenal.weapons.block.GunHost;
import dev.modernarsenal.optics.loader.LoaderView;
import dev.modernarsenal.optics.loader.LoadedRound;
import java.util.Locale;
import org.joml.Quaternionf;
import net.minecraft.world.level.Level;
import net.minecraft.util.Mth;
import net.minecraft.core.BlockPos;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.world.phys.Vec3;
import dev.modernarsenal.optics.GunLimits;
import dev.ryanhcode.sable.Sable;
import dev.modernarsenal.optics.block.LinkType;
import dev.modernarsenal.mount.Mount;
import dev.modernarsenal.mount.Seat;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import dev.modernarsenal.optics.block.FireControl;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.optics.sight.Sight;
import dev.modernarsenal.optics.sight.SightBulk;
import dev.modernarsenal.optics.sight.SightData;
import dev.modernarsenal.optics.sight.SightPainter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** A linked sight on the screen: what the channel knows now, and GUI quads for the figures. */
final class CustomSightDraw implements SightPainter {

    /** Fewer figures go with the others, a buffer of their own costs more. */
    private static final int BAKED_FROM = 200;
    /** A stroke this much off its width is worth making the buffer again, as the magnification changes. */
    private static final double WIDTH_ERROR = 0.05;
    private static final Map<SightBulk, Baked> BAKED = new IdentityHashMap<>();

    /** @param half half a stroke's width in the figures' own units */
    private record Baked(VertexBuffer buffer, double half) {}

    private final GuiGraphics g;
    private final Map<String, ResourceLocation> textures;
    private final int palette;
    /** One screen pixel in the sight's pixels: no stroke is thinner. */
    private final double pixel;

    private CustomSightDraw(GuiGraphics g, Map<String, ResourceLocation> textures, int palette, float k) {
        this.g = g;
        this.textures = textures;
        this.palette = palette;
        this.pixel = 1 / (k * Minecraft.getInstance().getWindow().getGuiScale());
    }

    static void draw(GuiGraphics g, CustomSights.Loaded custom, @Nullable OpticsModuleBlockEntity m, int h, float cx, float cy,
                     float shift, int palette) {
        float k = h / 1080F;
        SightData data = data(m, shift / k, points(m, g.guiWidth(), h, k));
        g.flush();
        boolean smooth = SightCanvas.begin();
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().scale(k, k, 1);
        try {
            custom.sight().draw(data, new CustomSightDraw(g, custom.textures(), palette, k));
        } finally {
            g.pose().popPose();
            g.flush();
            if (smooth) SightCanvas.end(g);
        }
    }

    private static SightData data(@Nullable OpticsModuleBlockEntity m, double shift, Map<String, double[]> points) {
        Map<String, Object> v = new HashMap<>();
        double zoom = SightSession.zoom();
        int step = SightSession.step() + 1;
        v.put("zoom", zoom);
        v.put("step", (double) step);
        v.put("fov", SightStyle.field(zoom));
        Vector3f forward = SightSession.cameraForward();
        v.put("heading", (Math.toDegrees(Math.atan2(forward.x, -forward.z)) + 360) % 360);
        v.put("elevation", Math.toDegrees(Math.asin(Math.clamp(forward.y, -1F, 1F))));
        v.put("roll", tilt(SightSession.cameraRight()));
        for (String zero : new String[]{"turret", "hull_roll", "hull_pitch"}) v.put(zero, 0.0);
        for (String name : new String[]{"ap_name", "heat_name", "he_name", "mg_name"}) v.put(name, "");
        LocalDateTime now = LocalDateTime.now();
        v.put("seconds", (System.currentTimeMillis() % 3_600_000) / 1000.0);
        v.put("hour", (double) now.getHour());
        v.put("minute", (double) now.getMinute());
        v.put("second", (double) now.getSecond());
        v.put("day", (double) now.getDayOfMonth());
        v.put("month", (double) now.getMonthValue());
        v.put("year", (double) now.getYear());
        v.put("thermal", SightSession.picturePalette() != null);
        v.put("elevation", Math.toDegrees(Math.asin(Math.clamp(forward.y, -1F, 1F))));
        for (String none : new String[]{"round", "round_local", "round_name"}) v.put(none, "");
        Map<String, Float> sensors = new HashMap<>();
        SightData.Flight gun = SightData.Flight.NONE, mg = SightData.Flight.NONE;
        Map<String, SightData.Flight> kinds = new HashMap<>();
        if (m != null) {
            if (m.shownRange() >= 0) v.put("range", (double) m.shownRange());
            String round = m.round();
            v.put("round", FireControl.kindName(round));
            m.kindFlights().forEach((kind, f) -> kinds.put(kind, new SightData.Flight(f.drops(), f.sides(), f.ticks())));
            m.scaleNames().forEach((kind, name) -> v.put(kind.toLowerCase(Locale.ROOT) + "_name", name));
            hull(m, v);
            v.put("sight_view", m.sightView().name().toLowerCase(Locale.ROOT));
            v.put("along_bore", !m.panoramic() && m.bore() != null);
            weapons(m, v, sensors);
            state(m, v, forward);
            sensors.putAll(m.sensors());
            v.put("round_local", round);
            v.put("ready", m.ready());
            v.put("locked", m.lock() != null);
            v.put("weapon", m.weapon() + 1.0);
            v.put("weapons", (double) m.cannonCount());
            v.put("weapon_name", m.weaponName(m.weapon()));
            v.put("channel_name", m.title());
            var channels = SightSession.moduleEntities(m.getLevel());
            v.put("channel", channels.indexOf(m) + 1.0);
            v.put("channels", (double) channels.size());
            gun = new SightData.Flight(m.gunLadder(), m.gunSide(), m.gunTicks());
            mg = new SightData.Flight(m.mgLadder(), m.mgSide(), new float[0]);
        } else {
            // a menu's picture: sample flights, so the sight's scales are there
            gun = new SightData.Flight(SampleFlight.AP, SampleFlight.SIDES, SampleFlight.TICKS);
            mg = new SightData.Flight(SampleFlight.MG, SampleFlight.SIDES, new float[0]);
            kinds.put("AP", gun);
            kinds.put("HE", new SightData.Flight(SampleFlight.HE, SampleFlight.SIDES, SampleFlight.TICKS));
            kinds.put("HEAT", new SightData.Flight(SampleFlight.HEAT, SampleFlight.SIDES, SampleFlight.TICKS));
            v.put("round", "AP");
        }
        // a sight with a scale for shaped charges only shows the high explosive one there when there is nothing better
        if ("".equals(v.get("heat_name")) && !"".equals(v.get("he_name"))) {
            kinds.put("HEAT", kinds.getOrDefault("HE", "HE".equals(v.get("round")) ? gun : SightData.Flight.NONE));
        }
        return new SightData(v, sensors, gun, mg, kinds, zoom, step, shift, points);
    }

    /** The gaze, the locked target and where to aim to hit it, from the middle of the screen. */
    private static Map<String, double[]> points(@Nullable OpticsModuleBlockEntity m, int w, int h, float k) {
        Map<String, double[]> points = new HashMap<>();
        points.put("gaze", point(SightSession.lookInCamera(), w, h, k));
        FireControl.Lock lock = m == null ? null : m.lock();
        if (lock != null && lock.taken() && Sable.HELPER.getContaining(m.getLevel(), lock.at().block()) instanceof ClientSubLevel body) {
            Minecraft mc = Minecraft.getInstance();
            Vec3 to = body.renderPose(mc.getTimer().getGameTimeDeltaPartialTick(false)).transformPosition(lock.at().point())
                    .subtract(mc.gameRenderer.getMainCamera().getPosition());
            points.put("target", point(SightSession.toCamera(to.toVector3f()), w, h, k));
            points.put("lead", point(SightSession.toCamera(to.add(lock.lead()).toVector3f()), w, h, k));
        }
        return points;
    }

    private static double[] point(Vector3f way, int w, int h, float k) {
        float[] at = SightOverlay.onScreen(way, w, h, 0);
        return new double[]{(at[0] - w / 2F) / k, (at[1] - h / 2F) / k};
    }

    /** What is in the breech and within reach; the counts are sensors too, under the kind's short name. */
    private static final int SHELLS = 4;

    private static void weapons(OpticsModuleBlockEntity m, Map<String, Object> v, Map<String, Float> sensors) {
        LoaderView loader = m.loader();
        LoadedRound loaded = loader.loaded(m.weapon());
        ResourceLocation type = loaded != null ? loaded.type() : loader.loading() != null ? loader.loading().type() : null;
        ResourceLocation loading = type;
        // an empty breech: the figures are those of the round on its way, being loaded or asked for
        LoaderView.Box coming = loaded != null ? null : loader.boxes().stream()
                .filter(b -> loading == null ? b.queued() > 0 : b.type().equals(loading)).findFirst().orElse(null);
        if (type == null && coming != null) type = coming.type();
        boolean arms = !loader.boxes().isEmpty() || loader.loading() != null;
        v.put("loaded", loaded != null);
        v.put("reload", loaded != null || !arms ? 1.0 : loader.loading() == null ? 0.0 : (double) loader.loading().fill());
        v.put("queue", (double) loader.pending());
        int ready = 0, members = 0;
        for (int i = 0; i < m.cannonCount(); i++) {
            if (m.batteryState(i) > 0) members++;
            if (m.batteryState(i) == 2) ready++;
        }
        v.put("guns_ready", (double) ready);
        v.put("guns_total", (double) members);
        RoundStats stats = loaded != null ? loaded.stats() : coming != null ? coming.stats() : null;
        if (stats != null) {
            v.put("round_name", (loaded != null ? loaded.item() : coming.round()).getHoverName().getString());
            v.put("pierce", (double) stats.pierce());
            v.put("blast", (double) stats.blast());
            v.put("speed", stats.speed() * 20.0);
            if ("".equals(v.get("round"))) {
                v.put("round", FireControl.kindName(stats.letter()));
                v.put("round_local", stats.letter());
            }
        }
        if (type != null) v.put("round_short", FireControl.shortName(type));
        ResourceLocation chosen = type;
        Map<String, Integer> counts = new HashMap<>();
        int same = 0;
        for (LoaderView.Box box : loader.boxes()) {
            counts.merge(FireControl.kindName(box.stats().letter()), box.count(), Integer::sum);
            if (box.type().equals(chosen)) same += box.count();
        }
        if (type != null && arms) v.put("ammo", (double) same);
        // each round by itself, numbered as the game's list and its keys
        for (int i = 0; i < Math.min(SHELLS, loader.boxes().size()); i++) {
            LoaderView.Box box = loader.boxes().get(i);
            v.put("shell" + (i + 1) + "_name", FireControl.shortName(box.type()));
            v.put("shell" + (i + 1) + "_ammo", (double) box.count());
            v.put("shell" + (i + 1) + "_loaded", box.type().equals(chosen));
        }
        counts.forEach((kind, n) -> count(v, sensors, kind.toLowerCase(Locale.ROOT), n));
        Level level = m.getLevel();
        m.ownGun().or(() -> SightSession.station(level).flatMap(s -> s.part(LinkType.MACHINE_GUN)).flatMap(pos -> GunHost.at(level, pos)))
                .ifPresent(gun -> {
                    count(v, sensors, "mg", gun.rounds());
                    v.put("mg_heat", (double) Math.clamp(gun.heat() / MachineGunProfile.HEAT_LIMIT, 0F, 1F));
                    v.put("mg_overheated", gun.overheated());
                    gun.profile().ifPresent(p -> v.put("mg_rpm", (double) p.rpm()));
                });
        if (m.launcherRounds(m.weapon()) >= 0) {
            v.put("missiles", (double) m.launcherRounds(m.weapon()));
            v.put("missile_tubes", (double) m.launcherTubes(m.weapon()));
        }
    }

    private static void range(Map<String, Object> v, String name, @Nullable GunLimits.Range range) {
        if (range == null) return;
        v.put(name + "_min", (double) range.min());
        v.put(name + "_max", (double) range.max());
    }

    private static void count(Map<String, Object> v, Map<String, Float> sensors, String kind, int n) {
        v.put(kind + "_ammo", (double) n);
        sensors.put(kind, (float) n);
    }

    /** The barrel, the speed, the target and a laser on the vehicle. */
    private static void state(OpticsModuleBlockEntity m, Map<String, Object> v, Vector3f forward) {
        Level level = m.getLevel();
        v.put("gun_elevation", v.get("elevation"));
        Vector3f bore = m.bore();
        var cannon = m.selectedCannon();
        if (bore != null && cannon.isPresent()) {
            Vector3f way = new Vector3f(bore);
            Seat.at(level, cannon.get()).ifPresent(seat -> seat.turn(1).transform(way));
            bodyOf(level, cannon.get()).transform(way).normalize();
            v.put("gun_elevation", Math.toDegrees(Math.asin(Math.clamp(way.y, -1F, 1F))));
            Vector3f up = GunLimits.rotation(level, GunLimits.hull(m)).transform(new Vector3f(0, 1, 0));
            v.put("gun_pitch", Math.toDegrees(Math.asin(Math.clamp(way.dot(up), -1F, 1F))));
        }
        range(v, "gun", m.limits().gun());
        range(v, "turret", m.limits().turret());
        SubLevel body = Sable.HELPER.getContaining(level, m.getBlockPos());
        double moved = body == null ? 0 : body.logicalPose().position().distance(body.lastPose().position());
        v.put("hull_speed", moved * 72);
        v.put("altitude", Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().y);
        v.put("drive", m.drives());
        v.put("autoalign", m.system(SightSystem.AUTOALIGN));
        if (m.lock() != null) {
            if (m.shownRange() >= 0) v.put("target_range", (double) m.shownRange());
            v.put("target_speed", (double) m.targetSpeed());
        }
        var alert = m.alert();
        v.put("laser", alert != null);
        v.put("missile", alert != null && alert.missile());
        if (alert != null) v.put("laser_bearing", (double) Mth.wrapDegrees((float) (heading(alert.direction()) - heading(forward))));
    }

    /**
     * The turret's angle and the hull's lean. The hull is what a mount stands in (the world or a body) or what carries
     * the turret bearing; its front is where the channel looks with the turret at zero.
     */
    private static void hull(OpticsModuleBlockEntity m, Map<String, Object> v) {
        Level level = m.getLevel();
        Quaternionf own = bodyOf(level, m.getBlockPos());
        Quaternionf hull = own;
        Vector3f front = m.forwardLocal();
        front.y = 0;
        if (front.lengthSquared() < 1e-6F) return;
        front.normalize();
        var seat = Seat.at(level, m.getBlockPos());
        if (seat.isPresent()) {
            v.put("turret", (double) Mth.wrapDegrees(seat.get().mount().yaw(1)));
        } else {
            var bearing = SightSession.station(level).flatMap(s -> s.part(LinkType.TURRET_BEARING));
            var mount = bearing.flatMap(pos -> Mount.at(level, pos));
            if (mount.isPresent()) {
                // a channel that lays a mount without riding it
                hull = bodyOf(level, bearing.get());
                v.put("turret", (double) Mth.wrapDegrees(mount.get().yaw(1)));
            } else if (bearing.isPresent() && level.hasChunkAt(bearing.get())) {
                hull = bodyOf(level, bearing.get());
                Vector3f now = hull.conjugate(new Quaternionf()).mul(own).transform(new Vector3f(front));
                v.put("turret", (double) Mth.wrapDegrees((float) (heading(now) - heading(front))));
            }
        }
        Vector3f nose = hull.transform(new Vector3f(front));
        v.put("hull_heading", (heading(nose) + 360) % 360);
        v.put("hull_pitch", Math.toDegrees(Math.asin(Math.clamp(nose.y, -1F, 1F))));
        v.put("hull_roll", tilt(hull.transform(new Vector3f(front).cross(0, 1, 0))));
    }

    private static Quaternionf bodyOf(Level level, BlockPos pos) {
        SubLevel body = Sable.HELPER.getContaining(level, pos);
        return body == null ? new Quaternionf() : new Quaternionf(body.logicalPose().orientation());
    }

    private static double heading(Vector3f way) {
        return Math.toDegrees(Math.atan2(way.x, -way.z));
    }

    /** How far the right hand side hangs below the horizon, degrees. */
    private static double tilt(Vector3f right) {
        return Math.toDegrees(Math.asin(Math.clamp(-right.y, -1F, 1F)));
    }

    private int argb(int color, float alpha) {
        int c = color == 0 ? palette : color;
        return Math.round(Math.clamp(alpha, 0F, 1F) * 255) << 24 | (c & 0xFFFFFF);
    }

    /** A filled figure wider than this both ways is a plate under something, not a stroke, px of a 1080 screen. */
    private static final double PLATE = 12;

    private static int ink(int argb) {
        return SightOverlay.ink(argb);
    }

    /** The GUI culls quads wound the other way than GuiGraphics.fill winds them. */
    private void quad(int argb, double x0, double y0, double x1, double y1, double x2, double y2, double x3, double y3) {
        boolean flip = x0 * y1 - x1 * y0 + x1 * y2 - x2 * y1 + x2 * y3 - x3 * y2 + x3 * y0 - x0 * y3 > 0;
        Matrix4f pose = g.pose().last().pose();
        var buffer = g.bufferSource().getBuffer(RenderType.gui());
        buffer.addVertex(pose, (float) x0, (float) y0, 0).setColor(argb);
        buffer.addVertex(pose, (float) (flip ? x3 : x1), (float) (flip ? y3 : y1), 0).setColor(argb);
        buffer.addVertex(pose, (float) x2, (float) y2, 0).setColor(argb);
        buffer.addVertex(pose, (float) (flip ? x1 : x3), (float) (flip ? y1 : y3), 0).setColor(argb);
    }

    @Override
    public void line(double x0, double y0, double x1, double y1, double width, int color, float alpha) {
        double length = Math.hypot(x1 - x0, y1 - y0);
        if (length < 1e-6) return;
        double t = Math.max(width, pixel) / 2, nx = -(y1 - y0) / length * t, ny = (x1 - x0) / length * t;
        quad(ink(argb(color, alpha)), x0 + nx, y0 + ny, x1 + nx, y1 + ny, x1 - nx, y1 - ny, x0 - nx, y0 - ny);
    }

    @Override
    public void box(double x0, double y0, double x1, double y1, int color, float alpha) {
        double right = Math.max(x1, x0 + pixel), bottom = Math.max(y1, y0 + pixel);
        boolean plate = Math.min(right - x0, bottom - y0) > PLATE;
        quad(plate ? argb(color, alpha) : ink(argb(color, alpha)), x0, y0, x0, bottom, right, bottom, right, y0);
    }

    @Override
    public void ring(double x, double y, double radius, double width, double from, double to, int color, float alpha) {
        if (to <= from) return;
        int n = (int) Math.ceil((to - from) / 4);
        double half = Math.max(width, pixel) / 2, in = Math.max(0, radius - half), out = radius + half;
        int argb = ink(argb(color, alpha));
        for (int i = 0; i < n; i++) {
            double a = Math.toRadians(from + (to - from) * i / n), b = Math.toRadians(from + (to - from) * (i + 1) / n);
            quad(argb, x + out * Math.sin(a), y - out * Math.cos(a), x + out * Math.sin(b), y - out * Math.cos(b),
                    x + in * Math.sin(b), y - in * Math.cos(b), x + in * Math.sin(a), y - in * Math.cos(a));
        }
    }

    /** Many figures at once from the graphics card's memory: only where they are and their colour are set each frame. */
    @Override
    public void bulk(SightBulk bulk, double x, double y, double scale, double turn, double width, int color, float alpha) {
        if (bulk.count() < BAKED_FROM || !(scale > 0)) {
            SightPainter.super.bulk(bulk, x, y, scale, turn, width, color, alpha);
            return;
        }
        double half = Math.max(width, pixel) / 2 / scale;
        Baked baked = BAKED.get(bulk);
        if (baked == null || !bulk.filled() && Math.abs(baked.half / half - 1) > WIDTH_ERROR) {
            if (baked != null) baked.buffer.close();
            baked = bake(bulk, half, SightOverlay.ink(color == 0 ? palette : color));
            BAKED.put(bulk, baked);
        }
        g.flush();
        // baked with their own colours, the figures are not tinted again
        int c = bulk.colored() ? 0xFFFFFF : SightOverlay.ink(color == 0 ? palette : color);
        RenderSystem.enableBlend();
        blend();
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.setShaderColor((c >> 16 & 255) / 255F, (c >> 8 & 255) / 255F, (c & 255) / 255F, Math.clamp(alpha, 0F, 1F));
        Matrix4f at = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(g.pose().last().pose())
                .translate((float) x, (float) y, 0).rotateZ((float) Math.toRadians(turn)).scale((float) scale, (float) scale, 1);
        baked.buffer.bind();
        baked.buffer.drawWithShader(at, RenderSystem.getProjectionMatrix(), GameRenderer.getPositionColorShader());
        VertexBuffer.unbind();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.enableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
    }

    /** As the GUI's own quads: the alpha adds up right on a layer that starts empty. */
    private static void blend() {
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
    }

    /** @param usual the colour of figures that have none of their own, where others do */
    private static Baked bake(SightBulk bulk, double half, int usual) {
        float[] p = bulk.points();
        VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        try (ByteBufferBuilder memory = new ByteBufferBuilder(bulk.count() * 4 * DefaultVertexFormat.POSITION_COLOR.getVertexSize())) {
            BufferBuilder quads = new BufferBuilder(memory, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            if (bulk.filled()) {
                for (int i = 0; i + 8 <= p.length; i += 8) {
                    int own = bulk.color(i / 8);
                    int c = !bulk.colored() ? -1 : 0xFF000000 | (own == 0 ? usual : own);
                    corners(quads, c, p[i], p[i + 1], p[i + 2], p[i + 3], p[i + 4], p[i + 5], p[i + 6], p[i + 7]);
                }
            } else {
                for (int i = 0; i + 4 <= p.length; i += 4) {
                    float x0 = p[i], y0 = p[i + 1], x1 = p[i + 2], y1 = p[i + 3];
                    double length = Math.max(1e-6, Math.hypot(x1 - x0, y1 - y0));
                    float nx = (float) (-(y1 - y0) / length * half), ny = (float) ((x1 - x0) / length * half);
                    corners(quads, -1, x0 + nx, y0 + ny, x1 + nx, y1 + ny, x1 - nx, y1 - ny, x0 - nx, y0 - ny);
                }
            }
            buffer.bind();
            buffer.upload(quads.buildOrThrow());
            VertexBuffer.unbind();
        }
        return new Baked(buffer, half);
    }

    private static void corners(BufferBuilder quads, int argb, float... xy) {
        for (int i = 0; i < 8; i += 2) quads.addVertex(xy[i], xy[i + 1], 0).setColor(argb);
    }

    static void release(Sight sight) {
        for (SightBulk bulk : sight.bulks()) {
            Baked baked = BAKED.remove(bulk);
            if (baked != null) baked.buffer.close();
        }
    }

    /** Ear clipping: a filled path need not be convex. */
    @Override
    public void shape(double[] p, int color, float alpha) {
        int n = p.length / 2;
        double area = 0;
        for (int i = 0; i < n; i++) area += p[2 * i] * p[(2 * i + 3) % p.length] - p[(2 * i + 2) % p.length] * p[2 * i + 1];
        List<Integer> left = new ArrayList<>(n);
        for (int i = 0; i < n; i++) left.add(area > 0 ? i : n - 1 - i);
        double width = 0, height = 0;
        for (int i = 0; i < n; i++) {
            width = Math.max(width, Math.abs(p[2 * i] - p[0]));
            height = Math.max(height, Math.abs(p[2 * i + 1] - p[1]));
        }
        int argb = Math.min(width, height) > PLATE ? argb(color, alpha) : ink(argb(color, alpha));
        for (int i = 0, missed = 0; left.size() > 2 && missed < left.size(); ) {
            int size = left.size();
            int a = left.get((i + size - 1) % size), b = left.get(i % size), c = left.get((i + 1) % size);
            boolean ear = side(p, a, b, p[2 * c], p[2 * c + 1]) >= 0;
            for (int j = 0; ear && j < size; j++) {
                int q = left.get(j);
                if (q == a || q == b || q == c) continue;
                double x = p[2 * q], y = p[2 * q + 1];
                ear = side(p, a, b, x, y) <= 0 || side(p, b, c, x, y) <= 0 || side(p, c, a, x, y) <= 0;
            }
            if (!ear) {
                i++;
                missed++;
                continue;
            }
            quad(argb, p[2 * a], p[2 * a + 1], p[2 * b], p[2 * b + 1], p[2 * c], p[2 * c + 1], p[2 * c], p[2 * c + 1]);
            left.remove(i % size);
            missed = 0;
        }
    }

    /** Which side of the way from corner a to corner b a point is on. */
    private static double side(double[] p, int a, int b, double x, double y) {
        return (p[2 * b] - p[2 * a]) * (y - p[2 * a + 1]) - (p[2 * b + 1] - p[2 * a + 1]) * (x - p[2 * a]);
    }

    @Override
    public void text(String text, double x, double y, double height, Align align, double room, double angle, int color, float alpha) {
        // the font takes a near zero alpha for opaque
        if (alpha < 0.02F) return;
        Font font = Minecraft.getInstance().font;
        double scale = height / font.lineHeight;
        if (room > 0 && font.width(text) * scale > room) scale = room / font.width(text);
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().mulPose(Axis.ZP.rotationDegrees((float) angle));
        g.pose().scale((float) scale, (float) scale, 1);
        int left = align == Align.LEFT ? 0 : align == Align.RIGHT ? -font.width(text) : -font.width(text) / 2;
        g.drawString(font, text, left, -font.lineHeight / 2 + 1, ink(argb(color, alpha)), false);
        g.pose().popPose();
    }

    @Override
    public void image(String texture, double x0, double y0, double x1, double y1, float alpha) {
        ResourceLocation id = textures.containsKey(texture) ? textures.get(texture) : ResourceLocation.tryParse(texture);
        if (id == null) return;
        g.flush();
        RenderSystem.enableBlend();
        blend();
        g.setColor(1, 1, 1, alpha);
        g.pose().pushPose();
        g.pose().translate(x0, y0, 0);
        g.pose().scale((float) (x1 - x0) / 256, (float) (y1 - y0) / 256, 1);
        g.blit(id, 0, 0, 0, 0, 256, 256, 256, 256);
        g.pose().popPose();
        g.setColor(1, 1, 1, 1);
        RenderSystem.disableBlend();
    }
}
