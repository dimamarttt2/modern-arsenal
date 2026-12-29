package dev.modernarsenal.optics.ballistics;

import dev.modernarsenal.ModernArsenal;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public record FarShellPacket(List<Shell> shells) implements CustomPacketPayload {

    /**
     * A shell at the end of a server tick: entity id, entity type (registry id), the item a guided missile is drawn
     * as (registry id, 0 for other shells), position, velocity (blocks per tick).
     */
    public record Shell(int id, int type, int item, Vec3 pos, Vec3 velocity) {}

    public static final Type<FarShellPacket> TYPE = new Type<>(ModernArsenal.id("far_shells"));
    public static final StreamCodec<FriendlyByteBuf, FarShellPacket> CODEC =
            StreamCodec.ofMember(FarShellPacket::write, FarShellPacket::read);

    private static FarShellPacket read(FriendlyByteBuf buf) {
        int n = buf.readVarInt();
        List<Shell> shells = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            shells.add(new Shell(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                    new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()),
                    new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat())));
        }
        return new FarShellPacket(shells);
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeVarInt(shells.size());
        for (Shell s : shells) {
            buf.writeVarInt(s.id);
            buf.writeVarInt(s.type);
            buf.writeVarInt(s.item);
            buf.writeDouble(s.pos.x);
            buf.writeDouble(s.pos.y);
            buf.writeDouble(s.pos.z);
            buf.writeFloat((float) s.velocity.x);
            buf.writeFloat((float) s.velocity.y);
            buf.writeFloat((float) s.velocity.z);
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
