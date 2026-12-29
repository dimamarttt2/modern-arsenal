package dev.modernarsenal.core.era;

import org.joml.Vector3d;

/**
 * One reactive armour module by its physical make, not by country: Kontakt-1, Kontakt-5, Relikt or Nozh are only
 * different numbers here. A module is a box or a wedge (triangular profile) holding {@code columns × rows} cells; a hit
 * sets off only the cell it meets. Sizes are in millimetres, explosive in kilograms of TNT per cell, angles in degrees
 * from the module's normal.
 *
 * @param cover     steel over the cells, mm: what bites a kinetic round and what bullets and fragments must break
 * @param cutting   cells are linear cutting charges (Nozh) rather than flyer plates: they work near head-on too
 * @param fragile   a light container that nearby blasts tear off (Kontakt-1); a heavy module shrugs them off
 * @param threshold kinetic power (projectile mass × speed) that sets a cell off
 * @param layers    elements one behind another in each cell; a tandem's precursor spends the outer one only
 * @param power     how strong the module is for its size: 1 at one cell of the usual depth, growing in step with the
 *                  depth and slowly with the area
 * @param packs     elements one behind another that make up a layer this deep
 * @param chain     the least linear charges in a row in each cell (Nozh): hit, the whole cell goes off one charge after
 *                  another; 1 for a cell without them
 * @param tiers     the least leaning containers in each cell, as many as a round goes through even head-on (Duplet)
 * @param limit     the most of any round's penetration such a cell takes, whatever its size
 * @param tandemLimit the same for a tandem warhead
 * @param jets      charges or containers one above another in a cell: a larger one holds more of them, none stronger than
 *                  the usual; a smaller one the least number, each as much weaker
 * @param decks     rows of charges one behind another in a layer
 * @param jet       strength of one jet, 1 for the usual
 * @param heThreshold power of a high-explosive round's direct hit that sets a cell off
 */
