package dev.modernarsenal.compat.bnt;

import dev.qwxon.bitsntracks.content.suspension.BntSuspension.Arm;

import java.lang.reflect.Constructor;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;

/** Copies BnT's arm with another ride. By record component: 3.2.0 added one, so its constructor differs by version. */
public final class ArmRide {

    private static final RecordComponent[] PARTS = Arm.class.getRecordComponents();
    private static final Constructor<Arm> CREATE;

    static {
        try {
            CREATE = Arm.class.getDeclaredConstructor(
                    Arrays.stream(PARTS).map(RecordComponent::getType).toArray(Class[]::new));
        } catch (NoSuchMethodException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    public static Arm with(Arm arm, double ride) {
        try {
            Object[] values = new Object[PARTS.length];
            for (int i = 0; i < PARTS.length; i++)
                values[i] = PARTS[i].getName().equals("ride") ? ride : PARTS[i].getAccessor().invoke(arm);
            return CREATE.newInstance(values);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Can't copy a Bits'n'Tracks suspension arm", e);
        }
    }

    private ArmRide() {}
}
