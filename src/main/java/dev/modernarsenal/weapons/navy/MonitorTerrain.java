package dev.modernarsenal.weapons.navy;

import dev.modernarsenal.ModernArsenal;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

/** Pieces of the land under a monitor's picture, up to this {@code change} of it. */
public record MonitorTerrain(BlockPos pos, int change, List<Tile> tiles) implements CustomPacketPayload {

    /** Blocks to a cell and cells to the side of a tile, as powers of two. */
    public static final int CELL = Terrain.CELL, SIDE = Terrain.SIDE;

    /** What saw a cell last and how, and whether it is warm. */
    public static final int DAY = Terrain.DAY, THERMAL = Terrain.THERMAL, HOT = Terrain.HOT;
    public static final int PALETTE = Terrain.PALETTE, TELEVISION = Terrain.TELEVISION;

    /** {@code at} packs its place as a chunk's, {@code colours} are packed map colours, 0 where nothing was seen. */
    public record Tile(long at, byte[] colours, byte[] flags) {}

    public static final Type<MonitorTerrain> TYPE = new Type<>(ModernArsenal.id("monitor_terrain"));
    public static final StreamCodec<FriendlyByteBuf, MonitorTerrain> CODEC = StreamCodec.ofMember(
            (terrain, buf) -> buf.writeBlockPos(terrain.pos).writeVarInt(terrain.change)
                    .writeCollection(terrain.tiles, (b, tile) -> b.writeLong(tile.at).writeBytes(tile.colours).writeBytes(tile.flags)),
            buf -> new MonitorTerrain(buf.readBlockPos(), buf.readVarInt(), buf.readList(b -> {
                long at = b.readLong();
                byte[] colours = new byte[Terrain.TILE * Terrain.TILE], flags = new byte[Terrain.TILE * Terrain.TILE];
                b.readBytes(colours);
                b.readBytes(flags);
                return new Tile(at, colours, flags);
            })));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
