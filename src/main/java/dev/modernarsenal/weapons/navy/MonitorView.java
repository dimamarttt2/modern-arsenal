package dev.modernarsenal.weapons.navy;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.block.Readiness;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import org.jetbrains.annotations.Nullable;

import java.util.List;

/** What a monitor shows; {@code busy} is how many of its channels
 * someone else aims with, {@code ready} how many weapons can fire at the {@code chosen} mark, {@code awaits} what the first of the others waits for, null for nothing. */
public record MonitorView(BlockPos pos, float heading, float range, boolean fitted, int filters, boolean auto, int busy, int ready, @Nullable Readiness awaits, int chosen, Ground ground,
                          List<Arms> arms, List<Source> sources, List<Mark> marks) implements CustomPacketPayload {

    static final int MOST = 32;

    /** Where the middle of the picture is in the world; {@code mapped}: there are channels to draw the land, {@code shown}: it is asked for.
     * {@code aimed} with the point of the land the guns are laid on; warm things the thermal ones see. */
    public record Ground(double x, double z, boolean mapped, boolean shown, boolean aimed, int aimX, int aimZ, List<Lens> lenses, List<Hot> hot) {

        /** From the middle, blocks. {@code shape}: what it covers from above, squares {@code dot} half blocks across, their places
         * east and south of itself in turn, half blocks; {@code size} across; {@code look} the key of the sight that sees it. */
        public record Hot(float east, float south, float size, String look, int dot, short[] shape) {}

        private void write(FriendlyByteBuf buf) {
            buf.writeDouble(x).writeDouble(z).writeBoolean(mapped).writeBoolean(shown);
            buf.writeBoolean(aimed).writeInt(aimX).writeInt(aimZ);
            buf.writeCollection(lenses, (b, lens) -> lens.write(b));
            buf.writeCollection(hot, (b, h) -> {
                b.writeFloat(h.east).writeFloat(h.south).writeFloat(h.size);
                b.writeUtf(h.look).writeByte(h.dot).writeVarInt(h.shape.length);
                for (short s : h.shape) b.writeShort(s);
            });
        }

        private static Ground read(FriendlyByteBuf buf) {
            return new Ground(buf.readDouble(), buf.readDouble(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(),
                    buf.readInt(), buf.readInt(), buf.readList(b -> Lens.read(b)), buf.readList(b -> {
                        float east = b.readFloat(), south = b.readFloat(), size = b.readFloat();
                        String look = b.readUtf();
                        int dot = b.readByte();
                        short[] shape = new short[b.readVarInt()];
                        for (int i = 0; i < shape.length; i++) shape[i] = b.readShort();
                        return new Hot(east, south, size, look, dot, shape);
                    }));
        }
    }

    /** A channel in its place on the list; {@code armed}: it fires; {@code several}: there is something to make a battery of; {@code interval} in ticks between
     * the guns of that battery, 0 for all at once. The client has what its arms load at {@code module}. */
    public record Arms(int channel, BlockPos module, String title, boolean armed, boolean battery, boolean several, boolean busy, boolean drives, int interval, List<Weapon> weapons) {}

    /** {@code ALONG}: a machine gun that fires along with the chosen weapon; {@code BUILT_IN}: so does the one the channel is a part of. */
    public enum Role { CANNON, ALONG, BUILT_IN, OTHER }

    /** {@code name} given by the player or empty, {@code block} the key of the block's, {@code rounds} -1 when not a launcher, {@code state} null while it has nothing to do. */
    public record Weapon(String name, String block, int rounds, boolean fires, Role role, @Nullable Readiness state, int reach) {}

    /** How many weapons the trigger fires. */
    public int guns() {
        return (int) arms.stream().filter(Arms::armed).flatMap(a -> a.weapons.stream()).filter(Weapon::fires).count();
    }

    public enum Station { SEARCH, TRACK, SONAR, WARNER, LASER }

    /** What keeps a station from working; {@code CHARGE} only from pinging. */
    public enum Fault { POWER, DRY, CHARGE, BANNED }

    /** {@code on}: it sees now; {@code azimuth} of its own bow mark; {@code pause} in ticks before the next ping, {@code auto}: it pings by itself.
     * {@code LASER} stands for all laser receivers of the channels, {@code auto}: turrets turn onto what they see. */
    public record Source(Station station, boolean on, float azimuth, int pause, boolean auto, @Nullable Fault fault) {}

    /** {@code distance} -1 for a direction alone, {@code speed} -1 when neither it nor the {@code height} is known, {@code depth} -1 likewise. */
    public record Mark(int id, MonitorBlockEntity.Kind kind, boolean friend, float azimuth, float distance, float height, float speed,
                       float depth, float strength, int age) {}

    public static final Type<MonitorView> TYPE = new Type<>(ModernArsenal.id("monitor_view"));
    public static final StreamCodec<FriendlyByteBuf, MonitorView> CODEC = StreamCodec.ofMember((view, buf) -> {
        buf.writeBlockPos(view.pos).writeFloat(view.heading).writeFloat(view.range).writeBoolean(view.fitted);
        buf.writeByte(view.filters).writeBoolean(view.auto);
        buf.writeVarInt(view.busy).writeVarInt(view.ready).writeVarInt(said(view.awaits)).writeVarInt(view.chosen);
        view.ground.write(buf);
        buf.writeCollection(view.arms, (b, a) -> {
            b.writeVarInt(a.channel).writeBlockPos(a.module).writeUtf(a.title).writeBoolean(a.armed).writeBoolean(a.battery).writeBoolean(a.several).writeBoolean(a.busy).writeBoolean(a.drives).writeVarInt(a.interval);
            b.writeCollection(a.weapons, (c, w) -> c.writeUtf(w.name).writeUtf(w.block).writeVarInt(w.rounds).writeVarInt(said(w.state)).writeBoolean(w.fires).writeEnum(w.role).writeVarInt(w.reach));
        });
        buf.writeCollection(view.sources, (b, s) -> b.writeEnum(s.station).writeVarInt(s.pause).writeBoolean(s.on).writeFloat(s.azimuth).writeBoolean(s.auto).writeVarInt(s.fault == null ? 0 : s.fault.ordinal() + 1));
        buf.writeCollection(view.marks, (b, m) -> {
            b.writeVarInt(m.id).writeEnum(m.kind).writeVarInt(m.age).writeBoolean(m.friend).writeFloat(m.azimuth).writeFloat(m.distance);
            b.writeFloat(m.height).writeFloat(m.speed).writeFloat(m.depth).writeFloat(m.strength);
        });
    }, buf -> new MonitorView(buf.readBlockPos(), buf.readFloat(), buf.readFloat(), buf.readBoolean(), buf.readByte(), buf.readBoolean(),
            buf.readVarInt(), buf.readVarInt(), waits(buf.readVarInt()), buf.readVarInt(),
            Ground.read(buf), buf.readList(b ->
                new Arms(b.readVarInt(), b.readBlockPos(), b.readUtf(), b.readBoolean(), b.readBoolean(), b.readBoolean(), b.readBoolean(), b.readBoolean(), b.readVarInt(), b.readList(c -> {
                    String name = c.readUtf(), block = c.readUtf();
                    int rounds = c.readVarInt();
                    Readiness state = waits(c.readVarInt());
                    return new Weapon(name, block, rounds, c.readBoolean(), c.readEnum(Role.class), state, c.readVarInt());
                }))), buf.readList(b -> {
                Station station = b.readEnum(Station.class);
                int pause = b.readVarInt();
                boolean on = b.readBoolean();
                float azimuth = b.readFloat();
                boolean auto = b.readBoolean();
                int fault = b.readVarInt();
                return new Source(station, on, azimuth, pause, auto, fault == 0 ? null : Fault.values()[fault - 1]);
            }), buf.readList(b -> {
                int id = b.readVarInt();
                MonitorBlockEntity.Kind kind = b.readEnum(MonitorBlockEntity.Kind.class);
                int age = b.readVarInt();
                return new Mark(id, kind, b.readBoolean(), b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(), age);
            })));

    private static int said(Readiness state) {
        return state == null ? -1 : state.ordinal();
    }

    private static Readiness waits(int ordinal) {
        return ordinal < 0 || ordinal >= Readiness.values().length ? null : Readiness.values()[ordinal];
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
