package dev.modernarsenal.optics.sight;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BinaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A number, text or condition of a sight file worked out every frame. Values are {@code Double} (NaN: missing),
 * {@code String} or {@code Boolean}. The same language as tools/sight/core.js, which the sight editor runs.
 */
@FunctionalInterface
interface Formula {

    Object run(Scope scope);

    /** Where a formula finds its values and the scales of the guns. */
    interface Scope {
        Object get(String name);

        SightData data();

        /** Element pixels an angle in radians takes. */
        double px(double angle);
    }

    default double number(Scope s) {
        return number(run(s));
    }

    default boolean truth(Scope s) {
        return truth(run(s));
    }

    static Formula constant(Object value) {
        return s -> value;
    }

    static double number(Object v) {
        return v instanceof Double d ? d : v instanceof Boolean b ? b ? 1 : 0 : Double.NaN;
    }

    static boolean truth(Object v) {
        return v instanceof Boolean b ? b : v instanceof String s ? !s.isEmpty() : !Double.isNaN((Double) v) && (Double) v != 0;
    }

    static boolean missing(Object v) {
        return v instanceof Double d && d.isNaN() || "".equals(v);
    }

    static double mod(double a, double b) {
        return a - Math.floor(a / b) * b;
    }

    static String print(Object v, String format) {
        if (v instanceof String s) return s;
        if (v instanceof Boolean b) return b ? "yes" : "no";
        double d = (Double) v;
        boolean plus = format.startsWith("+");
        String digits = plus ? format.substring(1) : format;
        int dot = digits.indexOf('.');
        int whole = dot < 0 ? digits.length() : dot, part = dot < 0 ? 0 : digits.length() - dot - 1;
        if (Double.isNaN(d) || Double.isInfinite(d)) return "-".repeat(Math.max(1, whole));
        if (format.isEmpty()) {
            double r = Math.round(d * 100) / 100.0;
            return r == Math.rint(r) ? String.valueOf((long) r) : String.valueOf(r);
        }
        double p = Math.pow(10, part), n = Math.floor(Math.abs(d) * p + 0.5) / p;
        String text = BigDecimal.valueOf(n).setScale(part, RoundingMode.HALF_UP).toPlainString();
        text = "0".repeat(Math.max(0, whole + (part > 0 ? part + 1 : 0) - text.length())) + text;
        return (d < 0 && n > 0 ? "-" : plus ? "+" : "") + text;
    }

    @FunctionalInterface
    interface Call {
        Object run(Scope s, Object[] a);
    }

    record Function(int arguments, Call call) {}

    private static Function of(int arguments, Call call) {
        return new Function(arguments, call);
    }

    private static double n(Object[] a, int i) {
        return number(a[i]);
    }

