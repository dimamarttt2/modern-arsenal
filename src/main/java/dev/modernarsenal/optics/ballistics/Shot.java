package dev.modernarsenal.optics.ballistics;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/**
 * A shot of the station's cannon, fired or loaded, in the block space of the body the optics module stands on:
 * the muzzle point, the barrel axis, the muzzle speed (blocks per tick), the charge it is fired with (-1 unknown),
 * and the projectile itself (type and saved data) to step its flight with. {@code round} is the letter of the round
 * on the sight's status line. {@code reach} is how far the muzzle stands out along the axis from the point the barrel
 * turns about (0 when unknown).
 */
public record Shot(Vec3 muzzle, Vec3 axis, double speed, float power, ResourceLocation type, CompoundTag data,
                   String round, double reach) {

    public Shot at(Vec3 muzzle, Vec3 axis) {
        return new Shot(muzzle, axis, speed, power, type, data, round, reach);
    }

    public Shot withSpeed(double speed) {
        return new Shot(muzzle, axis, speed, power, type, data, round, reach);
    }

    /** The letter of a round on the sight's status line, from its type id: Б piercing, К shaped charge, О the rest. */
    public static String roundOf(ResourceLocation type) {
        String path = type.getPath().toLowerCase(Locale.ROOT);
        for (String word : path.split("[_/]")) {
            if (word.startsWith("ap") || word.equals("sap") || word.equals("shot") || word.contains("pierc")) return "Б";
            if (word.equals("heat") || word.startsWith("cumul")) return "К";
        }
        return "О";
    }

    /** The same round with the same charge. */
    public boolean sameLoad(Shot other) {
        return other != null && type.equals(other.type) && power >= 0 && power == other.power;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        put(tag, "muzzle", muzzle);
        put(tag, "axis", axis);
        tag.putDouble("speed", speed);
        tag.putFloat("power", power);
        tag.putString("type", type.toString());
        tag.put("data", data);
        tag.putString("round", round);
        tag.putDouble("reach", reach);
        return tag;
    }

    public static Shot load(CompoundTag tag) {
        ResourceLocation type = ResourceLocation.tryParse(tag.getString("type"));
        if (type == null) return null;
        return new Shot(get(tag, "muzzle"), get(tag, "axis"), tag.getDouble("speed"),
                tag.contains("power") ? tag.getFloat("power") : -1, type, tag.getCompound("data"), tag.getString("round"),
                tag.getDouble("reach"));
    }

    private static void put(CompoundTag tag, String key, Vec3 v) {
        CompoundTag t = new CompoundTag();
        t.putDouble("x", v.x);
        t.putDouble("y", v.y);
        t.putDouble("z", v.z);
        tag.put(key, t);
    }

    private static Vec3 get(CompoundTag tag, String key) {
        CompoundTag t = tag.getCompound(key);
        return new Vec3(t.getDouble("x"), t.getDouble("y"), t.getDouble("z"));
    }
}
