package dev.modernarsenal.optics.binoculars;

import dev.modernarsenal.ModernArsenal;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

/** A change in the binoculars menu (tick or unlink link {@code index}, pick its weapon {@code value}, bind keys, send the numbers, switch hold/toggle), or a bound key pressed. */
public record BinocularsEditPacket(Op op, int index, int value, List<Double> data) implements CustomPacketPayload {

    public enum Op {
        REFRESH, TOGGLE, REMOVE, WEAPON, DATA, MODE,
        /** Bind key {@code data[0]} on link {@code index}: to weapon {@code value}, or to stepping through them when below 0. */
        BIND,
        /** From a bound key, out of the menu: the next weapon, or weapon {@code value}. */
        CYCLE, SELECT,
        /** A digit: a round of kind {@code value} for the channel, 0 calls off what was asked. */
        LOAD,
        /** Looked through, towards {@code data}: monitors map what is seen. */
        LOOK
    }

    public static final Type<BinocularsEditPacket> TYPE = new Type<>(ModernArsenal.id("binoculars_edit"));
    public static final StreamCodec<FriendlyByteBuf, BinocularsEditPacket> CODEC =
            StreamCodec.ofMember(BinocularsEditPacket::write, BinocularsEditPacket::read);

    public BinocularsEditPacket(Op op, int index, int value) {
        this(op, index, value, List.of());
    }

    private static BinocularsEditPacket read(FriendlyByteBuf buf) {
        Op op = buf.readEnum(Op.class);
        int index = buf.readVarInt();
        int value = buf.readVarInt();
        List<Double> data = new ArrayList<>();
        for (int i = Math.min(buf.readVarInt(), 64); i > 0; i--) data.add(buf.readDouble());
        return new BinocularsEditPacket(op, index, value, data);
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeEnum(op);
        buf.writeVarInt(index);
        buf.writeVarInt(value);
        buf.writeVarInt(data.size());
        data.forEach(buf::writeDouble);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(BinocularsEditPacket packet, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player && player.isAlive()) Binoculars.edit(player, packet);
    }
}
