package dev.modernarsenal.fx.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.fx.BlastPacket;
import dev.modernarsenal.weapons.WeaponsRegistries;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Shows a blast: flash, fire, smoke and sparks, the module's plates flying off, the jet, and the bang. */
@EventBusSubscriber(modid = ModernArsenal.MOD_ID, value = Dist.CLIENT)
public final class BlastClient {

    private static final RenderType SOLID = RenderType.entitySolid(ModernArsenal.id("textures/misc/white.png"));
    private static final int STEEL = 0x55585A, BURNT = 0x26241F;
    private static final int MAX_DEBRIS = 400;
    /** Blocks sound travels in a tick. */
    private static final double SOUND_SPEED = 17;

    /** A flash of light that swells and dies in a few ticks. */
    private static final class Flash {
        final Vec3 at;
        final float radius;
        final int life;
        int age;

        Flash(Vec3 at, float radius, int life) {
            this.at = at;
            this.radius = radius;
            this.life = life;
        }
    }

    /** A line of fire, a warhead's jet; it dies where it is. */
    private static final class Beam {
        final Vec3 from, to;
        final double width;
        final int life;
        int age;

        Beam(Vec3 from, Vec3 to, double width, int life) {
            this.from = from;
            this.to = to;
            this.width = width;
            this.life = life;
        }
    }

    /** A cutting charge's flat jet: the line it leaves from ({@code from} ± {@code half}) and how far it goes. */
    private static final class Blade {
        final Vec3 from, dir, half;
        final double length;
        final int life;
        int age;

        Blade(Vec3 from, Vec3 dir, Vec3 half, double length, int life) {
            this.from = from;
            this.dir = dir;
            this.half = half;
            this.length = length;
            this.life = life;
        }
    }

    private static final List<Blade> BLADES = new ArrayList<>();

    /** A glowing grain of metal thrown out by the blast. */
    private static final class Spark {
        Vec3 pos, before, velocity;
        final int life;
        int age;

        Spark(Vec3 pos, Vec3 velocity, int life) {
            this.pos = before = pos;
            this.velocity = velocity;
            this.life = life;
        }
    }

    private static final List<Flash> FLASHES = new ArrayList<>();
    private static final List<Beam> BEAMS = new ArrayList<>();
    private static final List<Spark> SPARKS = new ArrayList<>();
    private static final List<Debris> DEBRIS = new ArrayList<>();
    private static ClientLevel world;

