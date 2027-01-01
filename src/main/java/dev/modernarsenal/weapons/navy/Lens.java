package dev.modernarsenal.weapons.navy;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.function.ToIntFunction;

/**
 * A channel's lens in the world; {@code sight} is {@link Terrain#DAY}, {@link Terrain#THERMAL} or both. {@code day} and
 * {@code heat} are the keys of its sights' looks, empty for the usual ones; {@code toned}: its day picture is not in true colours.
 */
public record Lens(Vec3 eye, Vec3 way, int sight, String day, String heat, boolean toned) {

    /** Half the sector a channel maps, degrees, and as a cosine: wider than its sight, as a survey camera's. */
    static final int HALF_SECTOR = 35;
    private static final double CONE = Math.cos(Math.toRadians(HALF_SECTOR));
    private static final double NEAR = 32;

    /** Whether warm things at a point show to this lens. */
    public boolean warms(double x, double z) {
        return (sight & Terrain.THERMAL) != 0 && sees(x, z);
    }

    boolean sees(double x, double z) {
        double dx = x - eye.x, dz = z - eye.z;
        // the ground under the vehicle is known whichever way the lens looks
        return dx * dx + dz * dz < NEAR * NEAR || faces(x, z);
    }

    private boolean faces(double x, double z) {
        return ahead(x, z) >= CONE;
    }

    /** The cosine of the angle from where it looks to a point. */
    private double ahead(double x, double z) {
        double dx = x - eye.x, dz = z - eye.z;
        return (dx * way.x + dz * way.z) / Math.sqrt((dx * dx + dz * dz) * (way.x * way.x + way.z * way.z) + 1e-9);
    }

    /**
     * Whose picture of a point is drawn, for one kind of sight; null for none. One that looks there goes before one that
     * only has it under its feet; then true colours before toned ones, a thermal imager before the thermal half of a dual
     * channel; then the first in the list.
     */
    static Lens best(List<Lens> lenses, int kind, double x, double z) {
        Lens best = null;
        for (Lens c : lenses) {
            if ((c.sight & kind) == 0 || !c.sees(x, z)) continue;
            if (best == null || c.faces(x, z) && !best.faces(x, z)
                    || c.faces(x, z) == best.faces(x, z) && (best.faces(x, z) ? c.rank(kind) > best.rank(kind) : c.ahead(x, z) > best.ahead(x, z))) best = c;
        }
        return best;
    }

    private int rank(int kind) {
        return (kind == Terrain.DAY ? !toned : sight == Terrain.THERMAL) ? 1 : 0;
    }

    /** Those that are channels: binoculars have no looks of their own. */
    public static List<Lens> channels(List<Lens> lenses) {
        return lenses.stream().filter(c -> !c.day.isEmpty() || !c.heat.isEmpty()).toList();
    }

    /** What tells that a palette or a channel was switched. */
    public static List<String> looks(List<Lens> lenses) {
        return lenses.stream().map(c -> c.sight + " " + c.day + " " + c.heat).toList();
    }

    /**
     * Gives a tile of the map the looks of the lenses that see it, so what a turning channel sweeps keeps its look once it
     * has passed. Whether anything changed.
     *
     * @param look the place of a look's key in the table the tile points at
     */
    public static boolean dress(long at, byte[] flags, byte[] day, byte[] heat, List<Lens> channels, ToIntFunction<String> look) {
        int half = Terrain.TILE / 2;
        boolean changed = false;
        // by chunks, four to a tile
        for (int part = 0; part < 4; part++) {
            int x = (ChunkPos.getX(at) * 2 + (part & 1)) * 16 + 8, z = (ChunkPos.getZ(at) * 2 + (part >> 1)) * 16 + 8;
            Lens byDay = best(channels, Terrain.DAY, x, z), byHeat = best(channels, Terrain.THERMAL, x, z);
            if (byDay == null && byHeat == null) continue;
            byte days = byDay == null ? 0 : (byte) look.applyAsInt(byDay.day), heats = byHeat == null ? 0 : (byte) look.applyAsInt(byHeat.heat);
            for (int dz = 0; dz < half; dz++) for (int dx = 0; dx < half; dx++) {
                int i = ((part >> 1) * half + dz) << Terrain.SIDE | (part & 1) * half + dx;
                // land mapped already is taken over whole, without waiting for the walk to read it again
                if (flags[i] == 0) continue;
                if (byDay != null && ((flags[i] & Terrain.DAY) == 0 || day[i] != days)) {
                    flags[i] |= Terrain.DAY;
                    day[i] = days;
                    changed = true;
                }
                if (byHeat != null && ((flags[i] & Terrain.THERMAL) == 0 || heat[i] != heats)) {
                    flags[i] |= Terrain.THERMAL;
                    heat[i] = heats;
                    changed = true;
                }
            }
        }
        return changed;
    }

    void write(FriendlyByteBuf buf) {
        buf.writeVec3(eye);
        buf.writeVec3(way);
        buf.writeByte(sight).writeUtf(day).writeUtf(heat).writeBoolean(toned);
    }

    static Lens read(FriendlyByteBuf buf) {
        return new Lens(buf.readVec3(), buf.readVec3(), buf.readByte(), buf.readUtf(), buf.readUtf(), buf.readBoolean());
    }
}
