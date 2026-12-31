package dev.modernarsenal.weapons.atgm.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.modernarsenal.fx.client.Additive;
import dev.modernarsenal.weapons.atgm.AtgmMissile;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/** The engine's flame, added light: a flickering plume of crossed blades and a glow that always faces the camera. */
final class AtgmFlame {

    private static final int BLADES = 3;

    /** {@code pose} is at the missile's middle, turned as the world is. */
    static void draw(PoseStack pose, MultiBufferSource buffers, AtgmMissile missile, float partial, Quaternionf camera) {
        boolean boost = missile.motor() == AtgmMissile.BOOST;
        RandomSource random = RandomSource.create(missile.getId() * 31L + (long) ((missile.tickCount + partial) * 3));
        float flicker = 0.75f + 0.5f * random.nextFloat();
        Vec3 back = missile.heading(partial).scale(-1);
        Vec3 nozzle = back.scale(AtgmMissileRenderer.NOZZLE);
        Vec3 side = back.cross(Math.abs(back.y) < 0.99 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
        Vec3 other = back.cross(side);
        double length = (boost ? 4.2 : 1.8) * flicker;
        double width = boost ? 0.36 : 0.22;
        VertexConsumer out = buffers.getBuffer(RenderType.lightning());
        for (int i = 0; i < BLADES; i++) {
            double angle = Math.PI * i / BLADES + random.nextDouble() * 0.4;
            Vec3 across = side.scale(Math.cos(angle)).add(other.scale(Math.sin(angle)));
            blade(out, pose, nozzle, back, across, length, width, 0xFF6A10, 190);
            blade(out, pose, nozzle, back, across, length * 0.5, width * 0.55, 0xFFE9B0, 230);
        }
        float radius = (boost ? 0.85f : 0.5f) * (0.85f + 0.3f * random.nextFloat());
        Additive.glow(out, pose.last(), nozzle, camera, radius, 0xFF8420, 140);
        Additive.glow(out, pose.last(), nozzle, camera, radius * 0.4f, 0xFFF4D8, 255);
    }

    /** A flat tongue of flame: it swells just behind the nozzle and fades out to a point. */
    private static void blade(VertexConsumer out, PoseStack pose, Vec3 from, Vec3 back, Vec3 across, double length,
                              double width, int color, int alpha) {
        Vec3 belly = from.add(back.scale(length * 0.25));
        Vec3 tip = from.add(back.scale(length));
        Additive.quad(out, pose.last(), color, from.add(across.scale(width * 0.5)), alpha, belly.add(across.scale(width)), alpha / 2,
                belly.subtract(across.scale(width)), alpha / 2, from.subtract(across.scale(width * 0.5)), alpha);
        Additive.quad(out, pose.last(), color, belly.add(across.scale(width)), alpha / 2, tip, 0, tip, 0,
                belly.subtract(across.scale(width)), alpha / 2);
    }

    private AtgmFlame() {}
}
