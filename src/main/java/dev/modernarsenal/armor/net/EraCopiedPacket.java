package dev.modernarsenal.armor.net;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.armor.era.EraStock;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** A creative player copied elements of {@code preset}: copies are whole, so the opened one is dropped. */
public record EraCopiedPacket(ResourceLocation preset) implements CustomPacketPayload {

    public static final Type<EraCopiedPacket> TYPE = new Type<>(ModernArsenal.id("era_copied"));
    public static final StreamCodec<ByteBuf, EraCopiedPacket> CODEC =
            ResourceLocation.STREAM_CODEC.map(EraCopiedPacket::new, EraCopiedPacket::preset);

    @Override
    public Type<EraCopiedPacket> type() {
        return TYPE;
    }

    public static void handle(EraCopiedPacket packet, IPayloadContext context) {
        if (context.player().getAbilities().instabuild) EraStock.clear(context.player(), packet.preset);
    }
}
