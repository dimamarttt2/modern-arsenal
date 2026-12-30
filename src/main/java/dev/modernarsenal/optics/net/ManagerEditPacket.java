package dev.modernarsenal.optics.net;

import dev.modernarsenal.settings.SettingsPacket;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.optics.block.SightBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** A change made in the manager of a sight, client to server; {@code to} is the new place in the list, 0-based. */
public record ManagerEditPacket(Op op, BlockPos sight, BlockPos channel, BlockPos weapon, ItemStack round, int to, String name)
        implements CustomPacketPayload {

    public enum Op {
        REFRESH, NAME_CHANNEL, MOVE_CHANNEL, NAME_WEAPON, MOVE_WEAPON, MOVE_ROUND,
        /** The block settings of the channel, or of the sight. */
        CHANNEL_SETTINGS, SIGHT_SETTINGS
    }

    private static final int MAX_NAME = 64;

    public static final Type<ManagerEditPacket> TYPE = new Type<>(ModernArsenal.id("manager_edit"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ManagerEditPacket> CODEC = StreamCodec.ofMember(
            (p, buf) -> {
                buf.writeEnum(p.op);
                buf.writeBlockPos(p.sight);
                buf.writeBlockPos(p.channel);
                buf.writeBlockPos(p.weapon);
                ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, p.round);
                buf.writeVarInt(p.to);
                buf.writeUtf(p.name, MAX_NAME);
            }, buf -> new ManagerEditPacket(buf.readEnum(Op.class), buf.readBlockPos(), buf.readBlockPos(), buf.readBlockPos(),
                    ItemStack.OPTIONAL_STREAM_CODEC.decode(buf), buf.readVarInt(), buf.readUtf(MAX_NAME)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ManagerEditPacket packet, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !LoaderPacket.near(player, packet.sight)) return;
        if (!(player.level().getBlockEntity(packet.sight) instanceof SightBlockEntity sight)) return;
        if (packet.op == Op.SIGHT_SETTINGS) {
            SettingsPacket.open(player, packet.sight);
            return;
        }
        OpticsModuleBlockEntity module = sight.station(packet.channel).flatMap(s -> s.settings(player.level())).orElse(null);
        if (packet.op == Op.CHANNEL_SETTINGS) {
            if (module != null) SettingsPacket.open(player, packet.channel);
            return;
        }
        if (packet.op == Op.MOVE_CHANNEL) sight.moveStation(packet.channel, packet.to);
        else if (module != null) {
            switch (packet.op) {
                case NAME_CHANNEL -> module.setTitle(packet.name);
                case NAME_WEAPON -> module.nameWeapon(packet.weapon, packet.name);
                case MOVE_WEAPON -> module.moveWeapon(packet.weapon, packet.to);
                case MOVE_ROUND -> module.moveRound(packet.weapon, packet.round, packet.to);
                default -> {}
            }
        }
        ManagerPacket.send(player, sight, false);
    }
}
