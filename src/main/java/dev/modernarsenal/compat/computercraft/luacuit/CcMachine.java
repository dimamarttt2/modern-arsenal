package dev.modernarsenal.compat.computercraft.luacuit;

import com.verr1.synaxis.shadow.org.luaj.vm2.Globals;
import com.verr1.synaxis.shadow.org.luaj.vm2.LuaError;
import com.verr1.synaxis.shadow.org.luaj.vm2.LuaTable;
import com.verr1.synaxis.shadow.org.luaj.vm2.LuaValue;
import com.verr1.synaxis.shadow.org.luaj.vm2.Varargs;
import com.verr1.synaxis.shadow.org.luaj.vm2.lib.VarArgFunction;
import dan200.computercraft.api.ComputerCraftAPI;
import dan200.computercraft.api.filesystem.Mount;
import dan200.computercraft.api.filesystem.WritableMount;
import dan200.computercraft.api.lua.ILuaAPI;
import dan200.computercraft.api.lua.ILuaContext;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaTask;
import dan200.computercraft.api.lua.MethodResult;
import dan200.computercraft.api.lua.ObjectArguments;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.api.peripheral.WorkMonitor;
import dan200.computercraft.core.apis.FSAPI;
import dan200.computercraft.core.apis.IAPIEnvironment;
import dan200.computercraft.core.apis.OSAPI;
import dan200.computercraft.core.apis.RedstoneAPI;
import dan200.computercraft.core.apis.TermAPI;
import dan200.computercraft.core.asm.LuaMethodSupplier;
import dan200.computercraft.core.computer.ComputerEnvironment;
import dan200.computercraft.core.computer.ComputerSide;
import dan200.computercraft.core.computer.GlobalEnvironment;
import dan200.computercraft.core.filesystem.FileSystem;
import dan200.computercraft.core.filesystem.FileSystemException;
import dan200.computercraft.core.methods.LuaMethod;
import dan200.computercraft.core.methods.MethodSupplier;
import dan200.computercraft.core.metrics.MetricsObserver;
import dan200.computercraft.core.redstone.RedstoneAccess;
import dan200.computercraft.core.terminal.Terminal;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The computer behind a Luacuit: CC's own {@code os}, {@code fs}, {@code term} and {@code redstone} APIs on an
 * environment of ours, with the Luacuit's timers and events. One per Luacuit VM, bound to its block on the first step.
 * Calls run on the script's thread, as on a computer's; a call that waits for an event yields the running coroutine.
 */
final class CcMachine implements IAPIEnvironment, ComputerEnvironment, RedstoneAccess {

    enum Status { RUNNING, SHUTDOWN, REBOOT }

    private static final MethodSupplier<LuaMethod> LUA_METHODS = LuaMethodSupplier.create(List.of());
    private static final long DISK = 1_000_000;
    private static final int MAX_EVENTS = 256;
    private static final int MAX_CATCH_UP = 20;

    private final Globals globals;
    private final Supplier<PeripheralHost.Snapshot> snapshots;
    private final Terminal terminal = new Terminal(51, 19, true);
    private final OSAPI os;
    private final List<ILuaAPI> apis;
    private final Queue<Object[]> events = new ConcurrentLinkedQueue<>();
    private final Map<Integer, Long> timers = new ConcurrentHashMap<>();
    private final AtomicInteger timerIds = new AtomicInteger();
    private final ILuaContext context = new Context();

    private PeripheralHost host;
    private FileSystem fileSystem;
    private PeripheralHost.Snapshot synced;
    private volatile long now;
    private volatile long dayTime;
    private volatile String label;
    private volatile Status status = Status.RUNNING;
    private boolean startFailed;

    CcMachine(Globals globals, Supplier<PeripheralHost.Snapshot> snapshots) {
        this.globals = globals;
        this.snapshots = snapshots;
        this.os = new OSAPI(this);
        this.apis = List.of(os, new FSAPI(this), new TermAPI(this), new RedstoneAPI(this));
    }

    /** Puts {@code os}, {@code fs}, {@code term}, {@code rs} and {@code redstone} into the script's globals. */
    void install() {
        for (ILuaAPI api : apis) {
            LuaValue table = object(api);
            for (String name : api.getNames()) globals.set(name, table);
        }
    }

    /** The Lua side of the CC-mode loop: events since the last step, the program's status, and {@code load}. */
    LuaTable natives() {
        LuaTable natives = new LuaTable();
        natives.set("ready", fn(args -> {
            sync();
            return LuaValue.valueOf(host != null);
        }));
        natives.set("pump", fn(args -> pump()));
        natives.set("status", fn(args -> LuaValue.valueOf(takeStatus().name().toLowerCase())));
        natives.set("compile", fn(args -> compile(args.checkjstring(1), args.checkjstring(2), args.arg(3))));
        natives.set("host", LuaValue.valueOf(getGlobalEnvironment().getHostString()));
        natives.set("log", fn(args -> {
            CcPeripherals.LOGGER.debug("[luacuit {}] {}", host == null ? "?" : host.pos().toShortString(), args.tojstring(1));
            return LuaValue.NONE;
        }));
        return natives;
    }

