package dev.modernarsenal.mount;

import dev.modernarsenal.ModernArsenal;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Where a mount is turning to, how fast at most, and whether it holds still in the world. */
public record MountAimPacket(BlockPos pos, float yaw, float pitch, float yawRate, float pitchRate, boolean steady,
                             boolean yawLocked, boolean pitchLocked) implements CustomPacketPayload {

    public static final Type<MountAimPacket> TYPE = new Type<>(ModernArsenal.id("mount_aim"));
    public static final StreamCodec<FriendlyByteBuf, MountAimPacket> CODEC = StreamCodec.ofMember(MountAimPacket::write, MountAimPacket::new);

    private MountAimPacket(FriendlyByteBuf buf) {
        this(buf.readBlockPos(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readBoolean(),
                buf.readBoolean(), buf.readBoolean());
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeBlockPos(pos).writeFloat(yaw).writeFloat(pitch).writeFloat(yawRate).writeFloat(pitchRate).writeBoolean(steady)
                .writeBoolean(yawLocked).writeBoolean(pitchLocked);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    static void handle(MountAimPacket packet, IPayloadContext context) {
        Mount.at(context.player().level(), packet.pos).ifPresent(mount -> mount.follow(packet));
    }
}