    public static void accept(BlastPacket p) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        forget(level);
        if (p.kind() == BlastPacket.Kind.JET) jet(level, p.at(), p.along());
        else armour(level, p);
    }

    private static void jet(ClientLevel level, Vec3 charge, Vec3 end) {
        Vec3 dir = end.subtract(charge).normalize();
        BEAMS.add(new Beam(charge, end, 0.3, 6));
        FLASHES.add(new Flash(charge, 2.6f, 4));
        FLASHES.add(new Flash(end, 1.2f, 6));
        // back off the face it hit, and out behind what it pierced
        sparks(level, charge, dir.scale(-1), 0.8, 40, 0.9);
        sparks(level, end, dir, 0.45, 45, 1.3);
        cloud(level, ParticleTypes.FLAME, charge, dir.scale(-0.12), 30, 0.14);
        cloud(level, ParticleTypes.LARGE_SMOKE, charge, dir.scale(-0.05), 25, 0.12);
        cloud(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, charge, new Vec3(0, 0.03, 0), 8, 0.05);
        cloud(level, ParticleTypes.LAVA, end, Vec3.ZERO, 10, 0.1);
        level.addAlwaysVisibleParticle(ParticleTypes.EXPLOSION_EMITTER, true, charge.x, charge.y, charge.z, 0, 0, 0);
        sound(level, WeaponsRegistries.ATGM_HIT.get(), charge, 1);
    }

    private static void armour(ClientLevel level, BlastPacket p) {
        RandomSource random = level.random;
        Vec3 n = p.along().normalize();
        Vec3 at = p.at().add(n.scale(0.15));
        float w = p.width(), h = p.height();
        // the module's own frame: z out of its face
        Quaternionf face = new Quaternionf().rotationTo(new Vector3f(0, 0, 1), n.toVector3f());
        Vec3 right = axis(face, 1, 0, 0), up = axis(face, 0, 1, 0);
        boolean cutting = p.kind() == BlastPacket.Kind.CUTTING;

        FLASHES.add(new Flash(at, 2.2f + 2 * Math.max(w, h), 4));
        sparks(level, at, n, 0.9, 45, 1.1);
        cloud(level, ParticleTypes.FLAME, at, n.scale(0.15), cutting ? 45 : 25, 0.16);
        cloud(level, ParticleTypes.LARGE_SMOKE, at, n.scale(0.07), 25, 0.1);
        cloud(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, at, n.scale(0.03).add(0, 0.02, 0), 7, 0.05);
        level.addAlwaysVisibleParticle(ParticleTypes.EXPLOSION, true, at.x, at.y, at.z, 0, 0, 0);
        sound(level, WeaponsRegistries.ERA_BLAST.get(), at, cutting ? 0.85f : 1);

        switch (p.kind()) {
            // two thin sheets part: one at the threat, one glancing away
            case FLYER -> {
                if (!p.casing()) {
                    plate(random, at, n.scale(0.9), w, h, 0.02f, face, STEEL);
                    plate(random, at, n.scale(0.35).add(up.scale(0.55)), w, h, 0.02f, face, p.colour());
                }
            }
            case HEAVY_LID -> plate(random, at, n.scale(0.7).add(up.scale(0.15)), w, h, 0.09f, face, p.colour());
            case DUAL -> {
                plate(random, at, n.scale(0.75), w, h, 0.07f, face, p.colour());
                plate(random, at, n.scale(0.25).add(right.scale(random.nextBoolean() ? 0.7 : -0.7)), w, h, 0.07f, face, STEEL);
            }
            // flat knives of fire across the threat's way instead of flying plates
            case CUTTING -> knives(level, p.at(), n, right, up, w, h);
            case JET -> {}
        }
        int shards = p.casing() ? 16 : 7;
        for (int i = 0; i < shards; i++) {
            Vec3 from = at.add(right.scale(w * (random.nextDouble() - 0.5))).add(up.scale(h * (random.nextDouble() - 0.5)));
            float size = p.casing() ? 0.06f + random.nextFloat() * 0.16f : 0.03f + random.nextFloat() * 0.08f;
            add(new Debris(from, spread(random, n, 0.8).scale(0.3 + random.nextDouble() * 0.6),
                    new Vector3f(size, size * (0.3f + random.nextFloat() * 0.7f), 0.02f), face,
                    random.nextInt(3) == 0 ? BURNT : p.colour(), i % 3 == 0, random));
        }
    }

    /** A row of long shaped charges, one above another, each throwing its flat jet at the threat. */
    private static void knives(ClientLevel level, Vec3 at, Vec3 n, Vec3 right, Vec3 up, float w, float h) {
        RandomSource random = level.random;
        int rows = Mth.clamp(Math.round(h / 0.11f), 3, 6);
        Vec3 half = right.scale(Math.max(w, 0.25f) * 0.5);
        for (int i = 0; i < rows; i++) {
            Vec3 middle = at.add(up.scale(h * ((i + 0.5) / rows - 0.5)));
            Vec3 dir = n.add(up.scale((random.nextDouble() - 0.5) * 0.12)).normalize();
            double length = 2.2 + random.nextDouble() * 1.4;
            BLADES.add(new Blade(middle, dir, half, length, 5 + random.nextInt(3)));
            // the jet breaks into grains past its tip
            for (int k = 0; k < 8; k++) {
                Vec3 from = middle.add(half.scale(random.nextDouble() * 2 - 1));
                SPARKS.add(new Spark(from, spread(random, dir, 0.08).scale(0.6 + random.nextDouble() * 1.1),
                        6 + random.nextInt(12)));
            }
            Vec3 tip = middle.add(dir.scale(length * 0.6));
            level.addAlwaysVisibleParticle(ParticleTypes.SMOKE, true, tip.x, tip.y, tip.z, dir.x * 0.1, dir.y * 0.1, dir.z * 0.1);
        }
    }

    /** A sheet as wide as its charge that shoots out, cools from white and thins away. */
    private static void blade(VertexConsumer light, PoseStack.Pose pose, Blade b, Vec3 camera, float pt) {
        float age = b.age + pt;
        float left = Math.max(0, 1 - age / (b.life + 1));
        double front = b.length * Math.min(1, age / 2);
        // the tail leaves the charge once the jet is out
        double rear = b.length * 0.6 * Math.max(0, age - 2) / b.life;
        Vec3 tail = b.from.add(b.dir.scale(rear)), tip = b.from.add(b.dir.scale(front));
        Vec3 wide = b.half, narrow = b.half.scale(0.75);
        Additive.quad(light, pose, 0xFF6A10, tail.add(wide), (int) (200 * left), tip.add(narrow), (int) (70 * left),
                tip.subtract(narrow), (int) (70 * left), tail.subtract(wide), (int) (200 * left));
        Vec3 hot = b.half.scale(0.85), middle = tail.lerp(tip, 0.6);
        Additive.quad(light, pose, 0xFFF0C8, tail.add(hot), (int) (170 * left), middle.add(hot), (int) (40 * left),
                middle.subtract(hot), (int) (40 * left), tail.subtract(hot), (int) (170 * left));
        // the leading edge and the two side edges keep the sheet seen when it is looked at edge on
        Additive.streak(light, pose, tip.add(narrow), tip.subtract(narrow), camera, 0.07 * left, 0.07 * left, 0xFFF4D8,
                (int) (255 * left), (int) (255 * left));
        for (int side = -1; side <= 1; side += 2) {
            Additive.streak(light, pose, tail.add(wide.scale(side)), tip.add(narrow.scale(side)), camera, 0.05 * left,
                    0.02 * left, 0xFFC060, (int) (220 * left), (int) (120 * left));
        }
    }

    private static void plate(RandomSource random, Vec3 at, Vec3 velocity, float w, float h, float thick, Quaternionf face,
                              int colour) {
        add(new Debris(at, velocity.add(spread(random, Vec3.ZERO, 0.08)), new Vector3f(w * 0.95f, h * 0.95f, thick), face,
                colour, true, random));
    }

    private static void add(Debris debris) {
        if (DEBRIS.size() >= MAX_DEBRIS) DEBRIS.removeFirst();
        DEBRIS.add(debris);
    }

    private static Vec3 axis(Quaternionf turn, float x, float y, float z) {
        return new Vec3(turn.transform(new Vector3f(x, y, z)));
    }

    /** A direction about {@code dir}, strayed by up to {@code by}. */
    private static Vec3 spread(RandomSource random, Vec3 dir, double by) {
        return dir.add((random.nextDouble() - 0.5) * 2 * by, (random.nextDouble() - 0.5) * 2 * by,
                (random.nextDouble() - 0.5) * 2 * by);
    }

    private static void sparks(ClientLevel level, Vec3 at, Vec3 dir, double cone, int count, double speed) {
        for (int i = 0; i < count; i++) {
            Vec3 v = spread(level.random, dir, cone).normalize().scale(speed * (0.3 + level.random.nextDouble()));
            SPARKS.add(new Spark(at, v, 5 + level.random.nextInt(14)));
        }
    }

    private static void cloud(ClientLevel level, ParticleOptions kind, Vec3 at, Vec3 drift, int count, double burst) {
        for (int i = 0; i < count; i++) {
            Vec3 v = spread(level.random, drift, burst);
            level.addAlwaysVisibleParticle(kind, true, at.x, at.y, at.z, v.x, v.y, v.z);
        }
    }

    /** Heard when it gets there. */
    private static void sound(ClientLevel level, SoundEvent sound, Vec3 at, float pitch) {
        Minecraft mc = Minecraft.getInstance();
        int delay = (int) (mc.gameRenderer.getMainCamera().getPosition().distanceTo(at) / SOUND_SPEED);
        float varied = pitch * (0.93f + level.random.nextFloat() * 0.14f);
        mc.getSoundManager().playDelayed(new SimpleSoundInstance(sound, SoundSource.BLOCKS, 1, varied,
                RandomSource.create(level.random.nextLong()), at.x, at.y, at.z), delay);
    }

    private static void forget(ClientLevel level) {
        if (world == level) return;
        world = level;
        FLASHES.clear();
        BEAMS.clear();
        BLADES.clear();
        SPARKS.clear();
        DEBRIS.clear();
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        forget(mc.level);
        FLASHES.removeIf(f -> ++f.age > f.life);
        BEAMS.removeIf(b -> ++b.age > b.life);
        BLADES.removeIf(b -> ++b.age > b.life);
        SPARKS.removeIf(s -> {
            s.before = s.pos;
            s.velocity = s.velocity.scale(0.86).add(0, -0.03, 0);
            s.pos = s.pos.add(s.velocity);
            return ++s.age > s.life;
        });
        DEBRIS.removeIf(d -> !d.tick(mc.level));
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        if (FLASHES.isEmpty() && BEAMS.isEmpty() && BLADES.isEmpty() && SPARKS.isEmpty() && DEBRIS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level != world) return;
        float pt = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        if (!DEBRIS.isEmpty()) {
            VertexConsumer solid = buffers.getBuffer(SOLID);
            for (Debris d : DEBRIS) d.draw(mc.level, pose, solid, cam, pt);
            buffers.endBatch(SOLID);
        }
        VertexConsumer light = buffers.getBuffer(RenderType.lightning());
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        PoseStack.Pose last = pose.last();
        Quaternionf facing = event.getCamera().rotation();
        for (Flash f : FLASHES) {
            float t = (f.age + pt) / (f.life + 1);
            float radius = f.radius * (0.4f + 0.6f * t);
            int alpha = (int) (255 * Math.max(0, 1 - t));
            Additive.glow(light, last, f.at, facing, radius, 0xFF8420, alpha * 2 / 3);
            Additive.glow(light, last, f.at, facing, radius * 0.45f, 0xFFF4D8, alpha);
        }
        for (Beam b : BEAMS) {
            float left = Math.max(0, 1 - (b.age + pt) / (b.life + 1));
            Additive.streak(light, last, b.from, b.to, cam, b.width * 2.4 * left, b.width * left, 0xFF6A10,
                    (int) (170 * left), (int) (60 * left));
            Additive.streak(light, last, b.from, b.to, cam, b.width * 0.7 * left, b.width * 0.3 * left, 0xFFF0C8,
                    (int) (255 * left), (int) (200 * left));
        }
        for (Blade b : BLADES) blade(light, last, b, cam, pt);
        for (Spark s : SPARKS) {
            Vec3 at = s.before.lerp(s.pos, pt);
            int alpha = (int) (255 * Math.max(0, 1 - (s.age + pt) / (s.life + 1)));
            // thick enough to be seen from far off
            double width = Math.max(0.035, at.distanceTo(cam) * 0.0015);
            Additive.streak(light, last, at.subtract(s.velocity.scale(0.8)), at, cam, width * 0.4, width, 0xFFB040, 0, alpha);
        }
        pose.popPose();
        buffers.endBatch(RenderType.lightning());
    }

    private BlastClient() {}
}
