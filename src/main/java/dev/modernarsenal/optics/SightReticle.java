package dev.modernarsenal.optics;

import dev.modernarsenal.MAConfig;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity.Crew;
import net.minecraft.network.chat.Component;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * The sights a module can draw. What each looks like (magnifications, lines, readouts) is client data in
 * {@code assets/modernarsenal/sights/<id>.json}; the server only needs the list, kept in the order of the Russian
 * names (day before thermal). Modules save the id.
 */
public enum SightReticle {
    ARIETE_DAY,
    ARIETE_THERMAL,
    ABRAMS_DAY,
    ABRAMS_THERMAL,
    ABRAMS_X,
    STRYKER_M2,
    VT4_THERMAL,
    ZTZ96_DAY,
    ZTZ96_THERMAL,
    ZTZ99_DAY,
    ZTZ99_THERMAL,
    AL_KHALID_THERMAL,
    /** A sight file shipped in the jar, drawn like a linked one. */
    LECLERC_DAY("leclerc.sight.zip|day"),
    LECLERC_THERMAL("leclerc.sight.zip|thermal"),
    DERIVATSIYA_DAY("2s38.json"),
    LEOPARD_DAY,
    LEOPARD_THERMAL,
    LEOPARD2A7_DAY,
    LEOPARD2A7_THERMAL,
    LEOPARD2A8,
    MERKAVA4_DAY,
    MERKAVA4_THERMAL,
    KATLANIT_DAY,
    KATLANIT_THERMAL,
    RCWS30,
    CHEVRON_DAY,
    CHEVRON_THERMAL,
    ARMATA,
    ARMATA_COMMANDER,
    T80BV_DAY,
    T64BV_THERMAL,
    T72_DAY,
    B3M_COMMANDER_DAY,
    B3M_COMMANDER_THERMAL,
    SOSNA_U_DAY,
    SOSNA_U_THERMAL,
    T72M2_THERMAL,
    AGAVA2,
    T84_THERMAL,
    CHALLENGER_DAY,
    CHALLENGER_THERMAL,
    /** The sight a channel names by a link, or one of the server config's. */
    CUSTOM;

    private final String file;

    /** Whether its picture is a television camera's, as the sight's file says too; the monitor's map is painted so. */
    public boolean television() {
        return this == ARMATA || this == ARMATA_COMMANDER || this == MERKAVA4_DAY;
    }

    SightReticle() {
        this(null);
    }

    SightReticle(String file) {
        this.file = file;
    }

    /** The link of the sight file that draws it, null for the other built-in ones and the custom one. */
    public String file() {
        return file == null ? null : "builtin:" + file;
    }

    /** Drawn from a sight file. */
    public boolean linked() {
        return this == CUSTOM || file != null;
    }

    /** A sight of the server config. */
    public record Linked(String name, String link) {}

    public static List<Linked> server() {
        if (!MAConfig.SERVER_SPEC.isLoaded()) return List.of();
        return MAConfig.OPTICS_CUSTOM_SIGHTS.get().stream()
                .map(s -> s.split("=", 2))
                .map(p -> new Linked(p[0].strip(), p[1].strip()))
                .toList();
    }

    /**
     * A sight without a laying computer, as the T-72's TPD-K1: the gun stays parallel to the line of sight, the
     * ranged mark drops by the angle of sight and the gunner lays it on the target; the scales are drawn from the
     * flight of what is loaded.
     */
    public boolean manualElevation() {
        return this == T72_DAY;
    }

    /** A sight with range scales drawn from the flights of what is loaded: the TPD-K1's, the 1G42's, the T-64BV thermal's, the T-72B3M commander's. */
    public boolean rangeScales() {
        return this == T72_DAY || this == T80BV_DAY || this == T64BV_THERMAL || this == B3M_COMMANDER_DAY || linked();
    }

    /** Whose sight it is in the real vehicle: the commander's panoramas, the weapon stations', else the gunner's. */
    public Crew crew() {
        return switch (this) {
            case ARMATA_COMMANDER, B3M_COMMANDER_DAY, B3M_COMMANDER_THERMAL, CHEVRON_DAY, CHEVRON_THERMAL -> Crew.COMMANDER;
            case STRYKER_M2, RCWS30, KATLANIT_DAY, KATLANIT_THERMAL -> Crew.STATION;
            default -> Crew.GUNNER;
        };
    }

    /**
     * The sights in the order a module of this crew place lists them: a commander's or a station's own first, then
     * the other of the two, then the gunners'; a gunner's module keeps the plain order.
     */
    public static List<SightReticle> listedFor(Crew crew) {
        if (crew == Crew.GUNNER) return List.of(values());
        return Arrays.stream(values())
                .sorted(Comparator.comparingInt(r -> r.crew() == crew ? 0 : r.crew() == Crew.GUNNER ? 2 : 1))
                .toList();
    }

    public String id() {
        return name().toLowerCase();
    }

    public static SightReticle byId(String id) {
        for (SightReticle r : values()) if (r.id().equals(id)) return r;
        return SOSNA_U_THERMAL;
    }

    public static SightReticle of(int index) {
        return values()[Math.floorMod(index, values().length)];
    }

    public Component label() {
        return Component.translatable("optics.modernarsenal.reticle." + id());
    }
}
