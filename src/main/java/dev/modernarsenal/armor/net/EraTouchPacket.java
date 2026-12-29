package dev.modernarsenal.armor.net;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.armor.era.EraNodeBlockEntity;
import dev.modernarsenal.armor.era.EraWorkspace;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/**
 * A right-click on a part from outside the workspace: on its tile {@code piece} alone, or on all that is joined with it;
 * {@code alt} for the item's other use, {@code face} is the side of the part clicked.
 */
public record EraTouchPacket(BlockPos node, UUID part, int piece, boolean single, boolean alt, Direction face) implements CustomPacketPayload {

    public static final Type<EraTouchPacket> TYPE = new Type<>(ModernArsenal.id("era_touch"));
    public static final StreamCodec<ByteBuf, EraTouchPacket> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, EraTouchPacket::node,
            UUIDUtil.STREAM_CODEC, EraTouchPacket::part,
            ByteBufCodecs.VAR_INT, EraTouchPacket::piece,
            ByteBufCodecs.BOOL, EraTouchPacket::single,
            ByteBufCodecs.BOOL, EraTouchPacket::alt,
            Direction.STREAM_CODEC, EraTouchPacket::face,
            EraTouchPacket::new);

    @Override
    public Type<EraTouchPacket> type() {
        return TYPE;
    }

    public static void handle(EraTouchPacket packet, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)
                || !(player.level().getBlockEntity(packet.node) instanceof EraNodeBlockEntity node)) return;
        node.find(packet.part).ifPresent(part -> EraWorkspace.touch(player, node, part, packet.piece, packet.single, packet.alt, packet.face));
    }
}
