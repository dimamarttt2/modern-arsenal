package dev.modernarsenal.optics.fcs;

import com.verr1.synaxis.foundation.cimulink.core.component.EvalContext;
import com.verr1.synaxis.foundation.cimulink.game.lua.api.runtime.LuacuitRuntimeSession;
import com.verr1.synaxis.foundation.cimulink.game.lua.api.runtime.LuacuitRuntimeSessionRef;
import com.verr1.synaxis.foundation.cimulink.game.lua.extension.LuacuitExtension;
import com.verr1.synaxis.foundation.cimulink.game.lua.extension.LuacuitExtensionContext;
import com.verr1.synaxis.foundation.cimulink.game.lua.extension.LuacuitExtensionCommand;
import com.verr1.synaxis.foundation.cimulink.game.lua.extension.LuacuitExtensions;
import com.verr1.synaxis.foundation.cimulink.game.runtime.CimulinkExecutionOwner;
import com.verr1.synaxis.shadow.org.luaj.vm2.Globals;
import com.verr1.synaxis.shadow.org.luaj.vm2.LuaError;
import com.verr1.synaxis.shadow.org.luaj.vm2.LuaTable;
import com.verr1.synaxis.shadow.org.luaj.vm2.LuaValue;
import com.verr1.synaxis.shadow.org.luaj.vm2.Varargs;
import com.verr1.synaxis.shadow.org.luaj.vm2.lib.VarArgFunction;
import dev.modernarsenal.ModernArsenal;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * {@code fcs} in Luacuit scripts: the sight's own steps, one function each, so a script can be the sight. Devices are
 * Synaxis device names of the Luacuit's vehicle; a weapon is a cannon mount or machine gun name, or
 * {@code "<channel>#<n>"}, the n-th weapon of an optics channel. Vectors are world tables {x, y, z}. Each call returns
 * what the server worked out on the last tick for the same function and devices, and asks again with these
 * arguments: nil until the first answer. See docs/OPTICS.md, «fcs».
 */
public final class FcsLua implements LuacuitExtension {

    public static void register() {
        LuacuitExtensions.register(ModernArsenal.id("fcs"), new FcsLua());
    }

    @Override
    public void installRuntime(Globals globals, LuacuitRuntimeSessionRef ref) {
        LuaTable lib = new LuaTable();
        lib.set("range", fn(a -> call(ref, "range", "range|" + a.optjstring(3, ""), vec(a, 1), vec(a, 2))));
        lib.set("lens", fn(a -> call(ref, "lens", "lens|" + a.checkjstring(1), a.checkjstring(1))));
        lib.set("weapons", fn(a -> call(ref, "weapons", "weapons|" + a.checkjstring(1), a.checkjstring(1))));
        lib.set("axis", fn(a -> call(ref, "axis", "axis|" + a.checkjstring(1), a.checkjstring(1))));
        lib.set("targets", fn(a -> call(ref, "targets", "targets|" + a.checkjstring(1), a.checkjstring(1),
                a.optdouble(2, 180), a.optdouble(3, 1000))));
        lib.set("lock", fn(a -> call(ref, "lock", "lock|" + a.checkjstring(1), a.checkjstring(1), vec(a, 2))));
        lib.set("point", fn(a -> call(ref, "point", "point|" + a.checkjstring(1), a.checkjstring(1))));
        lib.set("locked", fn(a -> call(ref, "locked", "locked|" + a.checkjstring(1), a.checkjstring(1))));
        lib.set("unlock", fn(a -> call(ref, "unlock", "unlock|" + a.checkjstring(1), a.checkjstring(1))));
        lib.set("launched", fn(a -> call(ref, "launched", "launched")));
        lib.set("steer", fn(a -> call(ref, "steer", "steer|" + a.checkjstring(1), a.checkjstring(1),
                a.arg(2).isnil() ? null : vec(a, 2), a.optdouble(3, 250))));
        lib.set("solve", fn(a -> call(ref, "solve", "solve|" + a.checkjstring(1) + "|" + a.optjstring(3, ""),
                a.checkjstring(1), vec(a, 2))));
        lib.set("impact", fn(a -> call(ref, "impact", "impact|" + a.checkjstring(1), a.checkjstring(1))));
        lib.set("ready", fn(a -> call(ref, "ready", "ready|" + a.checkjstring(1), a.checkjstring(1), vec(a, 2),
                a.optdouble(3, Fcs.READY_DEGREES))));
        lib.set("lay", fn(a -> call(ref, "lay", "lay|" + a.checkjstring(1), a.checkjstring(1), a.checkjstring(2), vec(a, 3))));
        lib.set("release", fn(a -> call(ref, "release", "release|" + a.checkjstring(1), a.checkjstring(1))));
        lib.set("loader", fn(a -> call(ref, "loader", "loader|" + a.checkjstring(1), a.checkjstring(1))));
        lib.set("move", fn(a -> move(ref, a, place(a, 2), place(a, 3), 4)));
        lib.set("take", fn(a -> move(ref, a, place(a, 2), null, 3)));
        lib.set("put", fn(a -> move(ref, a, null, place(a, 2), 3)));
        lib.set("free", fn(a -> move(ref, a, null, null, 2)));
        lib.set("load", fn(a -> order(ref, a, a.checkjstring(2))));
        lib.set("loadOne", fn(a -> order(ref, a, Fcs.SINGLE + a.checkjstring(2))));
        lib.set("hold", fn(a -> order(ref, a, a.optboolean(2, true) ? "hold" : "go")));
        lib.set("auto", fn(a -> order(ref, a, "auto")));
        globals.set("fcs", lib);
    }

