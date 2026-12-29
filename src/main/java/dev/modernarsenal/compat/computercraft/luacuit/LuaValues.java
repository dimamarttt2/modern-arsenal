package dev.modernarsenal.compat.computercraft.luacuit;

import com.verr1.synaxis.shadow.org.luaj.vm2.LuaError;
import com.verr1.synaxis.shadow.org.luaj.vm2.LuaString;
import com.verr1.synaxis.shadow.org.luaj.vm2.LuaTable;
import com.verr1.synaxis.shadow.org.luaj.vm2.LuaValue;
import com.verr1.synaxis.shadow.org.luaj.vm2.Varargs;

import java.nio.ByteBuffer;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

/** Values between Luacuit's LuaJ and the plain Java objects CC methods take and return. */
final class LuaValues {

    private static final int MAX_DEPTH = 16;
    /** Values in one call's arguments or results, tables counted with all they hold. */
    private static final int MAX_VALUES = 65536;

    static Object[] toJava(Varargs args, int from) {
        int[] budget = {MAX_VALUES};
        Object[] out = new Object[Math.max(0, args.narg() - from + 1)];
        for (int i = 0; i < out.length; i++) out[i] = toJava(args.arg(from + i), 0, budget, new IdentityHashMap<>());
        return out;
    }

    private static Object toJava(LuaValue v, int depth, int[] budget, IdentityHashMap<LuaValue, Boolean> seen) {
        if (--budget[0] < 0) throw new LuaError("value too large");
        return switch (v.type()) {
            case LuaValue.TBOOLEAN -> v.toboolean();
            case LuaValue.TNUMBER -> v.todouble();
            case LuaValue.TSTRING -> v.tojstring();
            case LuaValue.TTABLE -> {
                if (depth >= MAX_DEPTH || seen.put(v, Boolean.TRUE) != null) throw new LuaError("table too deep or recursive");
                Map<Object, Object> map = new LinkedHashMap<>();
                LuaValue k = LuaValue.NIL;
                while (true) {
                    Varargs next = v.next(k);
                    if ((k = next.arg1()).isnil()) break;
                    Object key = toJava(k, depth + 1, budget, seen);
                    Object value = toJava(next.arg(2), depth + 1, budget, seen);
                    if (key != null && value != null) map.put(key, value);
                }
                seen.remove(v);
                yield map;
            }
            case LuaValue.TNIL -> null;
            default -> throw new LuaError("cannot pass a " + v.typename() + " to a peripheral");
        };
    }

    /** CC's answer as Lua values; {@code objects} turns anything else (a file handle, say) into a Lua value. */
    static Varargs toLua(Object[] values, Function<Object, LuaValue> objects) {
        if (values == null || values.length == 0) return LuaValue.NONE;
        int[] budget = {MAX_VALUES};
        LuaValue[] out = new LuaValue[values.length];
        for (int i = 0; i < values.length; i++) out[i] = toLua(values[i], 0, budget, objects);
        return LuaValue.varargsOf(out);
    }

    private static LuaValue toLua(Object o, int depth, int[] budget, Function<Object, LuaValue> objects) {
        if (--budget[0] < 0 || depth > MAX_DEPTH) return LuaValue.NIL;
        if (o == null) return LuaValue.NIL;
        if (o instanceof Boolean b) return LuaValue.valueOf(b);
        if (o instanceof Integer || o instanceof Short || o instanceof Byte) return LuaValue.valueOf(((Number) o).intValue());
        if (o instanceof Number n) return LuaValue.valueOf(n.doubleValue());
        if (o instanceof String s) return LuaValue.valueOf(s);
        if (o instanceof byte[] bytes) return LuaString.valueOf(bytes);
        if (o instanceof ByteBuffer buf) {
            byte[] bytes = new byte[buf.remaining()];
            buf.duplicate().get(bytes);
            return LuaString.valueOf(bytes);
        }
        if (o instanceof Map<?, ?> map) {
            LuaTable t = new LuaTable();
            for (Map.Entry<?, ?> e : map.entrySet()) {
                LuaValue k = toLua(e.getKey(), depth + 1, budget, objects);
                if (!k.isnil()) t.set(k, toLua(e.getValue(), depth + 1, budget, objects));
            }
            return t;
        }
        if (o instanceof Collection<?> list) return array(list.toArray(), depth, budget, objects);
        if (o instanceof Object[] array) return array(array, depth, budget, objects);
        return objects.apply(o);
    }

    private static LuaTable array(Object[] items, int depth, int[] budget, Function<Object, LuaValue> objects) {
        LuaTable t = new LuaTable();
        for (int i = 0; i < items.length; i++) t.set(i + 1, toLua(items[i], depth + 1, budget, objects));
        return t;
    }

    /** The same arguments always give the same key: what a polled call is cached under. */
    static String key(Object[] args) {
        StringBuilder out = new StringBuilder();
        for (Object a : args) key(out.append(';'), a);
        return out.toString();
    }

    private static void key(StringBuilder out, Object o) {
        if (o instanceof Map<?, ?> map) {
            Map<String, Object> sorted = new TreeMap<>();
            map.forEach((k, v) -> {
                StringBuilder kb = new StringBuilder();
                key(kb, k);
                sorted.put(kb.toString(), v);
            });
            out.append('{');
            sorted.forEach((k, v) -> key(out.append(k).append('='), v));
            out.append('}');
        } else if (o instanceof String s) {
            out.append('"').append(s.replace("\"", "\\\"")).append('"');
        } else {
            out.append(o);
        }
    }

    private LuaValues() {}
}
