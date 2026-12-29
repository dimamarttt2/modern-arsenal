package dev.modernarsenal.weapons.net;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.weapons.block.Gun;
import dev.modernarsenal.weapons.block.GunHost;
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

/** The player behind a machine gun, every tick: where to turn it and whether the trigger is held; or leaving it. */
public record GunnerPacket(BlockPos gun, float yaw, float pitch, boolean fire, boolean active) implements CustomPacketPayload {

    /** How far from the gun its gunner may stand. */
    public static final double REACH = 4.5;

    public static final Type<GunnerPacket> TYPE = new Type<>(ModernArsenal.id("gunner"));
    public static final StreamCodec<FriendlyByteBuf, GunnerPacket> CODEC =
            StreamCodec.ofMember(GunnerPacket::write, GunnerPacket::new);

    private GunnerPacket(FriendlyByteBuf buf) {
        this(buf.readBlockPos(), buf.readFloat(), buf.readFloat(), buf.readBoolean(), buf.readBoolean());
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeBlockPos(gun);
        buf.writeFloat(yaw);
        buf.writeFloat(pitch);
        buf.writeBoolean(fire);
        buf.writeBoolean(active);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(GunnerPacket packet, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !(player.level() instanceof ServerLevel level)) return;
        if (!level.hasChunkAt(packet.gun)) return;
        Gun gun = GunHost.at(level, packet.gun).orElse(null);
        if (gun == null) return;
        boolean manual = gun.profile().map(p -> p.control().manual()).orElse(false);
        if (!packet.active || !manual || !player.isAlive() || !near(level, gun, player)) {
            gun.release(player);
            return;
        }
        if (Float.isFinite(packet.yaw) && Float.isFinite(packet.pitch)) gun.control(player, packet.yaw, packet.pitch, packet.fire);
    }

    private static boolean near(ServerLevel level, Gun gun, ServerPlayer player) {
        Vec3 at = gun.entity().centerLocal();
        SubLevel body = Sable.HELPER.getContaining(level, gun.entity().getBlockPos());
        if (body != null) at = body.logicalPose().transformPosition(at);
        return player.getEyePosition().distanceToSqr(at) <= REACH * REACH;
    }
}
