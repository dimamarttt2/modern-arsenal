package dev.modernarsenal.optics.binoculars;

import dev.modernarsenal.ModernArsenal;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;

/**
 * The binoculars menu, server to client: every link as the server sees it, the numbers for scripts and the view mode.
 * {@code where} is the Sable body's name or id, empty in the world.
 */
public record BinocularsMenuPacket(List<Row> rows, List<Double> data, boolean toggle) implements CustomPacketPayload {

    /**
     * A weapon of a channel: its given name, its block, kind and material ({@link dev.modernarsenal.optics.WeaponInfo}),
     * its round and how many it holds (0 when not counted), empty when unknown; how far it is from the player and
     * where its barrel points in the world (azimuth from north clockwise, elevation; NaN when unknown).
     */
    public record Weapon(String name, String block, String type, String material, String round, int count,
                         double distance, float azimuth, float elevation, String bearing) {}

    public record Row(BlockPos pos, boolean on, Binoculars.Kind kind, Binoculars.Status status, String where,
                      List<Weapon> weapons, int weapon) {}

    public static final Type<BinocularsMenuPacket> TYPE = new Type<>(ModernArsenal.id("binoculars_menu"));
    public static final StreamCodec<FriendlyByteBuf, BinocularsMenuPacket> CODEC =
            StreamCodec.ofMember(BinocularsMenuPacket::write, BinocularsMenuPacket::read);

    private static BinocularsMenuPacket read(FriendlyByteBuf buf) {
        List<Row> rows = new ArrayList<>();
        for (int i = buf.readVarInt(); i > 0; i--) {
            BlockPos pos = buf.readBlockPos();
            boolean on = buf.readBoolean();
            Binoculars.Kind kind = buf.readEnum(Binoculars.Kind.class);
            Binoculars.Status status = buf.readEnum(Binoculars.Status.class);
            String where = buf.readUtf();
            List<Weapon> weapons = new ArrayList<>();
            for (int j = buf.readVarInt(); j > 0; j--) {
                weapons.add(new Weapon(buf.readUtf(), buf.readUtf(), buf.readUtf(), buf.readUtf(), buf.readUtf(), buf.readVarInt(),
                        buf.readDouble(), buf.readFloat(), buf.readFloat(), buf.readUtf()));
            }
            rows.add(new Row(pos, on, kind, status, where, weapons, buf.readVarInt()));
        }
        List<Double> data = new ArrayList<>();
        for (int i = buf.readVarInt(); i > 0; i--) data.add(buf.readDouble());
        return new BinocularsMenuPacket(rows, data, buf.readBoolean());
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeVarInt(rows.size());
        for (Row r : rows) {
            buf.writeBlockPos(r.pos);
            buf.writeBoolean(r.on);
            buf.writeEnum(r.kind);
            buf.writeEnum(r.status);
            buf.writeUtf(r.where);
            buf.writeVarInt(r.weapons.size());
            for (Weapon w : r.weapons) {
                buf.writeUtf(w.name);
                buf.writeUtf(w.block);
                buf.writeUtf(w.type);
                buf.writeUtf(w.material);
                buf.writeUtf(w.round);
                buf.writeVarInt(w.count);
                buf.writeDouble(w.distance);
                buf.writeFloat(w.azimuth);
                buf.writeFloat(w.elevation);
                buf.writeUtf(w.bearing);
            }
            buf.writeVarInt(r.weapon);
        }
        buf.writeVarInt(data.size());
        data.forEach(buf::writeDouble);
        buf.writeBoolean(toggle);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