    Map<String, Function> FUNCTIONS = Map.ofEntries(
            Map.entry("or", of(2, (s, a) -> missing(a[0]) ? a[1] : a[0])),
            Map.entry("has", of(1, (s, a) -> !missing(a[0]))),
            Map.entry("if", of(3, (s, a) -> truth(a[0]) ? a[1] : a[2])),
            Map.entry("min", of(2, (s, a) -> Math.min(n(a, 0), n(a, 1)))),
            Map.entry("max", of(2, (s, a) -> Math.max(n(a, 0), n(a, 1)))),
            Map.entry("abs", of(1, (s, a) -> Math.abs(n(a, 0)))),
            Map.entry("floor", of(1, (s, a) -> Math.floor(n(a, 0)))),
            Map.entry("ceil", of(1, (s, a) -> Math.ceil(n(a, 0)))),
            Map.entry("round_to", of(2, (s, a) -> Math.floor(n(a, 0) / n(a, 1) + 0.5) * n(a, 1))),
            Map.entry("mod", of(2, (s, a) -> mod(n(a, 0), n(a, 1)))),
            Map.entry("wrap", of(1, (s, a) -> mod(n(a, 0) + 180, 360) - 180)),
            Map.entry("sqrt", of(1, (s, a) -> Math.sqrt(n(a, 0)))),
            Map.entry("sin", of(1, (s, a) -> Math.sin(Math.toRadians(n(a, 0))))),
            Map.entry("cos", of(1, (s, a) -> Math.cos(Math.toRadians(n(a, 0))))),
            Map.entry("tan", of(1, (s, a) -> Math.tan(Math.toRadians(n(a, 0))))),
            Map.entry("atan2", of(2, (s, a) -> Math.toDegrees(Math.atan2(n(a, 0), n(a, 1))))),
            Map.entry("sensor", of(1, (s, a) -> s.data().sensor(String.valueOf(a[0])))),
            Map.entry("drop", of(1, (s, a) -> s.px(s.data().gun().drop(n(a, 0))))),
            Map.entry("drop_of", of(2, (s, a) -> s.px(s.data().flight(String.valueOf(a[0])).drop(n(a, 1))))),
            Map.entry("side_of", of(2, (s, a) -> aside(s, s.data().flight(String.valueOf(a[0])), n(a, 1)))),
            Map.entry("side", of(1, (s, a) -> aside(s, s.data().gun(), n(a, 0)))),
            Map.entry("mg_drop", of(1, (s, a) -> s.px(s.data().mg().drop(n(a, 0))))),
            Map.entry("mg_side", of(1, (s, a) -> aside(s, s.data().mg(), n(a, 0)))),
            Map.entry("time", of(1, (s, a) -> s.data().gun().seconds(n(a, 0)))),
            Map.entry("lead", of(2, (s, a) -> s.px(Math.atan(n(a, 0) / 3.6 * s.data().gun().seconds(n(a, 1)) / n(a, 1))))),
            Map.entry("tall", of(2, (s, a) -> s.px(Math.atan(n(a, 0) / n(a, 1))))),
            Map.entry("mil", of(1, (s, a) -> s.px(n(a, 0) * Math.PI / 3000))),
            Map.entry("deg", of(1, (s, a) -> s.px(Math.toRadians(n(a, 0))))));

    /** The mount brings the barrel onto the cross at the set range: marks stand aside from there. */
    private static double aside(Scope s, SightData.Flight flight, double range) {
        if (range <= 0) return 0;
        return s.px(flight.side(range) - converged(s.data(), flight));
    }

    static double converged(SightData data, SightData.Flight flight) {
        // a view that follows the barrel sees the whole way the shell goes aside, nothing turns it onto the crosshair
        if (Boolean.TRUE.equals(data.values().get("along_bore"))) return 0;
        // the coaxial gun is carried by the laying of the main one
        if (flight == data.mg() && data.gun().sides().length > 0) flight = data.gun();
        double set = data.range() > 0 ? flight.side(data.range()) : 0;
        return Double.isNaN(set) ? 0 : set;
    }

    /** What the formulas of a file ask for. */
    record Uses(Set<String> names, Set<String> functions) {}

    static Formula parse(String source, Uses uses) {
        return new Parser(source, uses).parse();
    }

    final class Parser {

        private static final Pattern TOKEN = Pattern.compile("\\s*(?:(\\d+\\.?\\d*(?:[eE][-+]?\\d+)?|\\.\\d+)|([\\p{L}_][\\p{L}\\p{N}_]*)|'([^']*)'|\"([^\"]*)\"|(&&|\\|\\||==|!=|<>|<=|>=|[-+*/%<>=!?:(),]))");

        private record Token(char kind, String text) {}

        private final String source;
        private final Uses uses;
        private final List<Token> tokens = new ArrayList<>();
        private int at;

        private Parser(String source, Uses uses) {
            this.source = source;
            this.uses = uses;
        }

        private Formula parse() {
            Matcher m = TOKEN.matcher(source);
            int i = 0;
            while (i < source.length() && !source.substring(i).isBlank()) {
                if (!m.find(i) || m.start() != i) throw error("cannot read \"" + source.substring(i).strip() + "\"");
                i = m.end();
                tokens.add(m.group(1) != null ? new Token('n', m.group(1)) : m.group(2) != null ? new Token('i', m.group(2))
                        : m.group(3) != null ? new Token('s', m.group(3)) : m.group(4) != null ? new Token('s', m.group(4)) : new Token('o', m.group(5)));
            }
            Formula f = ternary();
            if (at < tokens.size()) throw error("\"" + tokens.get(at).text + "\" is out of place");
            return f;
        }

        private IllegalArgumentException error(String text) {
            return new IllegalArgumentException(text + " in \"" + source + "\"");
        }

