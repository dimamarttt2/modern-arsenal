package dev.modernarsenal.optics.binoculars;

import dev.modernarsenal.ModernArsenal;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.HashMap;
import java.util.Map;

/**
 * Server to client while binoculars are held, when something changed: the weapons and rounds of every ticked channel
 * by its index in the binoculars' list, each a saved {@link dev.modernarsenal.optics.loader.WeaponsView}. The
 * channel's own block may be beyond what the client has loaded.
 */
public record BinocularsWeaponsPacket(Map<Integer, CompoundTag> channels) implements CustomPacketPayload {

    public static final Type<BinocularsWeaponsPacket> TYPE = new Type<>(ModernArsenal.id("binoculars_weapons"));
    public static final StreamCodec<FriendlyByteBuf, BinocularsWeaponsPacket> CODEC = StreamCodec.ofMember(
            (packet, buf) -> buf.writeMap(packet.channels, FriendlyByteBuf::writeVarInt, (b, tag) -> b.writeNbt(tag)),
            buf -> new BinocularsWeaponsPacket(buf.readMap(HashMap::new, FriendlyByteBuf::readVarInt, b -> b.readNbt())));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
