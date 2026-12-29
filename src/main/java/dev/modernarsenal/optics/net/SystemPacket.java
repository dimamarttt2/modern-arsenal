package dev.modernarsenal.optics.net;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.SightSystem;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** The wheel in the sight: system number {@code system} of the channel goes on or off. */
public record SystemPacket(BlockPos module, int system) implements CustomPacketPayload {

    public static final Type<SystemPacket> TYPE = new Type<>(ModernArsenal.id("sight_system"));
    public static final StreamCodec<FriendlyByteBuf, SystemPacket> CODEC = StreamCodec.ofMember(SystemPacket::write, SystemPacket::new);

    /** The operator stands at the sight, the module rides the same vehicle. */
    private static final double MAX_DISTANCE = 32;

    private SystemPacket(FriendlyByteBuf buf) {
        this(buf.readBlockPos(), buf.readVarInt());
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeBlockPos(module);
        buf.writeVarInt(system);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(SystemPacket packet, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !player.isAlive()) return;
        if (!(player.level() instanceof ServerLevel level) || !level.hasChunkAt(packet.module)) return;
        if (packet.system < 0 || packet.system >= SightSystem.values().length) return;
        if (!(level.getBlockEntity(packet.module) instanceof OpticsModuleBlockEntity module)) return;
        Vec3 at = Vec3.atCenterOf(packet.module);
        SubLevel body = Sable.HELPER.getContaining(level, packet.module);
        if (body != null) at = body.logicalPose().transformPosition(at);
        if (player.position().distanceToSqr(at) > MAX_DISTANCE * MAX_DISTANCE) return;
        SightSystem system = SightSystem.values()[packet.system];
        boolean on = !module.system(system);
        module.switchGroup(system, on);
        player.displayClientMessage(Component.translatable(on ? "optics.modernarsenal.system.on" : "optics.modernarsenal.system.off",
                system.label()), true);
    }
}
