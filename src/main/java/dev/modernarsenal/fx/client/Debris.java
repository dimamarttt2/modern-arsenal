package dev.modernarsenal.fx.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.modernarsenal.armor.ArmorRegistries;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.function.Function;

/** A piece blown off a module: a tumbling slab that falls, bounces off the ground, lies flat and soon shrinks away. */
final class Debris {

    private static final double GRAVITY = 0.045, DRAG = 0.98, BOUNCE = 0.35;
    /** Ticks a hot piece smokes in flight. */
    private static final int SMOKING = 14;
    /** Ticks a piece takes to shrink away. */
    private static final int FADING = 10;

    private final Vector3f half;
    private final int colour;
    private final int life;
    private final Vector3f axis;
    private float spin;
    private final boolean hot;
    private Vec3 pos, before, velocity;
    private final Quaternionf turn, turnBefore;
    private int age;

    /** {@code size} is the slab's full size in blocks; {@code turn} how it lies when it leaves. */
    Debris(Vec3 pos, Vec3 velocity, Vector3f size, Quaternionf turn, int colour, boolean hot, RandomSource random) {
        this.pos = before = pos;
        this.velocity = velocity;
        half = new Vector3f(size).mul(0.5f);
        this.turn = new Quaternionf(turn);
        turnBefore = new Quaternionf(turn);
        this.colour = colour;
        this.hot = hot;
        axis = new Vector3f(random.nextFloat() - 0.5f, random.nextFloat() - 0.5f, random.nextFloat() - 0.5f).normalize();
        spin = 0.15f + random.nextFloat() * 0.7f;
        life = 50 + random.nextInt(30);
    }

    /** False once it is gone. */
    boolean tick(ClientLevel level) {
        before = pos;
        turnBefore.set(turn);
        if (++age > life) return false;
        if (velocity == Vec3.ZERO) return true;
        fly(at -> solid(level, at));
        if (hot && age < SMOKING) level.addAlwaysVisibleParticle(ParticleTypes.SMOKE, true, pos.x, pos.y, pos.z, 0, 0.01, 0);
        return true;
    }

    /** What stops a piece in a cell; the modules' own colliders do not, as pieces start inside them. */
    private static VoxelShape solid(ClientLevel level, BlockPos at) {
        if (!level.hasChunkAt(at)) return Shapes.empty();
        BlockState state = level.getBlockState(at);
        return state.is(ArmorRegistries.ERA_COLLIDER.get()) ? Shapes.empty() : state.getCollisionShape(level, at);
    }

    /** One tick of flight among what {@code solid} gives for each cell. */
    void fly(Function<BlockPos, VoxelShape> solid) {
        velocity = velocity.scale(DRAG).add(0, -GRAVITY, 0);
        Vec3 next = pos.add(velocity);
        // a block the piece starts inside lets it out
        BlockHitResult hit = BlockGetter.traverseBlocks(pos, next, solid, (blocks, cell) -> {
            BlockHitResult met = blocks.apply(cell).clip(pos, next, cell);
            return met == null || met.isInside() ? null : met;
        }, blocks -> null);
        if (hit == null) {
            pos = next;
            turn.rotateAxis(spin, axis.x, axis.y, axis.z);
            return;
        }
        Vec3 face = Vec3.atLowerCornerOf(hit.getDirection().getNormal());
        double into = -velocity.dot(face);
        spin *= 0.5f;
        if (hit.getDirection() == Direction.UP && into * BOUNCE < 0.08) {
            velocity = Vec3.ZERO;
            pos = hit.getLocation().add(0, half.z + 0.005, 0);
            turn.rotationYXZ(spin * 20, Mth.HALF_PI, 0);
        } else {
            pos = hit.getLocation().add(face.scale(0.01));
            velocity = velocity.add(face.scale(into)).scale(0.5).add(face.scale(into * BOUNCE));
        }
    }

    /** {@code pose} is at the camera, {@code out} an entity buffer with a white texture. */
    void draw(ClientLevel level, PoseStack pose, VertexConsumer out, Vec3 camera, float pt) {
        Vec3 at = before.lerp(pos, pt);
        int light = LevelRenderer.getLightColor(level, BlockPos.containing(at));
        pose.pushPose();
        pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
        pose.mulPose(turnBefore.slerp(turn, pt, new Quaternionf()));
        PoseStack.Pose last = pose.last();
        float left = Mth.clamp((life - age - pt) / FADING, 0, 1);
        float x = half.x * left, y = half.y * left, z = half.z * left;
        face(out, last, light, 0, 0, 1, -x, -y, z, x, -y, z, x, y, z, -x, y, z);
        face(out, last, light, 0, 0, -1, -x, y, -z, x, y, -z, x, -y, -z, -x, -y, -z);
        face(out, last, light, 1, 0, 0, x, -y, -z, x, y, -z, x, y, z, x, -y, z);
        face(out, last, light, -1, 0, 0, -x, -y, z, -x, y, z, -x, y, -z, -x, -y, -z);
        face(out, last, light, 0, 1, 0, -x, y, z, x, y, z, x, y, -z, -x, y, -z);
        face(out, last, light, 0, -1, 0, -x, -y, -z, x, -y, -z, x, -y, z, -x, -y, z);
        pose.popPose();
    }

    private void face(VertexConsumer out, PoseStack.Pose pose, int light, float nx, float ny, float nz, float... v) {
        for (int i = 0; i < 12; i += 3) {
            out.addVertex(pose, v[i], v[i + 1], v[i + 2]).setColor(0xFF000000 | colour).setUv(0, 0)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        }
    }
}
