package dev.modernarsenal.compat.computercraft.luacuit;

import com.verr1.synaxis.foundation.cimulink.core.component.EvalContext;
import com.verr1.synaxis.foundation.cimulink.game.endpoint.EndpointAddress;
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
import com.verr1.synaxis.shadow.org.luaj.vm2.lib.Bit32Lib;
import com.verr1.synaxis.shadow.org.luaj.vm2.lib.VarArgFunction;
import dev.modernarsenal.ModernArsenal;
import net.neoforged.neoforge.common.NeoForge;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;

/**
 * CC in Luacuit scripts: {@code peripheral} over the Luacuit cable, CC's {@code os}, {@code fs}, {@code term} and
 * {@code redstone}, and CC mode, where {@code main()} runs as a CC program (see {@code ccmode.lua}). In {@code loop()}
 * a peripheral call cannot wait, so it is queued and answered on the server thread: {@code p.method(...)} returns the
 * latest answer to the same call and asks again, {@code peripheral.send} makes one call and gives a ticket for
 * {@code peripheral.result}. In {@code main()} a call returns its own answer, as on a computer.
 */
public final class PeripheralExtension implements LuacuitExtension {

    private static final AtomicLong TICKETS = new AtomicLong();
    private static final String CC_MODE = "/data/modernarsenal/lua/ccmode.lua";

    /** The Lua tables, and the server ticks that answer the calls. */
    public static void register() {
        LuacuitExtensions.register(ModernArsenal.id("peripheral"), new PeripheralExtension());
        NeoForge.EVENT_BUS.addListener(PeripheralHosts::tick);
        NeoForge.EVENT_BUS.addListener(PeripheralHosts::stop);
    }

