package dev.modernarsenal.weapons.navy;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.net.LoaderPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** From an open sonar display: it is still watched, or sends a ping. */
public record SonarAsk(BlockPos pos, boolean ping) implements CustomPacketPayload {

    public static final Type<SonarAsk> TYPE = new Type<>(ModernArsenal.id("sonar_ask"));
    public static final StreamCodec<FriendlyByteBuf, SonarAsk> CODEC = StreamCodec.ofMember(
            (ask, buf) -> buf.writeBlockPos(ask.pos).writeBoolean(ask.ping), buf -> new SonarAsk(buf.readBlockPos(), buf.readBoolean()));

    static void handle(SonarAsk ask, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !LoaderPacket.near(player, ask.pos)
                || !(player.level().getBlockEntity(ask.pos) instanceof SonarBlockEntity sonar)) return;
        sonar.watched(player);
        if (ask.ping) sonar.ping();
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
