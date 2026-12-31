package dev.modernarsenal.optics.bus;

import com.verr1.synaxis.foundation.input.ControlChairButton;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The text list of controls an optics module takes from its operator: of the control chair the axes
 * {@code lx ry rx ly}, buttons {@code b0..b31}, ranges like {@code b4-b9}, or {@code all} of these; and whole
 * controllers in the hands, {@code linked} (Create's) and {@code tweaked} (Tweaked Controllers').
 */
public final class ChairMask {

    public static final String ALL = "all";
    public static final String LINKED = "linked";
    public static final String TWEAKED = "tweaked";
    public static final List<String> AXES = List.of("lx", "ry", "rx", "ly");
    private static final List<String> CONTROLLERS = List.of(LINKED, TWEAKED);
    private static final int BUTTONS = ControlChairButton.values().length;

    /** The names in the text, in a fixed order; unknown words are dropped. */
    public static Set<String> parse(String text) {
        Set<String> found = new HashSet<>();
        for (String word : text.toLowerCase(Locale.ROOT).split("[\\s,;]+")) {
            int dash = word.indexOf('-');
            if (word.equals(ALL)) {
                found.addAll(chair());
            } else if (dash > 0) {
                int from = button(word.substring(0, dash));
                int to = button(word.substring(dash + 1));
                if (from >= 0 && to >= 0) {
                    for (int i = Math.min(from, to); i <= Math.max(from, to); i++) found.add("b" + i);
                }
            } else if (AXES.contains(word) || CONTROLLERS.contains(word) || button(word) >= 0) {
                found.add(word);
            }
        }
        Set<String> ordered = new LinkedHashSet<>();
        for (String name : chair()) if (found.contains(name)) ordered.add(name);
        for (String name : CONTROLLERS) if (found.contains(name)) ordered.add(name);
        return ordered;
    }

    /** Short text of the names, with runs of buttons as ranges; {@code all} when the whole chair is in. */
    public static String format(Set<String> names) {
        StringBuilder out = new StringBuilder(formatChair(names));
        for (String name : CONTROLLERS) if (names.contains(name)) out.append(' ').append(name);
        return out.toString().trim();
    }

    /** The same of the chair's controls alone. */
    public static String formatChair(Set<String> names) {
        if (names.containsAll(chair())) return ALL;
        StringBuilder out = new StringBuilder();
        for (String axis : AXES) if (names.contains(axis)) out.append(axis).append(' ');
        for (int i = 0; i < BUTTONS; i++) {
            if (!names.contains("b" + i)) continue;
            int end = i;
            while (end + 1 < BUTTONS && names.contains("b" + (end + 1))) end++;
            out.append('b').append(i);
            if (end > i) out.append("-b").append(end);
            out.append(' ');
            i = end;
        }
        return out.toString().trim();
    }

    /** Every control of the chair. */
    public static Set<String> chair() {
        Set<String> all = new LinkedHashSet<>(AXES);
        for (int i = 0; i < BUTTONS; i++) all.add("b" + i);
        return all;
    }

    private static int button(String word) {
        if (word.length() < 2 || word.charAt(0) != 'b') return -1;
        try {
            int i = Integer.parseInt(word.substring(1));
            return i >= 0 && i < BUTTONS ? i : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private ChairMask() {}
}