    /** Whether the running Lua code is a coroutine, so a call may wait for its answer. */
    boolean waitable() {
        return globals.running != null && !globals.running.isMainThread();
    }

    Varargs call(PeripheralHost.Target target, Varargs args, int from) {
        sync();
        try {
            return finish(target.method().apply(target.peripheral(), context, target.access(),
                    new ObjectArguments(LuaValues.toJava(args, from))));
        } catch (LuaException e) {
            throw new LuaError(e.getMessage());
        } catch (LuaError e) {
            throw e;
        } catch (RuntimeException e) {
            CcPeripherals.LOGGER.warn("CC call from a Luacuit failed", e);
            throw new LuaError("Java exception: " + e);
        }
    }

    /** Anything with CC Lua methods (a file handle, say) as a table of functions; anything else as a placeholder. */
    LuaValue object(Object target) {
        Map<String, LuaMethod> methods = LUA_METHODS.getSelfMethods(target);
        if (methods.isEmpty()) return LuaValue.valueOf("<object>");
        LuaTable t = new LuaTable();
        methods.forEach((name, method) -> t.set(name, fn(args -> invoke(target, method, args))));
        return t;
    }

    private Varargs invoke(Object target, LuaMethod method, Varargs args) {
        sync();
        try {
            return finish(method.apply(target, context, new ObjectArguments(LuaValues.toJava(args, 1))));
        } catch (LuaException e) {
            throw new LuaError(e.getMessage());
        } catch (LuaError e) {
            throw e;
        } catch (RuntimeException e) {
            CcPeripherals.LOGGER.warn("CC call from a Luacuit failed", e);
            throw new LuaError("Java exception: " + e);
        }
    }

    /** Runs a yielding result on, as a computer does: the coroutine yields the event filter and resumes with the event. */
    private Varargs finish(MethodResult result) throws LuaException {
        while (result.getCallback() != null) {
            if (!waitable()) throw new LuaError("this call waits for an event: call it from main() (CC mode)");
            Varargs event = globals.yield(LuaValues.toLua(result.getResult(), this::object));
            result = result.getCallback().resume(LuaValues.toJava(event, 1));
        }
        return LuaValues.toLua(result.getResult(), this::object);
    }

    /** Takes in the step's snapshot once: its events, the clock, and the timers that are due. */
    synchronized void sync() {
        PeripheralHost.Snapshot s = snapshots.get();
        if (s == synced || s.host() == null) return;
        if (host == null) {
            start(s);
            if (host == null) return;
        }
        synced = s;
        s.events().forEach(this::queue);
        dayTime = s.dayTime();
        for (long i = 0, ticks = Math.min(s.gameTime() - now, MAX_CATCH_UP); i < ticks; i++) os.update();
        now = s.gameTime();
        timers.entrySet().removeIf(t -> {
            if (t.getValue() > now) return false;
            queue(new Object[]{TIMER_EVENT, t.getKey()});
            return true;
        });
    }

    /** Mounts the disk and starts the APIs; the machine counts as started only once that went through. */
    private void start(PeripheralHost.Snapshot s) {
        PeripheralHost h = s.host();
        MinecraftServer server = h.level().getServer();
        String folder = "luacuit/" + h.level().dimension().location().toString().replace(':', '_').replace('/', '_')
                + "_" + h.pos().getX() + "_" + h.pos().getY() + "_" + h.pos().getZ();
        try {
            FileSystem fs = new FileSystem("hdd", ComputerCraftAPI.createSaveDirMount(server, folder, DISK));
            Mount rom = ComputerCraftAPI.createResourceMount(server, "computercraft", "lua/rom");
            if (rom != null) fs.mount("rom", "rom", rom);
            fileSystem = fs;
            now = s.gameTime();
            dayTime = s.dayTime();
            host = h;
            apis.forEach(ILuaAPI::startup);
        } catch (FileSystemException | RuntimeException e) {
            host = null;
            fileSystem = null;
            if (!startFailed) CcPeripherals.LOGGER.error("The Luacuit at {} cannot start its CC machine", h.pos(), e);
            startFailed = true;
        }
    }

