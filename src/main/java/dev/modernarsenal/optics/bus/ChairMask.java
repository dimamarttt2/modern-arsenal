package dev.modernarsenal.optics.bus;

import com.verr1.synaxis.foundation.input.ControlChairButton;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * The text list of chair controls an optics module takes from the operator's control chair: axes
 * {@code lx ry rx ly}, buttons {@code b0..b31}, ranges like {@code b4-b9}, or {@code all}.
 */
public final class ChairMask {

    public static final String ALL = "all";
    private static final String[] AXES = {"lx", "ry", "rx", "ly"};
    private static final int BUTTONS = ControlChairButton.values().length;

    /** The names in the text, in a fixed order; unknown words are dropped. */
    public static Set<String> parse(String text) {
        Set<String> found = new java.util.HashSet<>();
        for (String word : text.toLowerCase(java.util.Locale.ROOT).split("[\\s,;]+")) {
            if (word.isEmpty()) continue;
            if (word.equals(ALL)) return all();
            int dash = word.indexOf('-');
            if (dash > 0) {
                int from = button(word.substring(0, dash));
                int to = button(word.substring(dash + 1));
                if (from >= 0 && to >= 0) {
                    for (int i = Math.min(from, to); i <= Math.max(from, to); i++) found.add("b" + i);
                }
            } else if (isAxis(word) || button(word) >= 0) {
                found.add(word);
            }
        }
        Set<String> ordered = new LinkedHashSet<>();
        for (String name : all()) if (found.contains(name)) ordered.add(name);
        return ordered;
    }

    /** Short text of the names, with runs of buttons as ranges; {@code all} when everything is in. */
    public static String format(Set<String> names) {
        if (names.equals(all())) return ALL;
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

    private static Set<String> all() {
        Set<String> all = new LinkedHashSet<>(java.util.List.of(AXES));
        for (int i = 0; i < BUTTONS; i++) all.add("b" + i);
        return all;
    }

    private static boolean isAxis(String word) {
        for (String axis : AXES) if (axis.equals(word)) return true;
        return false;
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