    @Override
    public void installRuntime(Globals globals, LuacuitRuntimeSessionRef ref) {
        CcMachine machine = new CcMachine(globals, () -> snapshot(ref));
        globals.set("bit32", bit32());
        machine.install();
        globals.set("peripheral", new PeripheralLib(ref, machine).table());
        try (InputStream in = PeripheralExtension.class.getResourceAsStream(CC_MODE)) {
            if (in == null) throw new IOException("missing " + CC_MODE);
            try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                globals.load(reader, "ccmode").call(machine.natives());
            }
        } catch (IOException e) {
            CcPeripherals.LOGGER.error("Cannot load the Luacuit CC mode", e);
        }
    }

    /** LuaJ's bit32, which registers itself in {@code package.loaded}: Luacuit has no {@code package}, so it gets its own. */
    private static LuaValue bit32() {
        LuaTable env = new LuaTable();
        LuaTable pkg = new LuaTable();
        pkg.set("loaded", new LuaTable());
        env.set("package", pkg);
        return new Bit32Lib().call(LuaValue.valueOf("bit32"), env);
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
        if (owner == null || !owner.present()) return PeripheralHost.Snapshot.EMPTY;
        EndpointAddress address = owner.address();
        return PeripheralHosts.capture(address.dimension(), address.pos());
    }

    @Override
    public void apply(LuacuitExtensionCommand command, EvalContext context) {
        CimulinkExecutionOwner owner = command.originOwner();
        if (owner == null || !owner.present() || !(command.value() instanceof PeripheralHost.Request request)) return;
        PeripheralHosts.submit(owner.address().dimension(), owner.address().pos(), request);
    }

    private PeripheralHost.Snapshot snapshot(LuacuitRuntimeSessionRef ref) {
        LuacuitRuntimeSession session = ref.current();
        return session != null && session.extensionData(this) instanceof PeripheralHost.Snapshot s
                ? s : PeripheralHost.Snapshot.EMPTY;
    }

    private static LuaValue fn(Function<Varargs, Varargs> body) {
        return new VarArgFunction() {
            @Override
            public Varargs invoke(Varargs args) {
                return body.apply(args);
            }
        };
    }

    /** The {@code peripheral} table of one Luacuit VM. */
    private final class PeripheralLib {

        private final LuacuitRuntimeSessionRef ref;
        private final CcMachine machine;
        private final Map<LuaValue, String> wrapped = Collections.synchronizedMap(new WeakHashMap<>());

        PeripheralLib(LuacuitRuntimeSessionRef ref, CcMachine machine) {
            this.ref = ref;
            this.machine = machine;
        }

        private PeripheralHost.Snapshot snapshot() {
            return PeripheralExtension.this.snapshot(ref);
        }

        private void queue(PeripheralHost.Request request) {
            LuacuitRuntimeSession session = ref.current();
            if (session == null) throw new LuaError("peripherals are only reachable from loop() or main()");
            // A session keeps one write per target, so each call is its own target; writes are applied in call order.
            session.writeExtension(PeripheralExtension.this, request, request);
        }

        /** In main(): the call's own answer. In loop(): the latest answer to the same call, asked again. */
        private Varargs call(String name, String method, Varargs args, int from) {
            if (machine.waitable()) {
                PeripheralHost host = snapshot().host();
                PeripheralHost.Target target = host == null ? null : host.target(name, method);
                if (target == null) throw new LuaError("No such peripheral or method: " + name + "." + method);
                return machine.call(target, args, from);
            }
            PeripheralHost.Request request = new PeripheralHost.Request(0, name, method, LuaValues.toJava(args, from));
            PeripheralHost.Result result = snapshot().polls().get(request.key());
            queue(request);
            if (result == null) return LuaValue.NONE;
            if (!result.ok()) throw new LuaError(result.error());
            return LuaValues.toLua(result.values(), machine::object);
        }

        private LuaValue wrap(String name, PeripheralHost.Info info) {
            LuaTable t = new LuaTable();
            for (String method : info.methods()) t.set(method, fn(args -> call(name, method, args, 1)));
            wrapped.put(t, name);
            return t;
        }

        /** A peripheral by name, or by a table {@code wrap} made. */
        private String name(LuaValue v) {
            return v.istable() ? wrapped.get(v) : v.checkjstring();
        }

        private PeripheralHost.Info info(Varargs args) {
            String name = name(args.arg1());
            return name == null ? null : snapshot().peripherals().get(name);
        }

        private static boolean is(PeripheralHost.Info info, String type) {
            return info.type().equals(type) || info.types().contains(type);
        }

        LuaTable table() {
            LuaTable lib = new LuaTable();
            lib.set("getNames", fn(args -> {
                LuaTable names = new LuaTable();
                int i = 1;
                for (String name : snapshot().peripherals().keySet()) names.set(i++, LuaValue.valueOf(name));
                return names;
            }));
            lib.set("isPresent", fn(args -> LuaValue.valueOf(info(args) != null)));
            lib.set("getName", fn(args -> {
                String name = wrapped.get(args.checktable(1));
                if (name == null) throw new LuaError("bad argument #1 (table is not a peripheral)");
                return LuaValue.valueOf(name);
            }));
            lib.set("getType", fn(args -> {
                PeripheralHost.Info info = info(args);
                if (info == null) return LuaValue.NIL;
                List<LuaValue> types = new ArrayList<>();
                types.add(LuaValue.valueOf(info.type()));
                info.types().forEach(t -> types.add(LuaValue.valueOf(t)));
                return LuaValue.varargsOf(types.toArray(new LuaValue[0]));
            }));
            lib.set("hasType", fn(args -> {
                PeripheralHost.Info info = info(args);
                return info == null ? LuaValue.NIL : LuaValue.valueOf(is(info, args.checkjstring(2)));
            }));
            lib.set("getMethods", fn(args -> {
                PeripheralHost.Info info = info(args);
                if (info == null) return LuaValue.NIL;
                LuaTable methods = new LuaTable();
                for (int i = 0; i < info.methods().size(); i++) methods.set(i + 1, LuaValue.valueOf(info.methods().get(i)));
                return methods;
            }));
            lib.set("wrap", fn(args -> {
                PeripheralHost.Info info = info(args);
                return info == null ? LuaValue.NIL : wrap(args.checkjstring(1), info);
            }));
            lib.set("find", fn(args -> {
                String type = args.checkjstring(1);
                LuaValue filter = args.arg(2);
                List<LuaValue> found = new ArrayList<>();
                for (Map.Entry<String, PeripheralHost.Info> e : snapshot().peripherals().entrySet()) {
                    if (!is(e.getValue(), type)) continue;
                    LuaValue p = wrap(e.getKey(), e.getValue());
                    if (filter.isnil() || filter.call(LuaValue.valueOf(e.getKey()), p).toboolean()) found.add(p);
                }
                return LuaValue.varargsOf(found.toArray(new LuaValue[0]));
            }));
            lib.set("call", fn(args -> call(name(args.arg1()), args.checkjstring(2), args, 3)));
            lib.set("send", fn(args -> {
                long ticket = TICKETS.incrementAndGet();
                queue(new PeripheralHost.Request(ticket, args.checkjstring(1), args.checkjstring(2), LuaValues.toJava(args, 3)));
                return LuaValue.valueOf((double) ticket);
            }));
            lib.set("result", fn(args -> {
                PeripheralHost.Result result = snapshot().tickets().get(args.checklong(1));
                if (result == null) return LuaValue.FALSE;
                if (!result.ok()) return LuaValue.varargsOf(LuaValue.TRUE, LuaValue.FALSE, LuaValue.valueOf(result.error()));
                return LuaValue.varargsOf(LuaValue.TRUE, LuaValue.TRUE, LuaValues.toLua(result.values(), machine::object));
            }));
            lib.set("events", fn(args -> {
                List<Object[]> events = snapshot().events();
                int max = args.optint(1, events.size());
                LuaTable out = new LuaTable();
                for (int i = 0; i < Math.min(max, events.size()); i++) {
                    Varargs values = LuaValues.toLua(events.get(i), machine::object);
                    LuaTable e = new LuaTable();
                    for (int j = 1; j <= values.narg(); j++) e.set(j, values.arg(j));
                    out.set(i + 1, e);
                }
                return out;
            }));
            return lib;
        }
    }
}
