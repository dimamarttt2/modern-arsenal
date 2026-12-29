package dev.modernarsenal.compat.qmodeling;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.mount.Mount;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.joml.Vector3f;
import qwxon.qmodeling.menu.WorkspaceMenu;

/** From a mount's editor: an axis goes through this point, from the block's centre. */
public record MountAxisPacket(BlockPos pos, boolean turret, Vector3f point) implements CustomPacketPayload {

    public static final Type<MountAxisPacket> TYPE = new Type<>(ModernArsenal.id("mount_axis"));
    public static final StreamCodec<FriendlyByteBuf, MountAxisPacket> CODEC = StreamCodec.ofMember(MountAxisPacket::write, MountAxisPacket::new);

    private MountAxisPacket(FriendlyByteBuf buf) {
        this(buf.readBlockPos(), buf.readBoolean(), buf.readVector3f());
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeBlockPos(pos).writeBoolean(turret).writeVector3f(point);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    static void handle(MountAxisPacket packet, IPayloadContext context) {
        Player player = context.player();
        if (!(player.containerMenu instanceof WorkspaceMenu menu) || !menu.getWorkspacePos().equals(packet.pos) || !menu.stillValid(player)
                || !packet.point.isFinite()) return;
        Mount.at(player.level(), packet.pos).filter(mount -> mount.full || !packet.turret)
                .ifPresent(mount -> mount.setAxis(packet.turret, packet.point));
    }
}
