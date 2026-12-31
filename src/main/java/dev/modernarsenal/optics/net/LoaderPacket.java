package dev.modernarsenal.optics.net;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** A digit in the sight: the channel's arms load one round of kind {@code number} (1-based); 0 calls off what was asked.
 * {@code raise}: moves that kind a place up in the list instead. */
public record LoaderPacket(BlockPos module, int number, boolean raise) implements CustomPacketPayload {

    public static final Type<LoaderPacket> TYPE = new Type<>(ModernArsenal.id("loader"));
    public static final StreamCodec<FriendlyByteBuf, LoaderPacket> CODEC = StreamCodec.ofMember(
            (packet, buf) -> {
                buf.writeBlockPos(packet.module);
                buf.writeVarInt(packet.number);
                buf.writeBoolean(packet.raise);
            }, buf -> new LoaderPacket(buf.readBlockPos(), buf.readVarInt(), buf.readBoolean()));

    /** The operator stands at the sight, the module rides the same vehicle. */
    private static final double MAX_DISTANCE = 32;

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(LoaderPacket packet, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !near(player, packet.module)) return;
        if (!(player.level().getBlockEntity(packet.module) instanceof OpticsModuleBlockEntity module)) return;
        if (packet.raise) module.raiseRound(packet.number);
        else module.askRound(packet.number);
    }

    /** The player is alive and by the block, on whatever body it rides; its chunk is loaded. */
    public static boolean near(Player player, BlockPos pos) {
        if (!player.isAlive() || !player.level().hasChunkAt(pos)) return false;
        Vec3 at = Vec3.atCenterOf(pos);
        SubLevel body = Sable.HELPER.getContaining(player.level(), pos);
        if (body != null) at = body.logicalPose().transformPosition(at);
        return player.position().distanceToSqr(at) <= MAX_DISTANCE * MAX_DISTANCE;
    }
}
