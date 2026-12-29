package dev.modernarsenal.offset;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import org.joml.Quaternionf;

import java.util.List;

/**
 * An offset block made of several pieces the adjuster also moves one by one. A piece sits in the block's frame: its
 * offset in 1/16 from the block's centre and its own rotation, both turned and carried along with the whole.
 */
public interface Assembly {

    String TAG = "bundle";

    int count();

    int[] at(int piece);

    Quaternionf turnOf(int piece);

    /** The piece's hitbox around its centre, unturned. */
    List<AABB> boxes(int piece);

    void setPiece(int piece, int x, int y, int z, Quaternionf turn);

    /** Writes a piece's pose into saved block entity data. */
    static void writePiece(CompoundTag tag, int piece, int x, int y, int z, Quaternionf turn) {
        ListTag list = tag.getList(TAG, Tag.TAG_COMPOUND);
        if (piece < 0 || piece >= list.size()) return;
        CompoundTag entry = list.getCompound(piece);
        entry.putInt("x", Mth.clamp(x, -OffsetBlockEntity.MAX_OFFSET, OffsetBlockEntity.MAX_OFFSET));
        entry.putInt("y", Mth.clamp(y, -OffsetBlockEntity.MAX_OFFSET, OffsetBlockEntity.MAX_OFFSET));
        entry.putInt("z", Mth.clamp(z, -OffsetBlockEntity.MAX_OFFSET, OffsetBlockEntity.MAX_OFFSET));
        OffsetBlockEntity.writeTurn(entry, turn);
    }
}
