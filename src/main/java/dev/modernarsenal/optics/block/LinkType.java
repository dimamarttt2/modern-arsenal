package dev.modernarsenal.optics.block;

/** What a block linked to a sight is for. {@code single} types hold one link, a new one replaces the old. */
public enum LinkType {
    MODULE(false),
    TURRET_BEARING(false),
    GUN_BEARING(false),
    RESISTOR_X(true),
    RESISTOR_Y(true),
    CANNON(false),
    MACHINE_GUN(false),
    LOADER(false),
    LASER_RECEIVER(false);

    private final boolean single;

    LinkType(boolean single) {
        this.single = single;
    }

    public boolean single() {
        return single;
    }

    public String translationKey() {
        return "optics.modernarsenal.link." + name().toLowerCase(java.util.Locale.ROOT);
    }

    public LinkType next() {
        LinkType[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    public LinkType previous() {
        LinkType[] all = values();
        return all[(ordinal() + all.length - 1) % all.length];
    }

    public static LinkType byName(String name) {
        for (LinkType type : values()) if (type.name().equals(name)) return type;
        return MODULE;
    }
}
