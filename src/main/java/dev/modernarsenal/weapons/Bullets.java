package dev.modernarsenal.weapons;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import dev.modernarsenal.optics.ballistics.Shot;
import org.jetbrains.annotations.Nullable;

import java.util.function.BiFunction;

/** Who spawns the bullets: the Create Big Cannons integration sets it; without CBC machine guns cannot fire. */
public final class Bullets {

    /**
     * What a bullet does to a block, by the block's armour toughness along its path (CBC's number; a copycat's comes
     * from its material and shape). Each hit counts as one tick of vanilla mining: up to {@code soft} as the right tool
     * of {@code softSpeed}, up to {@code limit} as the wrong tool of {@code hardSpeed} (a stone pickaxe on obsidian);
     * past the limit the round does nothing.
     */
    public record Breaking(float soft, float limit, float softSpeed, float hardSpeed) {
        public static final Breaking RIFLE = new Breaking(3, 12, 1, 4);
        public static final Codec<Breaking> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.FLOAT.fieldOf("soft").forGetter(Breaking::soft),
                Codec.FLOAT.fieldOf("limit").forGetter(Breaking::limit),
                Codec.FLOAT.fieldOf("soft_speed").forGetter(Breaking::softSpeed),
                Codec.FLOAT.fieldOf("hard_speed").forGetter(Breaking::hardSpeed)
        ).apply(i, Breaking::new));

        /** The share of a block of {@code toughness} one hit takes off, as vanilla mining does in one tick. */
        public float chip(float toughness) {
            if (toughness <= 0) return 1;
            return toughness <= soft ? softSpeed / toughness / 30 : hardSpeed / toughness / 100;
        }
    }

    public interface Shooter {
        /**
         * Spawns one bullet of {@code round} at {@code muzzle} flying with {@code velocity}; false if it cannot.
         * A {@code damage} above 0 replaces the round's own damage to entities. The bullet passes through the block
         * at {@code source}, the gun that fired it.
         */
        boolean fire(ServerLevel level, ResourceLocation round, Vec3 muzzle, Vec3 velocity, float damage,
                     Breaking breaking, @Nullable BlockPos source, boolean tracer, @Nullable Entity owner);
    }

    private static Shooter shooter;
    private static BiFunction<ServerLevel, ResourceLocation, Shot> probe = (level, round) -> null;

    public static void set(Shooter value) {
        shooter = value;
    }

    /** What a round flies as, for the fire control to step its flight: type and data of its projectile. */
    public static void setProbe(BiFunction<ServerLevel, ResourceLocation, Shot> value) {
        probe = value;
    }

    /** The round as a shot (projectile type and data, no muzzle or speed yet); null when it cannot be made. */
    public static @Nullable Shot probe(ServerLevel level, ResourceLocation round) {
        return probe.apply(level, round);
    }

    public static boolean fire(ServerLevel level, ResourceLocation round, Vec3 muzzle, Vec3 velocity, float damage,
                               Breaking breaking, @Nullable BlockPos source, boolean tracer, @Nullable Entity owner) {
        return shooter != null && shooter.fire(level, round, muzzle, velocity, damage, breaking, source, tracer, owner);
    }

    private Bullets() {}
}
