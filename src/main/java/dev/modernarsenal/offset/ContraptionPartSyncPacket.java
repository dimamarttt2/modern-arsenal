package dev.modernarsenal.offset;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import dev.modernarsenal.ModernArsenal;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Optional;

/** A part was put on, moved or taken off a contraption: the block (empty when taken off) and its data. */
public record ContraptionPartSyncPacket(int entity, BlockPos local, Optional<BlockState> state, CompoundTag nbt)
        implements CustomPacketPayload {

    public static final Type<ContraptionPartSyncPacket> TYPE = new Type<>(ModernArsenal.id("contraption_part_sync"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ContraptionPartSyncPacket> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ContraptionPartSyncPacket::entity,
            BlockPos.STREAM_CODEC, ContraptionPartSyncPacket::local,
            ByteBufCodecs.optional(ByteBufCodecs.idMapper(Block.BLOCK_STATE_REGISTRY)), ContraptionPartSyncPacket::state,
            ByteBufCodecs.COMPOUND_TAG, ContraptionPartSyncPacket::nbt,
            ContraptionPartSyncPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ContraptionPartSyncPacket packet, IPayloadContext context) {
        if (context.player().level().getEntity(packet.entity) instanceof AbstractContraptionEntity entity) {
            ContraptionParts.apply(entity, packet.local, packet.state.orElse(null), packet.nbt);
        }
    }
}
