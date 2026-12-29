package dev.modernarsenal.optics;

import dev.modernarsenal.optics.block.SightBlockEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;

import java.util.Locale;
import java.util.function.BiPredicate;

/** A mechanic of a channel switched on and off from the wheel in the sight. A new one is a line here and its name in the lang. */
public enum SightSystem {
    /** The turret turns onto whoever lases the vehicle. */
    AUTOALIGN(true, (sight, station) -> !sight.receivers(station).isEmpty());

    private final boolean onByDefault;
    private final BiPredicate<SightBlockEntity, SightBlockEntity.Station> fitted;

    SightSystem(boolean onByDefault, BiPredicate<SightBlockEntity, SightBlockEntity.Station> fitted) {
        this.onByDefault = onByDefault;
        this.fitted = fitted;
    }

    /** Whether it is on in a channel's {@code switched}: the bits of the systems moved off their defaults. */
    public boolean on(int switched) {
        return onByDefault ^ (switched >>> ordinal() & 1) != 0;
    }

    /** Whether the station has what the system needs. */
    public boolean fitted(SightBlockEntity sight, SightBlockEntity.Station station) {
        return fitted.test(sight, station);
    }

    private String key() {
        return "optics.modernarsenal.system." + name().toLowerCase(Locale.ROOT);
    }

    public Component label() {
        return Component.translatable(key());
    }

    /** What is missing when it is not {@link #fitted}. */
    public Component missing() {
        return Component.translatable(key() + ".missing");
    }
}
