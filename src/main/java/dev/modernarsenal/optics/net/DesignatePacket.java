package dev.modernarsenal.optics.net;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.binoculars.Binoculars;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Binoculars: lase along the look for every ticked link, or clear what was lased. */
public record DesignatePacket(float x, float y, float z, boolean clear) implements CustomPacketPayload {

    public static final Type<DesignatePacket> TYPE = new Type<>(ModernArsenal.id("designate"));
    public static final StreamCodec<FriendlyByteBuf, DesignatePacket> CODEC =
            StreamCodec.ofMember(DesignatePacket::write, DesignatePacket::new);

    private DesignatePacket(FriendlyByteBuf buf) {
        this(buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readBoolean());
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeFloat(x);
        buf.writeFloat(y);
        buf.writeFloat(z);
        buf.writeBoolean(clear);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(DesignatePacket packet, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !player.isAlive()) return;
        Vec3 look = new Vec3(packet.x, packet.y, packet.z);
        if (!Double.isFinite(look.lengthSqr()) || look.lengthSqr() < 0.25) return;
        Binoculars.lase(player, look.normalize(), packet.clear);
    }
}
