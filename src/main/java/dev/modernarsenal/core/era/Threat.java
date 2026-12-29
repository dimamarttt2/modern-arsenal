package dev.modernarsenal.core.era;

/** What hits an element: its class and power (mass times speed, in the projectile mod's own units). */
public record Threat(Kind kind, double power) {

    public enum Kind {
        /** A long-rod penetrator (APFSDS). */
        ROD,
        /** A full-calibre armour-piercing round. */
        FULL_BORE,
        HEAT,
        /** A shaped charge with a precursor that sets reactive armour off first. */
        HEAT_TANDEM,
        /** High explosive, shrapnel, smoke: blast and fragments, no penetrator. */
        HE,
        BULLET
    }
}
