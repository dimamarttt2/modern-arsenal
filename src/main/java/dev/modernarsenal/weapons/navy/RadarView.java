package dev.modernarsenal.weapons.navy;

import dev.modernarsenal.MAConfig;
import dev.modernarsenal.ModernArsenal;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

/** What a radar's or a receiver's display shows; {@code open} brings it up, {@code allowed} is the server's word on radars,
 * {@code switched} is on with energy or without, {@code charge} 0..1. */
public record RadarView(BlockPos pos, boolean open, RadarBlock.Mode mode, boolean allowed, boolean switched, boolean on, float charge, float heading, float range,
                        int chosen, List<Mark> marks) implements CustomPacketPayload {

    public enum Kind { FOUND, AIR, SHIP, GROUND, HELD, TRACK, SEARCH }

    /** {@code height} over the radar and {@code speed} are a tracking radar's, {@code strength} a receiver's; {@code age} in ticks. */
    public record Mark(int id, Kind kind, float azimuth, float distance, float height, float speed, float strength, int age) {

        private static void write(FriendlyByteBuf buf, Mark m) {
            buf.writeVarInt(m.id).writeEnum(m.kind);
            buf.writeFloat(m.azimuth).writeFloat(m.distance).writeFloat(m.height).writeFloat(m.speed).writeFloat(m.strength);
            buf.writeVarInt(m.age);
        }

        private static Mark read(FriendlyByteBuf buf) {
            return new Mark(buf.readVarInt(), buf.readEnum(Kind.class), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readFloat(), buf.readVarInt());
        }
    }

    public static final Type<RadarView> TYPE = new Type<>(ModernArsenal.id("radar_view"));
    public static final StreamCodec<FriendlyByteBuf, RadarView> CODEC = StreamCodec.ofMember((view, buf) -> {
        buf.writeBlockPos(view.pos).writeBoolean(view.open);
        buf.writeEnum(view.mode).writeBoolean(view.allowed).writeBoolean(view.switched).writeBoolean(view.on);
        buf.writeFloat(view.charge).writeFloat(view.heading).writeFloat(view.range);
        buf.writeVarInt(view.chosen);
        buf.writeCollection(view.marks, Mark::write);
    }, buf -> new RadarView(buf.readBlockPos(), buf.readBoolean(), buf.readEnum(RadarBlock.Mode.class), buf.readBoolean(),
            buf.readBoolean(), buf.readBoolean(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readVarInt(), buf.readList(Mark::read)));

    static RadarView of(RadarBlockEntity radar, boolean open) {
        long now = radar.getLevel().getGameTime();
        boolean tracks = radar.tracks();
        double height = radar.inWorld().y;
        return new RadarView(radar.getBlockPos(), open, tracks ? RadarBlock.Mode.TRACK : RadarBlock.Mode.SEARCH, MAConfig.RADAR_ENABLED.get(),
                radar.switched(), radar.on(), radar.charge(), (float) radar.heading(), (float) radar.range(), radar.chosen(), radar.contacts().stream().map(c -> new Mark(c.id,
                tracks ? Kind.valueOf(c.kind.name()) : Kind.FOUND, (float) radar.azimuth(c.at), (float) c.at.distanceTo(radar.inWorld()),
                tracks ? (float) (c.at.y - height) : 0, tracks ? (float) c.velocity.length() : 0, 1, (int) (now - c.tick))).toList());
    }

    static RadarView of(WarnerBlockEntity warner, boolean open) {
        long now = warner.getLevel().getGameTime();
        return new RadarView(warner.getBlockPos(), open, RadarBlock.Mode.WARNER, MAConfig.RADAR_ENABLED.get(), true, true, 1, (float) warner.heading(), 0, 0,
                warner.signals().stream().map(s -> new Mark(s.id, Kind.valueOf(s.kind.name()), (float) warner.fromBow(s.way), 0, 0, 0,
                        (float) s.strength, (int) (now - s.tick))).toList());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
