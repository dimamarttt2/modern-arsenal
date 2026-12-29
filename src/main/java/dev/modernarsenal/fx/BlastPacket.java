package dev.modernarsenal.fx;

import dev.modernarsenal.ModernArsenal;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;

/**
 * A blast for the clients to show.
 *
 * @param at     where it happens, world coordinates
 * @param along  the module's face normal; for a jet, where the jet ends
 * @param width  the module cell's size, blocks
 * @param colour the module's paint
 * @param casing whether the module is a light container that the blast tears apart
 */
public record BlastPacket(Kind kind, Vec3 at, Vec3 along, float width, float height, int colour, boolean casing)
        implements CustomPacketPayload {

    /** A warhead's shaped-charge jet, or one of the four classes of reactive armour (docs/ERA_REFERENCE.pdf). */
    public enum Kind { JET, FLYER, HEAVY_LID, DUAL, CUTTING }

    public static final Type<BlastPacket> TYPE = new Type<>(ModernArsenal.id("blast"));
    public static final StreamCodec<FriendlyByteBuf, BlastPacket> CODEC = StreamCodec.of((buf, p) -> {
        buf.writeEnum(p.kind);
        buf.writeVec3(p.at);
        buf.writeVec3(p.along);
        buf.writeFloat(p.width);
        buf.writeFloat(p.height);
        buf.writeInt(p.colour);
        buf.writeBoolean(p.casing);
    }, buf -> new BlastPacket(buf.readEnum(Kind.class), buf.readVec3(), buf.readVec3(), buf.readFloat(), buf.readFloat(),
            buf.readInt(), buf.readBoolean()));

    @Override
    public Type<BlastPacket> type() {
        return TYPE;
    }
}
