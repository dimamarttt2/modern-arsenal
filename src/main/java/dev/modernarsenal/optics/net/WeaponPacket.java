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

/** C in the sight: the module's fire control goes over to the next linked weapon, or to weapon {@code index} (0-based). */
public record WeaponPacket(BlockPos module, int index) implements CustomPacketPayload {

    public static final int NEXT = -1;

    public static final Type<WeaponPacket> TYPE = new Type<>(ModernArsenal.id("weapon"));
    public static final StreamCodec<FriendlyByteBuf, WeaponPacket> CODEC = StreamCodec.ofMember(WeaponPacket::write, WeaponPacket::new);

    /** The operator stands at the sight, the module rides the same vehicle. */
    private static final double MAX_DISTANCE = 32;

    private WeaponPacket(FriendlyByteBuf buf) {
        this(buf.readBlockPos(), buf.readVarInt() - 1);
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeBlockPos(module);
        buf.writeVarInt(index + 1);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(WeaponPacket packet, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !player.isAlive()) return;
        if (!(player.level() instanceof ServerLevel level) || !level.hasChunkAt(packet.module)) return;
        if (!(level.getBlockEntity(packet.module) instanceof OpticsModuleBlockEntity module)) return;
        Vec3 at = Vec3.atCenterOf(packet.module);
        SubLevel body = Sable.HELPER.getContaining(level, packet.module);
        if (body != null) at = body.logicalPose().transformPosition(at);
        if (player.position().distanceToSqr(at) > MAX_DISTANCE * MAX_DISTANCE) return;
        if (packet.index == NEXT) module.cycleWeapon();
        else module.setWeapon(packet.index);
    }
}
