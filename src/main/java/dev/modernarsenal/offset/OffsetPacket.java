package dev.modernarsenal.offset;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * The adjuster moved or turned a part: its new offset in 1/16 steps and rotation. {@code entity} is the contraption carrying the part
 * ({@code module} is then its position in the contraption), or -1 for a part in the level.
 */
public record OffsetPacket(int entity, BlockPos module, int x, int y, int z, Quaternionf turn,
                           int piece) implements CustomPacketPayload {

    /** The {@code piece} that stands for an optics channel's viewpoint: its shift from the lens. */
    public static final int EYE = -2;

    /** The player has to stand near the part to move it. */
    private static final double MAX_DISTANCE = 24.0;

    public static final Type<OffsetPacket> TYPE = new Type<>(ModernArsenal.id("module_offset"));
    public static final StreamCodec<FriendlyByteBuf, OffsetPacket> CODEC =
            StreamCodec.ofMember(OffsetPacket::write, OffsetPacket::new);

    private OffsetPacket(FriendlyByteBuf buf) {
        this(buf.readVarInt(), buf.readBlockPos(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readQuaternion(), buf.readVarInt() - 2);
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeVarInt(entity);
        buf.writeBlockPos(module);
        buf.writeVarInt(x);
        buf.writeVarInt(y);
        buf.writeVarInt(z);
        buf.writeQuaternion(turn);
        buf.writeVarInt(piece + 2);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(OffsetPacket packet, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !player.isAlive()) return;
        if (!player.isHolding(OffsetFeature.ADJUSTER.get())) return;
        if (!packet.turn.isFinite() || packet.turn.lengthSquared() < 0.5F) return;
        if (packet.entity >= 0) {
            if (player.level().getEntity(packet.entity) instanceof AbstractContraptionEntity carrier) {
                ContraptionParts.setOffset(player, carrier, packet.module, packet.x, packet.y, packet.z, packet.turn,
                        packet.piece);
            }
            return;
        }
        if (!(player.level() instanceof ServerLevel level) || !level.hasChunkAt(packet.module)) return;
        if (!(level.getBlockEntity(packet.module) instanceof OffsetBlockEntity module)) return;
        Vec3 at = module.centerLocal();
        SubLevel body = Sable.HELPER.getContaining(level, packet.module);
        if (body != null) at = body.logicalPose().transformPosition(at);
        if (player.position().distanceToSqr(at) > MAX_DISTANCE * MAX_DISTANCE) return;
        if (packet.piece == EYE) {
            if (module instanceof OpticsModuleBlockEntity channel) channel.setEyeShift(packet.x, packet.y, packet.z);
        } else if (packet.piece < 0) module.setPose(packet.x, packet.y, packet.z, packet.turn);
        else if (module instanceof Assembly assembly) assembly.setPiece(packet.piece, packet.x, packet.y, packet.z, packet.turn);
    }
}
