package dev.modernarsenal.weapons;

/**
 * How a weapon station is put together, set on the block: the look only, except that a tall column raises the gun.
 *
 * @param mirrored the day camera on the right and the ammunition on the left, instead of the other way round
 */
public record Fittings(boolean mirrored, boolean shield, boolean bigBox, boolean tall) {

    public static final Fittings DEFAULT = new Fittings(false, true, true, false);

    /** How much higher the gun stands on the tall column, model pixels. */
    public static final float RISE = 9.6F;

    /** Whether a model part marked with this fitting is on; an unmarked part always is. */
    public boolean has(String part) {
        return switch (part) {
            case "" -> true;
            case "shield" -> shield;
            case "big_box" -> bigBox;
            case "small_box" -> !bigBox;
            case "tall" -> tall;
            case "low" -> !tall;
            default -> throw new IllegalArgumentException("no fitting " + part);
        };
    }

    public int bits() {
        return (mirrored ? 1 : 0) | (shield ? 2 : 0) | (bigBox ? 4 : 0) | (tall ? 8 : 0);
    }

    public static Fittings of(int bits) {
        return new Fittings((bits & 1) != 0, (bits & 2) != 0, (bits & 4) != 0, (bits & 8) != 0);
    }
}
