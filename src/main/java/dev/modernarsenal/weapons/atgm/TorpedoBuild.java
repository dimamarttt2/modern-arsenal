package dev.modernarsenal.weapons.atgm;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

/**
 * What a modular torpedo was assembled from: its head, fuse and engine, and up to {@link #SECTIONS} sections between
 * them, each a charge or fuel. The depth is set on the assembled torpedo.
 */
public record TorpedoBuild(boolean acoustic, Fuse fuse, boolean electric, int charge, int fuel, int depth) {

    public static final int SECTIONS = 4, MAX_DEPTH = 8;

    public enum Fuse implements StringRepresentable {
        CONTACT, MAGNETIC, REMOTE;

        static final Codec<Fuse> CODEC = StringRepresentable.fromEnum(Fuse::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public static final TorpedoBuild DEFAULT = new TorpedoBuild(false, Fuse.CONTACT, false, 1, 1, 3);

    static final Codec<TorpedoBuild> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.BOOL.fieldOf("acoustic").forGetter(TorpedoBuild::acoustic),
            Fuse.CODEC.fieldOf("fuse").forGetter(TorpedoBuild::fuse),
            Codec.BOOL.fieldOf("electric").forGetter(TorpedoBuild::electric),
            Codec.intRange(1, SECTIONS - 1).fieldOf("charge").forGetter(TorpedoBuild::charge),
            Codec.intRange(1, SECTIONS - 1).fieldOf("fuel").forGetter(TorpedoBuild::fuel),
            Codec.intRange(1, MAX_DEPTH).fieldOf("depth").forGetter(TorpedoBuild::depth)
    ).apply(i, TorpedoBuild::new));

    static final StreamCodec<ByteBuf, TorpedoBuild> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);

    TorpedoBuild deeper(int by) {
        return new TorpedoBuild(acoustic, fuse, electric, charge, fuel, Math.floorMod(depth - 1 + by, MAX_DEPTH) + 1);
    }
}
