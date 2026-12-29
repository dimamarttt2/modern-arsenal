package dev.modernarsenal.optics.net;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.block.SightBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * The player's gaze in world space, the module it looks through and the controls held by that module's bindings
 * (axes yaw, pitch, roll, thrust; buttons b0..b31 as bits), sent at 20 Hz while looking through a sight;
 * {@code active = false} releases it.
 */
public record GazePacket(BlockPos sight, BlockPos module, boolean active, float x, float y, float z,
                         float[] axes, long buttons) implements CustomPacketPayload {

    public static final int AXES = 4;

    /** The operator has to stand at the sight; farther gazes are ignored. */
    private static final double MAX_DISTANCE = 64.0;

    public static final Type<GazePacket> TYPE = new Type<>(ModernArsenal.id("optics_gaze"));
    public static final StreamCodec<FriendlyByteBuf, GazePacket> CODEC =
            StreamCodec.ofMember(GazePacket::write, GazePacket::new);

    private GazePacket(FriendlyByteBuf buf) {
        this(buf.readBlockPos(), buf.readBlockPos(), buf.readBoolean(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                readAxes(buf), buf.readLong());
    }

    private static float[] readAxes(FriendlyByteBuf buf) {
        float[] axes = new float[AXES];
        for (int i = 0; i < AXES; i++) axes[i] = buf.readFloat();
        return axes;
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeBlockPos(sight);
        buf.writeBlockPos(module);
        buf.writeBoolean(active);
        buf.writeFloat(x);
        buf.writeFloat(y);
        buf.writeFloat(z);
        for (int i = 0; i < AXES; i++) buf.writeFloat(i < axes.length ? axes[i] : 0);
        buf.writeLong(buttons);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(GazePacket packet, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !player.isAlive()) return;
        if (!(player.level() instanceof ServerLevel level) || !level.hasChunkAt(packet.sight)) return;
        if (!(level.getBlockEntity(packet.sight) instanceof SightBlockEntity sight)) return;
        Vec3 at = Vec3.atCenterOf(packet.sight);
        SubLevel body = Sable.HELPER.getContaining(level, packet.sight);
        if (body != null) at = body.logicalPose().transformPosition(at);
        if (packet.active && player.position().distanceToSqr(at) > MAX_DISTANCE * MAX_DISTANCE) return;
        if (!packet.active) {
            sight.releaseGaze(player.getUUID());
            return;
        }
        Vector3f dir = new Vector3f(packet.x, packet.y, packet.z);
        if (!Float.isFinite(dir.x) || !Float.isFinite(dir.y) || !Float.isFinite(dir.z) || dir.lengthSquared() < 0.25F) return;
        float[] axes = new float[AXES];
        for (int i = 0; i < AXES; i++) {
            float v = packet.axes[i];
            axes[i] = Float.isFinite(v) ? Math.max(-1, Math.min(1, v)) : 0;
        }
        sight.setGaze(player.getUUID(), new SightBlockEntity.Gaze(packet.module, dir.normalize(), axes, packet.buttons),
                level.getGameTime());
    }
}
