package dev.modernarsenal.weapons.navy;

import dev.modernarsenal.ModernArsenal;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** From an open sonar display: it is still watched, sends a ping, or is to ping by itself or stop. */
public record SonarAsk(BlockPos pos, Act act) implements CustomPacketPayload {

    public enum Act { WATCH, PING, AUTO }

    public static final Type<SonarAsk> TYPE = new Type<>(ModernArsenal.id("sonar_ask"));
    public static final StreamCodec<FriendlyByteBuf, SonarAsk> CODEC = StreamCodec.ofMember(
            (ask, buf) -> buf.writeBlockPos(ask.pos).writeEnum(ask.act), buf -> new SonarAsk(buf.readBlockPos(), buf.readEnum(Act.class)));

    static void handle(SonarAsk ask, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !player.level().isLoaded(ask.pos)
                || !(player.level().getBlockEntity(ask.pos) instanceof SonarBlockEntity sonar) || !sonar.near(player)) return;
        sonar.watched(player);
        if (ask.act == Act.PING) sonar.ping();
        if (ask.act == Act.AUTO) sonar.auto(!sonar.auto());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
