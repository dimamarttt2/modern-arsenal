package dev.modernarsenal.optics.net;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.ChairViews;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Where a seated player's camera is and looks, in the world, as they see it (third person included): the line a
 * gun laid without optics follows. Sent every tick while riding.
 */
public record ChairViewPacket(double x, double y, double z, float dx, float dy, float dz) implements CustomPacketPayload {

    public static final Type<ChairViewPacket> TYPE = new Type<>(ModernArsenal.id("chair_view"));
    public static final StreamCodec<FriendlyByteBuf, ChairViewPacket> CODEC =
            StreamCodec.ofMember(ChairViewPacket::write, ChairViewPacket::new);

    private ChairViewPacket(FriendlyByteBuf buf) {
        this(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(), buf.readFloat());
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeDouble(x);
        buf.writeDouble(y);
        buf.writeDouble(z);
        buf.writeFloat(dx);
        buf.writeFloat(dy);
        buf.writeFloat(dz);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ChairViewPacket packet, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) {
            ChairViews.put(player, new Vec3(packet.x, packet.y, packet.z), new Vec3(packet.dx, packet.dy, packet.dz));
        }
    }
}
