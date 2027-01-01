package dev.modernarsenal.optics.sight;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A block of War Thunder's text settings: {@code name:type = value} and {@code name { ... }}. Lenient as the players'
 * files need it: what cannot be read is left out.
 */
final class Blk {

    record Param(String name, String value) {}

    /** {@code #RRGGBB} and the alpha, 0 to 255. */
    record Color(String hex, int alpha) {}

    private static final int MAX_DEPTH = 16, MAX_ENTRIES = 3_000_000;
    /** A comment, a text (some editors leave typographic quotes) or anything else, so that // in a text stays. */
    private static final Pattern COMMENTS = Pattern.compile("//[^\\n]*|/\\*.*?\\*/|\"[^\"\\n]*\"", Pattern.DOTALL);
    private static final Pattern ENTRY = Pattern.compile(
            "\"?([\\p{L}_][\\p{L}\\p{N}_]*)\"?\\s*(?:\\{|:\\s*\\w+\\s*=[ \\t]*(\"[^\"\\n]*\"|[^;\\n{}]*))|(})");

    final String name;
    final List<Param> params = new ArrayList<>();
    final List<Blk> blocks = new ArrayList<>();

    private Blk(String name) {
        this.name = name;
    }

    static Blk parse(String text) {
        String plain = COMMENTS.matcher(text.replace('\r', '\n').replace('“', '"').replace('”', '"'))
                .replaceAll(m -> m.group().startsWith("\"") ? Matcher.quoteReplacement(m.group()) : " ");
        Blk root = new Blk("");
        List<Blk> open = new ArrayList<>(List.of(root));
        Matcher m = ENTRY.matcher(plain);
        for (int entries = 0; m.find(); entries++) {
            if (entries > MAX_ENTRIES) throw new IllegalArgumentException("the file is too large");
            if (m.group(3) != null) {
                if (open.size() > 1) open.removeLast();
            } else if (m.group(2) != null) {
                open.getLast().params.add(new Param(m.group(1), m.group(2).replace("\"", "").strip()));
            } else {
                if (open.size() > MAX_DEPTH) throw new IllegalArgumentException("blocks go too deep");
                Blk block = new Blk(m.group(1));
                open.getLast().blocks.add(block);
                open.add(block);
            }
        }
        return root;
    }

    boolean has(String param) {
        return text(param, null) != null;
    }

    /** The first one counts when a name is repeated. */
    String text(String param, String usual) {
        for (Param p : params) if (p.name.equals(param)) return p.value;
        return usual;
    }

    boolean flag(String param, boolean usual) {
        String v = text(param, null);
        return v == null ? usual : List.of("yes", "true", "on", "1").contains(v.toLowerCase(java.util.Locale.ROOT));
    }

    double number(String param, double usual) {
        double[] v = numbers(text(param, ""));
        return v.length == 0 ? usual : v[0];
    }

    /** At least as many numbers as the usual ones, or the usual ones. */
    double[] numbers(String param, double... usual) {
        double[] v = numbers(text(param, ""));
        return v.length < usual.length ? usual : v;
    }

    static double[] numbers(String value) {
        String[] parts = value.strip().split("[,\\s]+");
        double[] out = new double[parts.length];
        try {
            for (int i = 0; i < out.length; i++) {
                out[i] = Double.parseDouble(parts[i]);
                if (!(Math.abs(out[i]) < 1e6)) return new double[0];
            }
        } catch (NumberFormatException e) {
            return new double[0];
        }
        return out;
    }

    /** The blocks of this name, from every block named {@code in} when that is given. */
    List<Blk> all(String in, String name) {
        List<Blk> out = new ArrayList<>();
        for (Blk b : blocks) if (b.name.equals(in)) for (Blk c : b.blocks) if (c.name.equals(name)) out.add(c);
        return out;
    }
}
