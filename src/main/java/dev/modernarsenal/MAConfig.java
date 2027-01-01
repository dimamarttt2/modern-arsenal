package dev.modernarsenal;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;

public final class MAConfig {

    // STARTUP: loaded as soon as it is registered, so the constructor can already read it.
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> DISABLED_INTEGRATIONS;
    public static final ModConfigSpec.BooleanValue OPTICS_ENABLED;
    public static final ModConfigSpec.BooleanValue WEAPONS_ENABLED;

    // SERVER: these values tune the two independent optics drive loops for a world/server.
    public static final ModConfigSpec SERVER_SPEC;
    public static final ModConfigSpec.BooleanValue OPTICS_KEEP_LINKS;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> OPTICS_CUSTOM_SIGHTS;
    public static final ModConfigSpec.DoubleValue OPTICS_JOINT_GAIN_P;
    public static final ModConfigSpec.DoubleValue OPTICS_JOINT_GAIN_D;
    public static final ModConfigSpec.DoubleValue OPTICS_GUN_JOINT_GAIN_P;
    public static final ModConfigSpec.DoubleValue OPTICS_GUN_JOINT_GAIN_D;
    public static final ModConfigSpec.BooleanValue OPTICS_DEBUG_LOGGING;
    public static final ModConfigSpec.IntValue OPTICS_DEBUG_INTERVAL_TICKS;
    public static final ModConfigSpec.IntValue SHELL_LOAD_AHEAD_TICKS;
    public static final ModConfigSpec.BooleanValue REALISTIC_ARMOR;
    public static final ModConfigSpec.BooleanValue SOLID_PARTS;
    public static final ModConfigSpec.BooleanValue RADAR_ENABLED;
    public static final ModConfigSpec.DoubleValue RADAR_SEARCH_RANGE;
    public static final ModConfigSpec.DoubleValue RADAR_TRACK_RANGE;
    public static final ModConfigSpec.DoubleValue MAP_RANGE;
    public static final ModConfigSpec.BooleanValue POWER_ENABLED;
    public static final ModConfigSpec.DoubleValue POWER_CONSUMPTION;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        DISABLED_INTEGRATIONS = builder
                .comment("Integrations to skip even when their mod is installed, by mod id (e.g. \"synaxis\").")
                .defineListAllowEmpty("disabledIntegrations", List.of(), () -> "", o -> o instanceof String);
        builder.push("modules");
        OPTICS_ENABLED = builder.comment("Optics: sights, optics modules, gaze-driven aiming.")
                .define("optics", true);
        WEAPONS_ENABLED = builder.comment("Weapons: machine guns, belt boxes.")
                .define("weapons", true);
        builder.pop();
        SPEC = builder.build();

        ModConfigSpec.Builder server = new ModConfigSpec.Builder();
        server.push("optics");
        OPTICS_KEEP_LINKS = server
                .comment("Sight links survive a removed or replaced block: a link is dropped only if its place is empty when someone enters the sight. Off = dropped as soon as the block is gone.")
                .define("keepLinks", true);
        OPTICS_CUSTOM_SIGHTS = server
                .comment("Sights offered in every channel's sight list, as \"Name=link\": an https address of a sight's JSON, pack zip or War Thunder .blk that every player's game downloads. |day or |thermal picks a sight of a pack.")
                .defineListAllowEmpty("customSights", List.of(), () -> "", o -> o instanceof String s && s.indexOf('=') > 0);
        OPTICS_JOINT_GAIN_P = server
                .comment("Joint Gain P of the turret bearing. The bearings run as joint servos in angle mode; a stiff joint rocks the hull.")
                .defineInRange("jointGainP", 120.0, 1.0, 2000.0);
        OPTICS_JOINT_GAIN_D = server
                .comment("Joint Gain D of the turret bearing. D / P is the lag the target is led by.")
                .defineInRange("jointGainD", 20.0, 0.0, 500.0);
        OPTICS_GUN_JOINT_GAIN_P = server
                .comment("Joint Gain P of the gun (elevation) bearing: stiff, so recoil does not knock the barrel off the aim.")
                .defineInRange("gunJointGainP", 120.0, 1.0, 2000.0);
        OPTICS_GUN_JOINT_GAIN_D = server
                .comment("Joint Gain D of the gun (elevation) bearing.")
                .defineInRange("gunJointGainD", 20.0, 0.0, 500.0);
        OPTICS_DEBUG_LOGGING = server
                .comment("Write detailed OPTICS_TRACE diagnostics to the server log. Enable while testing aiming.")
                .define("debugLogging", false);
        OPTICS_DEBUG_INTERVAL_TICKS = server
                .comment("Diagnostic snapshot interval in server ticks (20 ticks = 1 second).")
                .defineInRange("debugIntervalTicks", 10, 1, 200);
        server.pop();
        server.push("ballistics");
        SHELL_LOAD_AHEAD_TICKS = server
                .comment("Chunks a flying shell will cross in this many ticks are loaded ahead of it (existing chunks only, through Ritchie's Projectile Lib and its limits). 0 = off.")
                .defineInRange("shellLoadAheadTicks", 10, 0, 40);
        server.pop();
        server.push("armor");
        REALISTIC_ARMOR = server
                .comment("Realistic armor: a penetrated armor block is damaged and weakened instead of removed. Off = CBC behaviour.")
                .define("realisticArmor", true);
        server.pop();
        server.push("physics");
        SOLID_PARTS = server
                .comment("Channels, tubes and machine guns are solid where they are drawn, for players and for Sable bodies. Off = nothing collides with them.")
                .define("solidParts", true);
        server.pop();
        server.push("radar");
        RADAR_ENABLED = server
                .comment("Radars work. Off = none can be switched on, for events where they are banned.")
                .define("enabled", true);
        RADAR_SEARCH_RANGE = server
                .comment("How far a search radar sees a large vehicle, blocks. Small ones are seen from closer, receivers hear the radar from twice as far.")
                .defineInRange("searchRange", 8000.0, 100.0, 30000.0);
        RADAR_TRACK_RANGE = server
                .comment("The same for a tracking radar.")
                .defineInRange("trackRange", 5000.0, 100.0, 30000.0);
        server.pop();
        server.push("monitor");
        MAP_RANGE = server
                .comment("How far the optics channels of a monitor draw the land on its map, blocks. Chunks that are not loaded are drawn as last saved.")
                .defineInRange("mapReach", 2000.0, 32.0, 4000.0);
        server.pop();
        server.push("power");
        POWER_ENABLED = server
                .comment("Radars and sonars need electric energy (FE) from a generator, a wire or a cable. Off = they work without it.")
                .define("enabled", true);
        POWER_CONSUMPTION = server
                .comment("Multiplies what they take. At 1: search radar 80 FE/t, tracking radar 120 FE/t, both only while radiating, sonar 2 FE/t and 2000 FE a ping.")
                .defineInRange("consumption", 1.0, 0.1, 4.0);
        server.pop();
        SERVER_SPEC = server.build();
    }

    public static boolean moduleEnabled(String id) {
        return switch (id) {
            case "optics" -> OPTICS_ENABLED.get();
            case "weapons" -> WEAPONS_ENABLED.get();
            default -> true;
        };
    }

    private MAConfig() {}
}
