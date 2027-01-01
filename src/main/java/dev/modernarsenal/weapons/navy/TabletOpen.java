package dev.modernarsenal.weapons.navy;

import dev.modernarsenal.ModernArsenal;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Opens the window of a monitor whose picture was just sent. */
public record TabletOpen(BlockPos monitor) implements CustomPacketPayload {

    public static final Type<TabletOpen> TYPE = new Type<>(ModernArsenal.id("tablet_open"));
    public static final StreamCodec<FriendlyByteBuf, TabletOpen> CODEC = StreamCodec.ofMember(
            (open, buf) -> buf.writeBlockPos(open.monitor), buf -> new TabletOpen(buf.readBlockPos()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
