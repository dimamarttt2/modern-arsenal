package dev.modernarsenal.offset;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.weapons.CoaxMount;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Right-click on a contraption block: put the held coaxial gun on that face, or take a part off with a wrench. */
public record ContraptionPartPacket(int entity, BlockPos local, Direction face, InteractionHand hand, boolean remove)
        implements CustomPacketPayload {

    public static final Type<ContraptionPartPacket> TYPE = new Type<>(ModernArsenal.id("contraption_part"));
    public static final StreamCodec<FriendlyByteBuf, ContraptionPartPacket> CODEC =
            StreamCodec.ofMember(ContraptionPartPacket::write, ContraptionPartPacket::new);

    private ContraptionPartPacket(FriendlyByteBuf buf) {
        this(buf.readVarInt(), buf.readBlockPos(), buf.readEnum(Direction.class), buf.readEnum(InteractionHand.class),
                buf.readBoolean());
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeVarInt(entity);
        buf.writeBlockPos(local);
        buf.writeEnum(face);
        buf.writeEnum(hand);
        buf.writeBoolean(remove);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ContraptionPartPacket packet, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !player.isAlive() || player.isSpectator()) return;
        if (!(player.level().getEntity(packet.entity) instanceof AbstractContraptionEntity entity)) return;
        if (packet.remove) ContraptionParts.remove(player, entity, packet.local);
        else CoaxMount.place(player, entity, packet.local, packet.face, packet.hand);
    }
}