        private String take(String... ops) {
            if (at >= tokens.size() || "ns".indexOf(tokens.get(at).kind) >= 0) return null;
            for (String op : ops) if (op.equals(tokens.get(at).text)) return tokens.get(at++).text;
            return null;
        }

        private void need(String op) {
            if (take(op) == null) throw error("\"" + op + "\" expected");
        }

        private Formula ternary() {
            Formula c = or();
            if (take("?") == null) return c;
            Formula a = ternary();
            need(":");
            Formula b = ternary();
            return s -> c.truth(s) ? a.run(s) : b.run(s);
        }

        private Formula or() {
            Formula a = and();
            while (take("||", "or") != null) {
                Formula l = a, r = and();
                a = s -> l.truth(s) | r.truth(s);
            }
            return a;
        }

        private Formula and() {
            Formula a = compare();
            while (take("&&", "and") != null) {
                Formula l = a, r = compare();
                a = s -> l.truth(s) & r.truth(s);
            }
            return a;
        }

        private Formula compare() {
            Formula a = sum();
            for (String op; (op = take("<", ">", "<=", ">=", "==", "=", "!=", "<>")) != null; ) {
                Formula l = a, r = sum();
                a = switch (op) {
                    case "<" -> s -> l.number(s) < r.number(s);
                    case ">" -> s -> l.number(s) > r.number(s);
                    case "<=" -> s -> l.number(s) <= r.number(s);
                    case ">=" -> s -> l.number(s) >= r.number(s);
                    case "==", "=" -> s -> same(l.run(s), r.run(s));
                    default -> s -> !same(l.run(s), r.run(s));
                };
            }
            return a;
        }

        private static boolean same(Object a, Object b) {
            return a instanceof String || b instanceof String ? print(a, "").equals(print(b, "")) : Formula.number(a) == Formula.number(b);
        }

        private Formula sum() {
            Formula a = product();
            for (String op; (op = take("+", "-")) != null; ) {
                Formula l = a, r = product();
                a = op.equals("-") ? s -> l.number(s) - r.number(s) : s -> {
                    Object x = l.run(s), y = r.run(s);
                    return x instanceof String || y instanceof String ? print(x, "") + print(y, "") : (Object) (Formula.number(x) + Formula.number(y));
                };
            }
            return a;
        }

        private Formula product() {
            Formula a = unary();
            for (String op; (op = take("*", "/", "%")) != null; ) {
                BinaryOperator<Double> f = switch (op) {
                    case "*" -> (x, y) -> x * y;
                    case "/" -> (x, y) -> x / y;
                    default -> Formula::mod;
                };
                Formula l = a, r = unary();
                a = s -> f.apply(l.number(s), r.number(s));
            }
            return a;
        }

        private Formula unary() {
            if (take("-") != null) {
                Formula a = unary();
                return s -> -a.number(s);
            }
            if (take("+") != null) return unary();
            if (take("!", "not") != null) {
                Formula a = unary();
                return s -> !a.truth(s);
            }
            return primary();
        }

        private Formula primary() {
            if (at >= tokens.size()) throw error("a value expected at the end");
            Token t = tokens.get(at++);
            if (t.kind == 'n') return constant(Double.valueOf(t.text));
            if (t.kind == 's') return constant(t.text);
            if (t.text.equals("(")) {
                Formula f = ternary();
                need(")");
                return f;
            }
            if (t.kind != 'i') throw error("\"" + t.text + "\" is out of place");
            if (t.text.equals("true") || t.text.equals("false")) return constant(t.text.equals("true"));
            if (take("(") == null) {
                uses.names.add(t.text);
                return s -> s.get(t.text);
            }
            List<Formula> given = new ArrayList<>();
            if (take(")") == null) {
                do given.add(ternary()); while (take(",") != null);
                need(")");
            }
            Function f = FUNCTIONS.get(t.text);
            if (f == null) throw error("no function \"" + t.text + "\"");
            if (f.arguments != given.size()) throw error(t.text + "() takes " + f.arguments + " value(s)");
            uses.functions.add(t.text);
            Formula[] args = given.toArray(Formula[]::new);
            return s -> {
                Object[] a = new Object[args.length];
                for (int i = 0; i < a.length; i++) a[i] = args[i].run(s);
                return f.call.run(s, a);
            };
        }
    }
}
