package dev.modernarsenal.optics.net;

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
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Alt and the wheel in the sight: the range set by hand, {@code notches} steps up or down. */
public record RangePacket(BlockPos module, int notches) implements CustomPacketPayload {

    public static final Type<RangePacket> TYPE = new Type<>(ModernArsenal.id("range"));
    public static final StreamCodec<FriendlyByteBuf, RangePacket> CODEC = StreamCodec.ofMember(RangePacket::write, RangePacket::new);

    /** The operator stands at the sight, the module rides the same vehicle. */
    private static final double MAX_DISTANCE = 32;

    private RangePacket(FriendlyByteBuf buf) {
        this(buf.readBlockPos(), buf.readVarInt());
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeBlockPos(module);
        buf.writeVarInt(notches);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(RangePacket packet, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !player.isAlive()) return;
        if (!(player.level() instanceof ServerLevel level) || !level.hasChunkAt(packet.module)) return;
        if (!(level.getBlockEntity(packet.module) instanceof OpticsModuleBlockEntity module)) return;
        Vec3 at = Vec3.atCenterOf(packet.module);
        SubLevel body = Sable.HELPER.getContaining(level, packet.module);
        if (body != null) at = body.logicalPose().transformPosition(at);
        if (player.position().distanceToSqr(at) > MAX_DISTANCE * MAX_DISTANCE) return;
        module.setRangeByHand(Math.max(-20, Math.min(20, packet.notches)));
    }
}
