package dev.modernarsenal.weapons.navy;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.weapons.navy.SonarBlockEntity.Kind;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

/** What a sonar's display shows; {@code open} brings the display up, {@code charged} is enough for a ping, {@code charge} 0..1. */
public record SonarView(BlockPos pos, boolean open, boolean wet, boolean works, boolean charged, float charge, boolean auto, int pause, float heading, List<Mark> marks) implements CustomPacketPayload {

    /** {@code azimuth} from the bow; {@code echoAzimuth}, {@code distance} and {@code depth} as the ping {@code age} ticks ago
     * found them, age -1 when none did. */
    public record Mark(int id, Kind kind, float azimuth, float loud, float echoAzimuth, float distance, float depth, int age) {

        private static Mark of(SonarBlockEntity sonar, SonarBlockEntity.Contact c) {
            boolean echo = c.echo != null;
            return new Mark(c.id, c.kind, (float) sonar.azimuth(c), (float) c.loud, echo ? (float) sonar.azimuth(c.echo) : 0,
                    echo ? (float) c.echo.distanceTo(sonar.inWorld()) : -1, echo ? (float) c.depth : -1,
                    echo ? (int) (sonar.getLevel().getGameTime() - c.echoed) : -1);
        }

        private static void write(FriendlyByteBuf buf, Mark m) {
            buf.writeVarInt(m.id).writeEnum(m.kind);
            buf.writeFloat(m.azimuth).writeFloat(m.loud).writeFloat(m.echoAzimuth).writeFloat(m.distance).writeFloat(m.depth);
            buf.writeVarInt(m.age + 1);
        }

        private static Mark read(FriendlyByteBuf buf) {
            return new Mark(buf.readVarInt(), buf.readEnum(Kind.class), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readFloat(), buf.readVarInt() - 1);
        }
    }

    public static final Type<SonarView> TYPE = new Type<>(ModernArsenal.id("sonar_view"));
    public static final StreamCodec<FriendlyByteBuf, SonarView> CODEC = StreamCodec.ofMember((view, buf) -> {
        buf.writeBlockPos(view.pos).writeBoolean(view.open).writeBoolean(view.wet).writeBoolean(view.works);
        buf.writeBoolean(view.charged).writeFloat(view.charge).writeBoolean(view.auto);
        buf.writeVarInt(view.pause).writeFloat(view.heading);
        buf.writeCollection(view.marks, Mark::write);
    }, buf -> new SonarView(buf.readBlockPos(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(),
            buf.readFloat(), buf.readBoolean(), buf.readVarInt(), buf.readFloat(),
            buf.readList(Mark::read)));

    static SonarView of(SonarBlockEntity sonar, boolean open) {
        return new SonarView(sonar.getBlockPos(), open, sonar.wet(), sonar.works(), sonar.charged(), sonar.charge(), sonar.auto(), sonar.pause(), (float) sonar.heading(),
                sonar.contacts().stream().map(c -> Mark.of(sonar, c)).toList());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
