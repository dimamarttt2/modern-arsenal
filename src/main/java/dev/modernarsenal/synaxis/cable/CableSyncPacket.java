package dev.modernarsenal.synaxis.cable;

import dev.modernarsenal.ModernArsenal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

/** All cables of one level, for drawing them; sent whenever they change and when a player enters the level. */
public record CableSyncPacket(ResourceKey<Level> dimension, List<LuacuitCables.Cable> cables) implements CustomPacketPayload {

    public static final Type<CableSyncPacket> TYPE = new Type<>(ModernArsenal.id("cable_sync"));
    public static final StreamCodec<FriendlyByteBuf, CableSyncPacket> CODEC =
            StreamCodec.ofMember(CableSyncPacket::write, CableSyncPacket::read);

    private static CableSyncPacket read(FriendlyByteBuf buf) {
        ResourceKey<Level> dimension = buf.readResourceKey(Registries.DIMENSION);
        int n = buf.readVarInt();
        List<LuacuitCables.Cable> cables = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            cables.add(new LuacuitCables.Cable(BlockPos.of(buf.readLong()), BlockPos.of(buf.readLong()),
                    Direction.from3DDataValue(buf.readByte()), buf.readUtf()));
        }
        return new CableSyncPacket(dimension, cables);
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeResourceKey(dimension);
        buf.writeVarInt(cables.size());
        for (LuacuitCables.Cable c : cables) {
            buf.writeLong(c.luacuit().asLong());
            buf.writeLong(c.pos().asLong());
            buf.writeByte(c.face().get3DDataValue());
            buf.writeUtf(c.name());
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    static void sendAll(ServerLevel level, LuacuitCables cables) {
        PacketDistributor.sendToPlayersInDimension(level, new CableSyncPacket(level.dimension(), cables.all()));
    }

    static void send(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        PacketDistributor.sendToPlayer(player, new CableSyncPacket(level.dimension(), LuacuitCables.get(level).all()));
    }

    static void handle(CableSyncPacket packet, IPayloadContext context) {
        CableView.set(packet.dimension, packet.cables);
    }
}
