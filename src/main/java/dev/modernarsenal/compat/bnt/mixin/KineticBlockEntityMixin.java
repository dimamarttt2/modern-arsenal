package dev.modernarsenal.compat.bnt.mixin;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import dev.modernarsenal.compat.bnt.TuningOverride;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = KineticBlockEntity.class, remap = false)
public abstract class KineticBlockEntityMixin implements TuningOverride {

    @Unique
    private volatile double[] modernarsenal$tunings;

    @Override
    public double[] modernarsenal$tunings() {
        return modernarsenal$tunings;
    }

    @Override
    public void modernarsenal$setTunings(double[] tunings) {
        modernarsenal$tunings = tunings;
    }

    @Unique
    private volatile double modernarsenal$ride;

    @Override
    public double modernarsenal$ride() {
        return modernarsenal$ride;
    }

    @Override
    public void modernarsenal$setRide(double ride) {
        modernarsenal$ride = ride;
    }
}