    /** Synaxis 1.9.0's form of {@code capture}. */
    public Object capture(LuacuitExtensionContext context) {
        return capture((EvalContext) null, context.owner());
    }

    /** Synaxis 1.9.0's form of {@code apply}. */
    public void apply(LuacuitExtensionCommand command, LuacuitExtensionContext context) {
        apply(command, (EvalContext) null);
    }

    @Override
    public Object capture(EvalContext context, CimulinkExecutionOwner owner) {
        if (owner == null || !owner.present()) return Map.of();
        return Fcs.answers(GlobalPos.of(owner.address().dimension(), owner.address().pos()));
    }

    @Override
    public void apply(LuacuitExtensionCommand command, EvalContext context) {
        CimulinkExecutionOwner owner = command.originOwner();
        if (owner != null && owner.present() && command.value() instanceof FcsRequest request) Fcs.submit(owner, request);
    }

    private Varargs call(LuacuitRuntimeSessionRef ref, String fn, String key, Object... args) {
        LuacuitRuntimeSession session = ref.current();
        if (session == null) throw new LuaError("fcs is only reachable from loop()");
        session.writeExtension(this, key, new FcsRequest(fn, key, args));
        Object[] answer = session.extensionData(this) instanceof Map<?, ?> answers ? (Object[]) answers.get(key) : null;
        if (answer == null) return LuaValue.NIL;
        LuaValue[] out = new LuaValue[answer.length];
        for (int i = 0; i < answer.length; i++) out[i] = toLua(answer[i]);
        return LuaValue.varargsOf(out);
    }

    /** An errand of a loading arm; {@code rest} is where its item and count stand among the arguments. */
    private Varargs move(LuacuitRuntimeSessionRef ref, Varargs a, Object from, Object to, int rest) {
        return call(ref, "move", "move|" + a.checkjstring(1), a.checkjstring(1), from, to, a.optjstring(rest, ""), a.optdouble(rest + 1, 64));
    }

    /** A place: a vector, or a device name. */
    private static Object place(Varargs a, int i) {
        return a.arg(i).isstring() ? a.checkjstring(i) : vec(a, i);
    }

    /** An order to a loading arm; the latest one in a tick stands. */
    private Varargs order(LuacuitRuntimeSessionRef ref, Varargs a, String order) {
        return call(ref, "load", "load|" + a.checkjstring(1), a.checkjstring(1), order, a.arg(3).isnumber() ? a.todouble(3) : -1.0);
    }

    private static LuaValue toLua(Object v) {
        return switch (v) {
            case null -> LuaValue.NIL;
            case Vec3 p -> {
                LuaTable t = new LuaTable();
                t.set("x", p.x);
                t.set("y", p.y);
                t.set("z", p.z);
                yield t;
            }
            case Double d -> LuaValue.valueOf(d);
            case Boolean b -> LuaValue.valueOf(b);
            case String s -> LuaValue.valueOf(s);
            case Map<?, ?> map -> {
                LuaTable t = new LuaTable();
                map.forEach((key, value) -> t.set(key.toString(), toLua(value)));
                yield t;
            }
            case List<?> list -> {
                LuaTable t = new LuaTable();
                for (int i = 0; i < list.size(); i++) t.set(i + 1, toLua(list.get(i)));
                yield t;
            }
            default -> LuaValue.valueOf(v.toString());
        };
    }

    /** A vector argument: a table or userdata with x, y, z, or a list of three numbers. */
    private static Vec3 vec(Varargs args, int i) {
        LuaValue v = args.arg(i);
        if (v.isnil()) throw new LuaError("bad argument #" + i + " (vector expected, got nil)");
        LuaValue x = v.get("x");
        return x.isnil() ? new Vec3(v.get(1).checkdouble(), v.get(2).checkdouble(), v.get(3).checkdouble())
                : new Vec3(x.checkdouble(), v.get("y").checkdouble(), v.get("z").checkdouble());
    }

    private static LuaValue fn(Function<Varargs, Varargs> body) {
        return new VarArgFunction() {
            @Override
            public Varargs invoke(Varargs args) {
                return body.apply(args);
            }
        };
    }
}
