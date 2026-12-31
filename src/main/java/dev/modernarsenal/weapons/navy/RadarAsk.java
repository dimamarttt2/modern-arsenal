package dev.modernarsenal.weapons.navy;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.net.LoaderPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** From an open radar display: it is still watched, switches the radar, or chooses the contact {@code id}. */
public record RadarAsk(BlockPos pos, Act act, int id) implements CustomPacketPayload {

    public enum Act { WATCH, SWITCH, CHOOSE }

    public static final Type<RadarAsk> TYPE = new Type<>(ModernArsenal.id("radar_ask"));
    public static final StreamCodec<FriendlyByteBuf, RadarAsk> CODEC = StreamCodec.ofMember(
            (ask, buf) -> buf.writeBlockPos(ask.pos).writeEnum(ask.act).writeVarInt(ask.id),
            buf -> new RadarAsk(buf.readBlockPos(), buf.readEnum(Act.class), buf.readVarInt()));

    static void handle(RadarAsk ask, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !LoaderPacket.near(player, ask.pos)
                || !(player.level().getBlockEntity(ask.pos) instanceof Station station)) return;
        station.watched(player);
        if (!(station instanceof RadarBlockEntity radar)) return;
        if (ask.act == Act.SWITCH) radar.turnOn(!radar.on());
        if (ask.act == Act.CHOOSE) radar.choose(ask.id);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
