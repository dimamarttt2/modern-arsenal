package dev.modernarsenal.optics.client;

/**
 * Made-up flights of the usual rounds and of a machine gun, for a menu's picture of a sight: nothing is loaded there,
 * and the scales drawn from a flight would be missing. A value per hundred blocks, angles in radians, times in ticks.
 */
final class SampleFlight {

    /** AP, HE, HEAT and the machine gun: the fall per block of range. */
    static final float[] AP = fall(40, 1.1e-5, 0), HE = fall(40, 3.2e-5, 0), HEAT = fall(40, 2.3e-5, 0);
    static final float[] MG = fall(20, 1.5e-5, 2000);
    static final float[] SIDES = new float[40];
    static final float[] TICKS = ticks(15);

    private static float[] fall(int hundreds, double perBlock, double curve) {
        float[] out = new float[hundreds];
        for (int i = 0; i < hundreds; i++) {
            double range = (i + 1) * 100;
            out[i] = (float) (perBlock * range * (curve > 0 ? 1 + range / curve : 1));
        }
        return out;
    }

    private static float[] ticks(double speed) {
        float[] out = new float[40];
        for (int i = 0; i < out.length; i++) out[i] = (float) ((i + 1) * 100 / speed);
        return out;
    }

    static float[] gun(String kind) {
        return kind.equals("О") ? HE : kind.equals("К") ? HEAT : AP;
    }

    private SampleFlight() {}
}
