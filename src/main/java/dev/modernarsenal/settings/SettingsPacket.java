package dev.modernarsenal.settings;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.settings.client.SettingsScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Opens the settings screen of a block; its values and edits then go through the block's own Synaxis state and commands. */
public record SettingsPacket(BlockPos pos) implements CustomPacketPayload {

    public static final Type<SettingsPacket> TYPE = new Type<>(ModernArsenal.id("settings"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SettingsPacket> CODEC =
            StreamCodec.composite(BlockPos.STREAM_CODEC, SettingsPacket::pos, SettingsPacket::new);

    public static void init(IEventBus modBus) {
        modBus.addListener((RegisterPayloadHandlersEvent e) ->
                e.registrar("1").playToClient(TYPE, CODEC, (p, ctx) -> SettingsScreen.show(p.pos)));
    }

    public static void open(ServerPlayer player, BlockPos pos) {
        PacketDistributor.sendToPlayer(player, new SettingsPacket(pos));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
