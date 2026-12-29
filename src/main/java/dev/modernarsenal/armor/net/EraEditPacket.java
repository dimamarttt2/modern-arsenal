package dev.modernarsenal.armor.net;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.armor.era.EraNodeBlockEntity;
import dev.modernarsenal.armor.era.EraPart;
import dev.modernarsenal.armor.era.EraWorkspace;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** A batch of edits from a node's workspace: parts moved, rebuilt or added, parts deleted, reloaded, split and emptied into the inventory. */
public record EraEditPacket(BlockPos node, List<CompoundTag> parts, List<UUID> removed, List<UUID> reloaded,
                            List<UUID> split, List<UUID> taken)
        implements CustomPacketPayload {

    public static final int MAX = 512;

    public static final Type<EraEditPacket> TYPE = new Type<>(ModernArsenal.id("era_edit"));
    public static final StreamCodec<ByteBuf, EraEditPacket> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, EraEditPacket::node,
            ByteBufCodecs.COMPOUND_TAG.apply(ByteBufCodecs.list(MAX)), EraEditPacket::parts,
            UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list(MAX)), EraEditPacket::removed,
            UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list(MAX)), EraEditPacket::reloaded,
            UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list(MAX)), EraEditPacket::split,
            UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list(MAX)), EraEditPacket::taken,
            EraEditPacket::new);

    public static EraEditPacket of(BlockPos node, List<EraPart> parts, List<UUID> removed, List<UUID> split) {
        return new EraEditPacket(node, parts.stream().map(EraPart::save).toList(), removed, List.of(), split, List.of());
    }

    public static EraEditPacket reload(BlockPos node, List<UUID> parts) {
        return new EraEditPacket(node, List.of(), List.of(), parts, List.of(), List.of());
    }

    public static EraEditPacket take(BlockPos node, List<UUID> parts, List<UUID> split) {
        return new EraEditPacket(node, List.of(), List.of(), List.of(), split, parts);
    }

    @Override
    public Type<EraEditPacket> type() {
        return TYPE;
    }

    public static void handle(EraEditPacket packet, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)
                || !(player.level().getBlockEntity(packet.node) instanceof EraNodeBlockEntity node)) return;
        List<EraPart> parts = packet.parts.stream().map(EraPart::load).filter(Objects::nonNull).toList();
        EraWorkspace.apply(player, node, parts, packet.removed, packet.reloaded, packet.split, packet.taken);
    }
}
