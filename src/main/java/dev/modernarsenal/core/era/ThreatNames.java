package dev.modernarsenal.core.era;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * What a round is to reactive armour, read from the names mods give it: class names ({@code APFSDSShotProjectile}),
 * entity and block ids ({@code heat_shell}), and the glued names of MCreator mods ({@code Antitankmissile1tanshe}),
 * which only distinctive pieces of words can tell.
 */
public final class ThreatNames {

    /** Splits {@code APFSDSShot_projectile2} into APFSDS, Shot, projectile. */
    private static final Pattern WORD = Pattern.compile("[^A-Za-z]+|(?<=[A-Z])(?=[A-Z][a-z])|(?<=[a-z])(?=[A-Z])");

    private record Rule(Threat.Kind kind, Set<String> words, List<String> pieces) {}

    /** Checked in order: the first that matches decides. */
    private static final List<Rule> RULES = List.of(
            new Rule(Threat.Kind.HEAT_TANDEM, Set.of("TANDEM"), List.of("tandem")),
            new Rule(Threat.Kind.HEAT, Set.of("HEAT", "ATGM", "AGM", "RPG", "HELLFIRE", "JAVELIN", "KORNET"),
                    List.of("antitank", "headattack", "laserguided", "opticalguided", "hellfire", "shapedcharge")),
            new Rule(Threat.Kind.ROD, Set.of("APFSDS", "APDS", "APDSFS", "HVAP", "SABOT", "DART"), List.of("apfsds", "sabot")),
            new Rule(Threat.Kind.BULLET, Set.of("BULLET", "MACHINE", "ARROW", "PELLET", "FRAGMENT"),
                    List.of("bullet", "pellet", "fragment")),
            new Rule(Threat.Kind.FULL_BORE, Set.of("AP", "APHE", "APBC", "APC", "APCR", "SAP", "SOLID", "SHOT"),
                    List.of("armorpiercing", "armourpiercing")),
            new Rule(Threat.Kind.HE, Set.of("HE", "HEF", "HESH", "HEAP", "SHRAPNEL", "SMOKE", "MORTAR", "FLUID", "GRAPESHOT",
                    "FLAK", "TORPEDO", "BOMB", "MISSILE", "ROCKET", "GRENADE", "NUKE", "WARHEAD"),
                    List.of("missile", "rocket", "torpedo", "grenade", "bomb", "mortar", "explos", "nuclear", "shrapnel",
                            "jdam", "fireball", "warhead")),
            new Rule(Threat.Kind.FULL_BORE, Set.of("AUTOCANNON", "CANNON", "SHELL"), List.of("autocannon")));

    /** The kind the names point to; null when none of them says. */
    public static Threat.Kind kind(String... names) {
        Set<String> words = new HashSet<>();
        StringBuilder glued = new StringBuilder();
        for (String name : names) {
            if (name == null) continue;
            for (String word : WORD.split(name)) {
                if (!word.isEmpty()) words.add(word.toUpperCase(Locale.ROOT));
            }
            glued.append(name.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "")).append(' ');
        }
        String all = glued.toString();
        for (Rule rule : RULES) {
            if (words.stream().anyMatch(rule.words::contains) || rule.pieces.stream().anyMatch(all::contains)) return rule.kind;
        }
        return null;
    }

    private ThreatNames() {}
}
