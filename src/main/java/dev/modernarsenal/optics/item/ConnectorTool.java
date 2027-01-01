package dev.modernarsenal.optics.item;

import java.util.Locale;

/** What the connector is for right now; each job has its own picks, clicks and outlines. */
public enum ConnectorTool {
    /** Sights, their channels and what those drive. */
    OPTICS(0x7FCDE0),
    /** ATGM launchers joined into one. */
    ATGM(0xFFAA33),
    /** A weapon and a channel put on a mount. */
    MOUNT(0xFF6666),
    /** Stations, optics channels and guns without one put on a monitor. */
    RADAR(0x6BE0A0);

    public final int color;

    ConnectorTool(int color) {
        this.color = color;
    }

    ConnectorTool next() {
        return values()[(ordinal() + 1) % values().length];
    }

    public String translationKey() {
        return "optics.modernarsenal.connector.tool." + name().toLowerCase(Locale.ROOT);
    }

    static ConnectorTool byName(String name) {
        for (ConnectorTool tool : values()) if (tool.name().equals(name)) return tool;
        return OPTICS;
    }
}
