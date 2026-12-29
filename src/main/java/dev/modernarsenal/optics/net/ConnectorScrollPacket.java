package dev.modernarsenal.optics.net;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.item.OpticsConnectorItem;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Mouse wheel on the held connector: {@code module} picks the active module, otherwise the link type. */
public record ConnectorScrollPacket(boolean module, boolean forward) implements CustomPacketPayload {

    public static final Type<ConnectorScrollPacket> TYPE = new Type<>(ModernArsenal.id("connector_scroll"));
    public static final StreamCodec<FriendlyByteBuf, ConnectorScrollPacket> CODEC =
            StreamCodec.ofMember(ConnectorScrollPacket::write, ConnectorScrollPacket::new);

    private ConnectorScrollPacket(FriendlyByteBuf buf) {
        this(buf.readBoolean(), buf.readBoolean());
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeBoolean(module);
        buf.writeBoolean(forward);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ConnectorScrollPacket packet, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) OpticsConnectorItem.scroll(player, packet.module, packet.forward);
    }
}
