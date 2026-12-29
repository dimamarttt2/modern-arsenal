package dev.modernarsenal.compat.bnt;

/**
 * Bits'n'Tracks wheel settings set from the bus, one per {@code BntTuning} by its ordinal: the value BnT's own
 * {@code BntTuning.scale} returns instead of the wrench level, {@code NaN} where the wrench value stands. The ride
 * offset moves the wheel's rest point on its arm (blocks, up toward the hull): the hydropneumatic height.
 */
public interface TuningOverride {

    double[] modernarsenal$tunings();

    void modernarsenal$setTunings(double[] tunings);

    double modernarsenal$ride();

    void modernarsenal$setRide(double ride);
}
