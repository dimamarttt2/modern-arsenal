package dev.modernarsenal.compat.offroad;

import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.function.Function;

/** Suspension Key values of a wheel mount: multipliers and the wheel's offset, blocks. Neutral without Tracks+. */
public record WheelTuning(double spring, double damping, double drive, double grip,
                          double lateral, double longitudinal, double height) {

    private static final WheelTuning NEUTRAL = new WheelTuning(1, 1, 1, 1, 0, 0, 0);
    private static Function<BlockEntity, WheelTuning> source = be -> NEUTRAL;

    public static void source(Function<BlockEntity, WheelTuning> tuning) {
        source = tuning;
    }

    static WheelTuning of(BlockEntity wheel) {
        return source.apply(wheel);
    }
}