    private LuaTable pump() {
        sync();
        LuaTable out = new LuaTable();
        Object[] e;
        for (int i = 1; i <= MAX_EVENTS && (e = events.poll()) != null; i++) {
            Varargs values = LuaValues.toLua(e, this::object);
            LuaTable event = new LuaTable();
            for (int j = 1; j <= values.narg(); j++) event.set(j, values.arg(j));
            event.set("n", values.narg());
            out.set(i, event);
        }
        return out;
    }

    private void queue(Object[] event) {
        events.add(event);
        while (events.size() > MAX_EVENTS) events.poll();
    }

    private Status takeStatus() {
        Status s = status;
        status = Status.RUNNING;
        return s;
    }

    /** {@code load} for text chunks only, in the given environment or the script's globals. */
    private LuaValue compile(String source, String name, LuaValue env) {
        if (source.startsWith("\033")) throw new LuaError("attempt to load a binary chunk");
        return globals.load(source, name, env.istable() ? (LuaTable) env : globals);
    }

    private static LuaValue fn(Function<Varargs, Varargs> body) {
        return new VarArgFunction() {
            @Override
            public Varargs invoke(Varargs args) {
                return body.apply(args);
            }
        };
    }

    // IAPIEnvironment

    @Override
    public int getComputerID() {
        return host == null ? 0 : host.pos().hashCode() & 0x7fffffff;
    }

    @Override
    public ComputerEnvironment getComputerEnvironment() {
        return this;
    }

    @Override
    public GlobalEnvironment getGlobalEnvironment() {
        return GLOBAL;
    }

    @Override
    public WorkMonitor getMainThreadMonitor() {
        return PeripheralHost.MONITOR;
    }

    @Override
    public Terminal getTerminal() {
        return terminal;
    }

    @Override
    public FileSystem getFileSystem() {
        return fileSystem;
    }

    @Override
    public void shutdown() {
        status = Status.SHUTDOWN;
    }

    @Override
    public void reboot() {
        status = Status.REBOOT;
    }

    @Override
    public void queueEvent(String event, Object... arguments) {
        Object[] e = new Object[1 + arguments.length];
        e[0] = event;
        System.arraycopy(arguments, 0, e, 1, arguments.length);
        queue(e);
    }

    @Override
    public void setPeripheralChangeListener(IPeripheralChangeListener listener) {}

    @Override
    public IPeripheral getPeripheral(ComputerSide side) {
        return null;
    }

    @Override
    public String getLabel() {
        return label;
    }

    @Override
    public void setLabel(String label) {
        this.label = label;
    }

    @Override
    public int startTimer(long ticks) {
        int id = timerIds.incrementAndGet();
        timers.put(id, now + Math.max(1, ticks));
        return id;
    }

    @Override
    public void cancelTimer(int id) {
        timers.remove(id);
    }

    @Override
    public MetricsObserver metrics() {
        return MetricsObserver.discard();
    }

    // ComputerEnvironment: the world's clock as a computer reads it

    @Override
    public int getDay() {
        return (int) ((dayTime + 6000) / 24000) + 1;
    }

    @Override
    public double getTimeOfDay() {
        return ((dayTime + 6000) % 24000) / 1000.0;
    }

    @Override
    public MetricsObserver getMetrics() {
        return MetricsObserver.discard();
    }

    @Override
    public WritableMount createRootMount() {
        return null;
    }

    // RedstoneAccess: a Luacuit has no redstone sides

    @Override
    public void setOutput(ComputerSide side, int output) {}

    @Override
    public int getOutput(ComputerSide side) {
        return 0;
    }

    @Override
    public int getInput(ComputerSide side) {
        return 0;
    }

    @Override
    public void setBundledOutput(ComputerSide side, int output) {}

    @Override
    public int getBundledOutput(ComputerSide side) {
        return 0;
    }

    @Override
    public int getBundledInput(ComputerSide side) {
        return 0;
    }

    /** Main-thread tasks of a call go to the next server tick; the answer comes back as a {@code task_complete} event. */
    private final class Context implements ILuaContext {
        @Override
        public long issueMainThreadTask(LuaTask task) throws LuaException {
            PeripheralHost h = host;
            if (h == null) throw new LuaException("Luacuit is not running yet");
            return h.submitTask(task);
        }
    }

    private static final GlobalEnvironment GLOBAL = new GlobalEnvironment() {
        @Override
        public String getHostString() {
            return "ComputerCraft " + ComputerCraftAPI.getInstalledVersion() + " (Luacuit)";
        }

        @Override
        public String getUserAgent() {
            return "computercraft/" + ComputerCraftAPI.getInstalledVersion();
        }

        @Override
        public Mount createResourceMount(String domain, String subPath) {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            return server == null ? null : ComputerCraftAPI.createResourceMount(server, domain, subPath);
        }

        @Override
        public InputStream createResourceFile(String domain, String subPath) {
            return null;
        }
    };
}
