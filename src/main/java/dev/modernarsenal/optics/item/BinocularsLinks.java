package dev.modernarsenal.optics.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What binoculars are linked to: optics channels, Luacuits and computers, each with a tick for "lase for it", the
 * numbers last sent to scripts, and whether the right button toggles the view instead of being held. A channel may
 * have keys: one that steps through its weapons, and one per weapon that picks it ({@link #NO_KEY} for none).
 */
public record BinocularsLinks(List<Link> links, List<Double> data, boolean toggle) {

    public static final int MAX_LINKS = 8;
    public static final int DATA = 8;
    public static final BinocularsLinks EMPTY = new BinocularsLinks(List.of(), Collections.nCopies(DATA, 0.0), false);

    public static final int NO_KEY = -1;
    public static final int MAX_WEAPON_KEYS = 16;

    public record Link(GlobalPos pos, boolean on, int cycleKey, List<Integer> weaponKeys) {
        static final Codec<Link> CODEC = RecordCodecBuilder.create(i -> i.group(
                GlobalPos.CODEC.fieldOf("pos").forGetter(Link::pos),
                Codec.BOOL.fieldOf("on").forGetter(Link::on),
                Codec.INT.optionalFieldOf("cycle_key", NO_KEY).forGetter(Link::cycleKey),
                Codec.INT.listOf().optionalFieldOf("weapon_keys", List.of()).forGetter(Link::weaponKeys)).apply(i, Link::new));
        static final StreamCodec<ByteBuf, Link> STREAM_CODEC = StreamCodec.composite(
                GlobalPos.STREAM_CODEC, Link::pos, ByteBufCodecs.BOOL, Link::on, ByteBufCodecs.INT, Link::cycleKey,
                ByteBufCodecs.INT.apply(ByteBufCodecs.list(MAX_WEAPON_KEYS)), Link::weaponKeys, Link::new);

        Link(GlobalPos pos, boolean on) {
            this(pos, on, NO_KEY, List.of());
        }

        public int weaponKey(int weapon) {
            return weapon >= 0 && weapon < weaponKeys.size() ? weaponKeys.get(weapon) : NO_KEY;
        }

        /** {@code weapon} < 0: the key that steps through the weapons. */
        Link withKey(int weapon, int key) {
            if (weapon < 0) return new Link(pos, on, key, weaponKeys);
            List<Integer> keys = new ArrayList<>(weaponKeys);
            while (keys.size() <= weapon) keys.add(NO_KEY);
            keys.set(weapon, key);
            while (!keys.isEmpty() && keys.getLast() == NO_KEY) keys.removeLast();
            return new Link(pos, on, cycleKey, List.copyOf(keys));
        }

        /** The same link with {@code key} taken off wherever it is bound. */
        Link withoutKey(int key) {
            Link link = cycleKey == key ? withKey(-1, NO_KEY) : this;
            for (int j = 0; j < weaponKeys.size(); j++) if (weaponKeys.get(j) == key) link = link.withKey(j, NO_KEY);
            return link;
        }
    }

    public static final Codec<BinocularsLinks> CODEC = RecordCodecBuilder.create(i -> i.group(
            Link.CODEC.listOf().fieldOf("links").forGetter(BinocularsLinks::links),
            Codec.DOUBLE.listOf().optionalFieldOf("data", EMPTY.data).forGetter(BinocularsLinks::data),
            Codec.BOOL.optionalFieldOf("toggle", false).forGetter(BinocularsLinks::toggle))
            .apply(i, BinocularsLinks::new));
    public static final StreamCodec<ByteBuf, BinocularsLinks> STREAM_CODEC = StreamCodec.composite(
            Link.STREAM_CODEC.apply(ByteBufCodecs.list()), BinocularsLinks::links,
            ByteBufCodecs.DOUBLE.apply(ByteBufCodecs.list()), BinocularsLinks::data,
            ByteBufCodecs.BOOL, BinocularsLinks::toggle, BinocularsLinks::new);

    public int indexOf(GlobalPos pos) {
        for (int i = 0; i < links.size(); i++) if (links.get(i).pos().equals(pos)) return i;
        return -1;
    }

    /** Linked and ticked; a new link comes ticked. */
    public BinocularsLinks with(GlobalPos pos) {
        if (indexOf(pos) >= 0 || links.size() >= MAX_LINKS) return this;
        List<Link> next = new ArrayList<>(links);
        next.add(new Link(pos, true));
        return new BinocularsLinks(List.copyOf(next), data, toggle);
    }

    public BinocularsLinks toggled(int index) {
        if (index < 0 || index >= links.size()) return this;
        List<Link> next = new ArrayList<>(links);
        Link link = next.get(index);
        next.set(index, new Link(link.pos(), !link.on(), link.cycleKey(), link.weaponKeys()));
        return new BinocularsLinks(List.copyOf(next), data, toggle);
    }

    public BinocularsLinks without(int index) {
        if (index < 0 || index >= links.size()) return this;
        List<Link> next = new ArrayList<>(links);
        next.remove(index);
        return new BinocularsLinks(List.copyOf(next), data, toggle);
    }

    /** Binds {@code key} (or {@link #NO_KEY}) on link {@code index}, taking it off any other bind first. */
    public BinocularsLinks withKey(int index, int weapon, int key) {
        if (index < 0 || index >= links.size() || weapon >= MAX_WEAPON_KEYS) return this;
        List<Link> next = new ArrayList<>(links);
        if (key != NO_KEY) next.replaceAll(link -> link.withoutKey(key));
        next.set(index, next.get(index).withKey(weapon, key));
        return new BinocularsLinks(List.copyOf(next), data, toggle);
    }

    public BinocularsLinks withData(List<Double> values) {
        List<Double> next = new ArrayList<>();
        for (int i = 0; i < Math.min(DATA, values.size()); i++) next.add(Double.isFinite(values.get(i)) ? values.get(i) : 0.0);
        while (next.size() < DATA) next.add(0.0);
        return new BinocularsLinks(links, List.copyOf(next), toggle);
    }

    public BinocularsLinks withToggle(boolean on) {
        return new BinocularsLinks(links, data, on);
    }

    public List<Link> ticked() {
        return links.stream().filter(Link::on).toList();
    }
}
