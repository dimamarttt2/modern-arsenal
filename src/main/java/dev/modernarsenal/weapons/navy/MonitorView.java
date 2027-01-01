package dev.modernarsenal.weapons.navy;

import dev.modernarsenal.ModernArsenal;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

/** What a monitor shows; {@code guns} is how many channels are laid on the {@code chosen} mark, {@code arms} how many of them
 * are its own and have no other sight, {@code ready} how many of these can fire. */
public record MonitorView(BlockPos pos, float heading, float range, boolean fitted, int filters, boolean auto, int guns, int arms, int ready, int chosen,
                          List<Source> sources, List<Mark> marks) implements CustomPacketPayload {

    static final int MOST = 32;

    public enum Station { SEARCH, TRACK, SONAR, WARNER }

    /** {@code on}: it sees now; {@code azimuth} of its own bow mark; {@code pause} in ticks before the next ping, {@code auto}: it pings by itself. */
    public record Source(Station station, boolean on, float azimuth, int pause, boolean auto) {}

    /** {@code distance} -1 for a direction alone, {@code speed} -1 when neither it nor the {@code height} is known, {@code depth} -1 likewise. */
    public record Mark(int id, MonitorBlockEntity.Kind kind, boolean friend, float azimuth, float distance, float height, float speed,
                       float depth, float strength, int age) {}

    public static final Type<MonitorView> TYPE = new Type<>(ModernArsenal.id("monitor_view"));
    public static final StreamCodec<FriendlyByteBuf, MonitorView> CODEC = StreamCodec.ofMember((view, buf) -> {
        buf.writeBlockPos(view.pos).writeFloat(view.heading).writeFloat(view.range).writeBoolean(view.fitted);
        buf.writeByte(view.filters).writeBoolean(view.auto);
        buf.writeVarInt(view.guns).writeVarInt(view.arms).writeVarInt(view.ready).writeVarInt(view.chosen);
        buf.writeCollection(view.sources, (b, s) -> b.writeEnum(s.station).writeVarInt(s.pause).writeBoolean(s.on).writeFloat(s.azimuth).writeBoolean(s.auto));
        buf.writeCollection(view.marks, (b, m) -> {
            b.writeVarInt(m.id).writeEnum(m.kind).writeVarInt(m.age).writeBoolean(m.friend).writeFloat(m.azimuth).writeFloat(m.distance);
            b.writeFloat(m.height).writeFloat(m.speed).writeFloat(m.depth).writeFloat(m.strength);
        });
    }, buf -> new MonitorView(buf.readBlockPos(), buf.readFloat(), buf.readFloat(), buf.readBoolean(), buf.readByte(), buf.readBoolean(),
            buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readList(b -> {
                Station station = b.readEnum(Station.class);
                int pause = b.readVarInt();
                return new Source(station, b.readBoolean(), b.readFloat(), pause, b.readBoolean());
            }), buf.readList(b -> {
                int id = b.readVarInt();
                MonitorBlockEntity.Kind kind = b.readEnum(MonitorBlockEntity.Kind.class);
                int age = b.readVarInt();
                return new Mark(id, kind, b.readBoolean(), b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(), age);
            })));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
