package dev.modernarsenal.optics.binoculars;

import dev.modernarsenal.ModernArsenal;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;

/** Server to client after a lase: the range from the eye, then from each ticked channel's chosen gun, in metres. */
public record BinocularsRangePacket(long eye, List<Gun> guns) implements CustomPacketPayload {

    public record Gun(int channel, int gun, long metres) {}

    public static final Type<BinocularsRangePacket> TYPE = new Type<>(ModernArsenal.id("binoculars_range"));
    public static final StreamCodec<FriendlyByteBuf, BinocularsRangePacket> CODEC =
            StreamCodec.ofMember(BinocularsRangePacket::write, BinocularsRangePacket::read);

    private static BinocularsRangePacket read(FriendlyByteBuf buf) {
        long eye = buf.readVarLong();
        List<Gun> guns = new ArrayList<>();
        for (int i = Math.min(buf.readVarInt(), 64); i > 0; i--) guns.add(new Gun(buf.readVarInt(), buf.readVarInt(), buf.readVarLong()));
        return new BinocularsRangePacket(eye, guns);
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeVarLong(eye);
        buf.writeVarInt(guns.size());
        for (Gun g : guns) {
            buf.writeVarInt(g.channel());
            buf.writeVarInt(g.gun());
            buf.writeVarLong(g.metres());
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
