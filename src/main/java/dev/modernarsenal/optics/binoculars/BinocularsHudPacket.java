package dev.modernarsenal.optics.binoculars;

import dev.modernarsenal.ModernArsenal;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;

/** Server to client while binoculars are held: how the weapons of every ticked channel are laid. Empty hides it. */
public record BinocularsHudPacket(List<Channel> channels) implements CustomPacketPayload {

    /** A ticked channel: its number in the binoculars' list and whether its station aims at a point now. */
    public record Channel(int number, boolean aiming, List<Weapon> weapons) {}

    /**
     * A weapon: its given name or block, whether the ballistics is for it, its barrel now and where it has to point,
     * in the world and in the hull's frame (the body the sight stands on), as azimuth (from north, clockwise) and
     * elevation in degrees, and the angle between the two; NaN where unknown.
     */
    public record Weapon(String name, String block, boolean selected, float[] world, float[] worldNeed,
                         float[] local, float[] localNeed, float error) {}

    public static final Type<BinocularsHudPacket> TYPE = new Type<>(ModernArsenal.id("binoculars_hud"));
    public static final StreamCodec<FriendlyByteBuf, BinocularsHudPacket> CODEC =
            StreamCodec.ofMember(BinocularsHudPacket::write, BinocularsHudPacket::read);

    private static BinocularsHudPacket read(FriendlyByteBuf buf) {
        List<Channel> channels = new ArrayList<>();
        for (int i = buf.readVarInt(); i > 0; i--) {
            int number = buf.readVarInt();
            boolean aiming = buf.readBoolean();
            List<Weapon> weapons = new ArrayList<>();
            for (int j = buf.readVarInt(); j > 0; j--) {
                weapons.add(new Weapon(buf.readUtf(), buf.readUtf(), buf.readBoolean(), pair(buf), pair(buf), pair(buf),
                        pair(buf), buf.readFloat()));
            }
            channels.add(new Channel(number, aiming, weapons));
        }
        return new BinocularsHudPacket(channels);
    }

    private static float[] pair(FriendlyByteBuf buf) {
        return new float[]{buf.readFloat(), buf.readFloat()};
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeVarInt(channels.size());
        for (Channel c : channels) {
            buf.writeVarInt(c.number);
            buf.writeBoolean(c.aiming);
            buf.writeVarInt(c.weapons.size());
            for (Weapon w : c.weapons) {
                buf.writeUtf(w.name);
                buf.writeUtf(w.block);
                buf.writeBoolean(w.selected);
                for (float[] p : new float[][]{w.world, w.worldNeed, w.local, w.localNeed}) {
                    buf.writeFloat(p[0]);
                    buf.writeFloat(p[1]);
                }
                buf.writeFloat(w.error);
            }
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
