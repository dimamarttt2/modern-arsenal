package dev.modernarsenal.weapons.navy;

import dev.modernarsenal.ModernArsenal;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

/** With {@code wiped}, all that came before is forgotten. Pieces of the land under a monitor's picture, up to this {@code change} of it; {@code looks} are the keys its tiles point at. */
public record MonitorTerrain(BlockPos pos, int change, boolean wiped, List<String> looks, List<Tile> tiles) implements CustomPacketPayload {

    /** Blocks to a cell and cells to the side of a tile, as powers of two. */
    public static final int CELL = Terrain.CELL, SIDE = Terrain.SIDE;

    /** What saw a cell last, and whether it is warm. */
    public static final int DAY = Terrain.DAY, THERMAL = Terrain.THERMAL, HOT = Terrain.HOT;

    /**
     * {@code at} packs its place as a chunk's, {@code colours} are packed map colours, 0 where nothing was seen;
     * {@code day} and {@code heat} point at the looks that saw each cell.
     */
    public record Tile(long at, byte[] colours, byte[] flags, byte[] day, byte[] heat) {}

    public static final Type<MonitorTerrain> TYPE = new Type<>(ModernArsenal.id("monitor_terrain"));
    public static final StreamCodec<FriendlyByteBuf, MonitorTerrain> CODEC = StreamCodec.ofMember(
            (terrain, buf) -> {
                buf.writeBlockPos(terrain.pos).writeVarInt(terrain.change).writeBoolean(terrain.wiped);
                buf.writeCollection(terrain.looks, (b, look) -> b.writeUtf(look));
                buf.writeCollection(terrain.tiles, (b, tile) -> b.writeLong(tile.at).writeBytes(tile.colours).writeBytes(tile.flags)
                        .writeBytes(tile.day).writeBytes(tile.heat));
            },
            buf -> new MonitorTerrain(buf.readBlockPos(), buf.readVarInt(), buf.readBoolean(), buf.readList(b -> b.readUtf()),
                    buf.readList(b -> new Tile(b.readLong(), cells(b), cells(b), cells(b), cells(b)))));

    private static byte[] cells(FriendlyByteBuf buf) {
        byte[] cells = new byte[Terrain.TILE * Terrain.TILE];
        buf.readBytes(cells);
        return cells;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