public record EraSpec(float width, float height, float depth, Shape shape, int columns, int rows, float explosive,
                      int plates, float cover, boolean cutting, boolean fragile, float threshold, float heThreshold,
                      float bestAngle, int layers, float power, int packs, int chain, int tiers, float limit,
                      float tandemLimit, int jets, int decks, float jet) {

    public enum Shape { BOX, WEDGE }

    /** Thickness left at the thin edge of a wedge, as a share of its depth. */
    public static final float WEDGE_EDGE = 0.15F;

    /** Share of a cell a module may outgrow before it needs one more. */
    private static final float SLACK = 0.15F;
    /** How fast the area adds power: a module of four cells is a quarter stronger than one, of sixteen by half. */
    private static final double AREA = 0.15;
    /** How far a leaning container rises over its length. */
    public static final float LEAN = 0.42F;
    /** Strength of a usual linear charge and of a usual leaning container, in ordinary modules. */
    private static final double CHARGE = 1 / 3.0;
    private static final double CONTAINER = 0.6;
    /** Rows of charges to each side that reach a round flying straight in, and how many more per unit of its slant. */
    private static final double BESIDE = 1;
    private static final double SLANT = 1.5;
    private static final double MAX_SLANT = 2;

    /** Usual depths of a layer that still add power. */
    private static final float MAX_DEEP = 4;

    /**
     * This make stretched to a module of the given size (mm) with {@code layers}, divided into {@code columns × rows}
     * cells. {@code mean} is its mean depth as a share of the full one (below 1 for a sloped front), {@code area} the
     * cells of the usual size that it, with the modules joined to it, covers, {@code tile} its own cell's
     * area in them.
     */
    public EraSpec fit(float width, float height, float depth, float mean, int layers, int columns, int rows, double area,
                       double tile) {
        int least = Math.max(chain, tiers);
        if (least > 1) return filled(width, height, depth, mean, layers, columns, rows, least);
        // past four usual depths a layer, eight in all, the module only gets thicker; tiles under a quarter of the usual one are that much weaker
        float deep = Math.min(depth * mean / this.depth, MAX_DEEP * Math.min(layers, 2));
        double small = Math.min(1, 4 * tile);
        return new EraSpec(width, height, depth, mean < 1 ? Shape.WEDGE : Shape.BOX, columns, rows, explosive, plates, cover,
                cutting, fragile, threshold, heThreshold, bestAngle, layers, (float) (deep * Math.pow(area, AREA) * small),
                fitted(deep / layers, 1), chain, tiers, limit, tandemLimit, 1, 1, 1);
    }

    /** {@link #fit} for cells of jets; what they do to a round is up to its way through them, see {@link #met}. */
    private EraSpec filled(float width, float height, float depth, float mean, int layers, int columns, int rows, int least) {
        float usual = this.height / least;
        int jets = Math.max(least, fitted(height / rows, usual));
        float pitch = height / rows / jets;
        float deep = depth * mean / layers;
        int decks = tiers > 1 ? 1 : fitted(deep, this.depth);
        double jet = Math.min(1, pitch / usual) * Math.min(1, 4 * width / columns / this.width);
        if (tiers <= 1) jet *= Math.min(1, deep / decks / this.depth);
        double power = jet * layers * (tiers > 1 ? CONTAINER * Math.min(1 + LEAN * deep / pitch, deep / pitch) : CHARGE * chain * decks);
        return new EraSpec(width, height, depth, mean < 1 ? Shape.WEDGE : Shape.BOX, columns, rows, explosive, plates, cover,
                cutting, fragile, threshold, heThreshold, bestAngle, layers, (float) power, 1, chain, tiers, limit, tandemLimit,
                jets, decks, (float) jet);
    }

    /** The same with only {@code left} of its layers still there: a round meets them all, but sets off the outer one. */
    public EraSpec worn(int left) {
        return left >= layers ? this : times((double) left / layers);
    }

    private EraSpec times(double k) {
        return new EraSpec(width, height, depth, shape, columns, rows, explosive, plates, cover, cutting, fragile, threshold,
                heThreshold, bestAngle, layers, (float) (power * k), packs, chain, tiers, limit, tandemLimit, jets, decks, jet);
    }

    /**
     * Jets of the {@code layer}th layer (0 the outer one) that meet a round entering {@code cell} at {@code at} along the
     * unit {@code way}, both in the module's axes. A leaning container counts when the round crosses it. Linear charges
     * fire up out of the cell: those under the round's body do, more of them the more it slants across their rows. The
     * rest go off past it.
     */
    public double met(EraShape module, int cell, Vector3d at, Vector3d way, int layer) {
        double mm = height / (2 * module.half().y);
        double tall = height / rows, wide = width / columns, pitch = tall / jets;
        double x = (at.x + module.half().x) * mm - cell % columns * wide;
        double y = (at.y + module.half().y) * mm - cell / columns * tall;
        double front = module.front(at.x, at.y);
        double full = (front + module.half().z) * mm, thick = full / layers;
        boolean inwards = way.z < 0;
        double in = Math.clamp((inwards ? front - at.z : at.z + module.half().z) * mm, 0, full);
        double start = (inwards ? layer : layers - 1 - layer) * thick;
        double steep = Math.max(Math.abs(way.z), 1e-6);
        double from = Math.max(0, (start - in) / steep);
        double to = Math.min((start + thick - in) / steep, Math.min(leaves(x, way.x, wide), leaves(y, way.y, tall)));
        if (to <= from) return 0;
        if (tiers > 1) return Math.min(1 + (to - from) * Math.abs(way.y + LEAN * way.z) / pitch, (to - from) / pitch);
        double reach = pitch * (BESIDE + SLANT * Math.min(MAX_SLANT, Math.abs(way.y) / steep));
        double met = 0;
        for (int deck = 0; deck < decks; deck++) {
            if (in > start + (deck + 1) * thick / decks) continue;
            double t = Math.max(from, (start + deck * thick / decks - in) / steep);
            if (t > to) break;
            double middle = y + way.y * t;
            met += Math.max(0, Math.min(tall, middle + reach) - Math.max(0, middle - reach)) / pitch;
        }
        return met;
    }

    /** How far along its way a round {@code p} into a cell {@code size} across leaves it. */
    private static double leaves(double p, double way, double size) {
        if (Math.abs(way) < 1e-9) return Double.MAX_VALUE;
        return Math.max(0, (way > 0 ? size - p : -p) / way);
    }

    /** The most of a round of this kind the module takes. */
    public double most(Threat.Kind kind) {
        return kind == Threat.Kind.HEAT_TANDEM ? tandemLimit : limit;
    }

    /** What a cell of jets does to a round, before {@link #most}: the share taken away and the layers spent on it. */
    public record Cut(double taken, int spent) {}

    /**
     * A round goes through the {@code left} whole layers of a cell of jets one by one, until {@code broken} of it is left;
     * see {@link #met} for its way. A tandem's precursor spends the outer layer, or one container of the only one.
     */
    public Cut cut(EraShape module, int cell, Vector3d at, Vector3d way, int left, Threat.Kind kind, double incidence, double broken) {
        double[] met = new double[left];
        int crossed = 0;
        for (int i = 0; i < left; i++) {
            met[i] = met(module, cell, at, way, way.z < 0 ? layers - left + i : layers - 1 - i);
            if (met[i] > 0) crossed++;
        }
        boolean tandem = kind == Threat.Kind.HEAT_TANDEM;
        double keeps = 1;
        int spent = 0;
        for (int i = 0; i < left && keeps >= broken; i++) {
            if (met[i] <= 0) continue;
            spent++;
            if (tandem && spent == 1 && crossed > 1) continue;
            boolean pack = tandem && crossed == 1 && tiers > 1 && met[i] > 1;
            double jets = pack ? met[i] - 1 : met[i];
            EraSpec there = times(jets * jet * (tiers > 1 ? CONTAINER : CHARGE) / power);
            keeps *= 1 - switch (kind) {
                case HEAT -> there.heat(incidence, false);
                case HEAT_TANDEM -> there.heat(incidence, crossed == 1 && !pack);
                case ROD -> there.kinetic(incidence, true);
                case FULL_BORE -> there.kinetic(incidence, false);
                case HE, BULLET -> 0;
            };
        }
        return new Cut(1 - keeps, spent);
    }

    /** Tiles in {@code length}: as few as leave none longer than {@code tile}. */
    public static int tiles(float length, float tile) {
        return Math.max(1, (int) Math.ceil(length / tile - 1e-3F));
    }

    /** Cells of the usual length {@code cell} it takes to fill {@code length}. */
    public static int fitted(float length, float cell) {
        return Math.max(1, (int) Math.ceil(length / cell - SLACK));
    }

    public int cells() {
        return Math.max(1, columns) * Math.max(1, rows);
    }

    /** What the cover stands before the module is knocked out without going off, in power units. */
    public float coverStrength() {
        return (5 + cover * 3) * power / layers;
    }

    /** Explosive of a layer of one cell, kg of TNT. */
    public float charge() {
        return explosive * packs;
    }

    /** A share taken by a module of the usual size, as this one's power makes it: it nears the whole, never reaches it. */
    private double grown(double share) {
        return 1 - Math.pow(1 - share, power);
    }

    /** Hit head-on (0°) a flyer plate barely crosses a jet; it works best obliquely, near {@link #bestAngle}. */
    public double angleFactor(double incidence) {
        // leaning containers are met obliquely whatever way the module faces
        if (tiers > 1) return 1;
        double best = Math.toRadians(Math.max(5, bestAngle));
        double ramp = Math.min(1, Math.sin(Math.min(incidence, best)) / Math.sin(best));
        double floor = cutting ? 0.6 : 0.15;
        return floor + (1 - floor) * ramp;
    }

    /** Share of a shaped-charge jet's penetration taken away; a tandem's main charge passes a single-plate cell. */
    public double heat(double incidence, boolean tandem) {
        double base = Math.min(0.85, 0.35 + 0.9 * explosive) * (plates >= 2 || cutting ? 1.2 : 1);
        double e = Math.min(0.9, base) * angleFactor(incidence);
        if (tandem) e *= plates >= 2 || cutting || cover >= 10 ? 0.6 : 0;
        return grown(e);
    }

    /** Share of a kinetic round's penetration taken away: a heavy cover, counter-moving plates or cutting charges. */
    public double kinetic(double incidence, boolean rod) {
        double e = cover / 80.0 * (plates >= 2 ? 1.5 : 1);
        // the jets cut a thin rod across; a full-bore shot they only gouge
        e = cutting && rod ? Math.min(0.8, e + 0.65) : Math.min(0.6, e + (cutting ? 0.25 : 0));
        e *= angleFactor(incidence);
        return grown(rod ? e : e * 0.6);
    }

    /** Whether a hit sets a cell off. Bullets and fragments never do: they wear the cover instead. */
    public boolean triggers(Threat threat) {
        return switch (threat.kind()) {
            case HEAT, HEAT_TANDEM -> true;
            case ROD, FULL_BORE -> threat.power() >= threshold;
            case HE -> threat.power() >= heThreshold;
            case BULLET -> false;
        };
    }

    /** The share of penetration a triggering hit loses. */
    public double reduction(Threat threat, double incidence) {
        return switch (threat.kind()) {
            case HEAT -> heat(incidence, false);
            case HEAT_TANDEM -> heat(incidence, true);
            case ROD -> kinetic(incidence, true);
            case FULL_BORE -> kinetic(incidence, false);
            case HE, BULLET -> 0;
        };
    }
}
