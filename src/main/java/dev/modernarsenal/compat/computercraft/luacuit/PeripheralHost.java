package dev.modernarsenal.compat.computercraft.luacuit;

import dan200.computercraft.api.filesystem.Mount;
import dan200.computercraft.api.filesystem.WritableMount;
import dan200.computercraft.api.lua.ILuaCallback;
import dan200.computercraft.api.lua.ILuaContext;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaTask;
import dan200.computercraft.api.lua.MethodResult;
import dan200.computercraft.api.lua.ObjectArguments;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.api.peripheral.WorkMonitor;
import dan200.computercraft.core.methods.PeripheralMethod;
import dev.modernarsenal.synaxis.cable.LuacuitCables;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * The CC side of one Luacuit: the peripherals its cables reach and its built-in wireless modem, attached as a
 * computer would, and the calls its script queued. Polls and tickets run on the server thread, and the script sees them in the {@link Snapshot}
 * published after each tick, a step or two later. A CC-mode program calls a {@link Target} from its own thread
 * instead, as a computer does, and sends only main-thread tasks here.
 */
final class PeripheralHost {

    record Info(String type, Set<String> types, List<String> methods) {}

    record Result(boolean ok, Object[] values, String error) {
        static Result ok(Object[] values) {
            return new Result(true, values == null ? new Object[0] : values, null);
        }

        static Result error(String message) {
            return new Result(false, new Object[0], message == null ? "error" : message);
        }
    }

    /** A call from the script: a ticket for a one-off call, 0 for a poll that keeps the latest answer. */
    record Request(long ticket, String name, String method, Object[] args) {
        String key() {
            return name + '\0' + method + LuaValues.key(args);
        }
    }

    record Snapshot(PeripheralHost host, Map<String, Info> peripherals, Map<String, Result> polls,
                    Map<Long, Result> tickets, List<Object[]> events, long gameTime, long dayTime) {
        static final Snapshot EMPTY = new Snapshot(null, Map.of(), Map.of(), Map.of(), List.of(), 0, 0);

        Snapshot withEvents(List<Object[]> events) {
            return new Snapshot(host, peripherals, polls, tickets, events, gameTime, dayTime);
        }
    }

    /** One method of one attached peripheral, for a call made straight from the script's thread. */
    record Target(IPeripheral peripheral, PeripheralMethod method, IComputerAccess access) {}

    private record Attached(IPeripheral peripheral, Map<String, PeripheralMethod> methods, Info info, Access access) {}

    private record Task(long id, LuaTask task) {}

    private record Poll(Result result, long asked) {}

    private record Done(Result result, long at) {}

    /** A call that yielded for an event other than its own main-thread tasks. */
    private record Parked(ILuaCallback callback, String filter, Context context, Consumer<Result> done, long until) {}

    private static final int CALLS_PER_TICK = 64;
    private static final int MAX_POLLS = 256;
    private static final int MAX_TICKETS = 64;
    private static final int MAX_EVENTS = 256;
    private static final int POLL_FORGET = 20;
    private static final int TICKET_FORGET = 200;
    private static final int PARK_TICKS = 100;
    private static final int REFRESH = 20;
    static final int IDLE = 100;

    private static final AtomicInteger IDS = new AtomicInteger();
    static final WorkMonitor MONITOR = new WorkMonitor() {
        @Override
        public boolean canWork() {
            return true;
        }

        @Override
        public boolean shouldWork() {
            return true;
        }

        @Override
        public void trackWork(long time, TimeUnit unit) {}
    };

    private final ServerLevel level;
    private final BlockPos pos;
    private final int id = IDS.incrementAndGet();
    private final LuacuitModem modem;

    private final Map<String, Attached> attached = new LinkedHashMap<>();
    private volatile Map<String, Attached> live = Map.of();
    private volatile Map<String, IPeripheral> available = Map.of();
    private int cablesVersion = -1;
    private long refreshed;

    private final Queue<Request> requests = new ConcurrentLinkedQueue<>();
    private final Queue<Object[]> scriptEvents = new ConcurrentLinkedQueue<>();
    private final Queue<Object[]> incoming = new ConcurrentLinkedQueue<>();
    private final Map<String, Poll> polls = new HashMap<>();
    private final Map<Long, Done> tickets = new HashMap<>();
    private final List<Parked> parked = new ArrayList<>();
    private final Queue<Task> tasks = new ConcurrentLinkedQueue<>();
    private final AtomicLong taskIds = new AtomicLong();

    private volatile Snapshot snapshot = Snapshot.EMPTY;
    private volatile long lastCapture;

    PeripheralHost(ServerLevel level, BlockPos pos) {
        this.level = level;
        this.pos = pos.immutable();
        this.lastCapture = level.getGameTime();
        this.modem = new LuacuitModem(level, this.pos);
    }

    /** Before a script step, on its domain's thread: what it may read, and the events since the last step. */
    Snapshot capture() {
        lastCapture = level.getGameTime();
        List<Object[]> events = new ArrayList<>();
        Object[] e;
        while (events.size() < MAX_EVENTS && (e = scriptEvents.poll()) != null) events.add(e);
        return snapshot.withEvents(events);
    }

    void submit(Request request) {
        requests.add(request);
    }

    ServerLevel level() {
        return level;
    }

    BlockPos pos() {
        return pos;
    }

    int id() {
        return id;
    }

    /** A peripheral method for the script's own thread, as a computer calls one; null if there is none. */
    Target target(String name, String method) {
        Attached a = live.get(name);
        PeripheralMethod m = a == null ? null : a.methods().get(method);
        return m == null ? null : new Target(a.peripheral(), m, a.access());
    }

    /** Runs a main-thread task of a script-thread call on the next tick; its answer comes as a {@code task_complete} event. */
    long submitTask(LuaTask task) {
        long id = taskIds.incrementAndGet();
        tasks.add(new Task(id, task));
        return id;
    }

    boolean idle() {
        return level.getGameTime() - lastCapture > IDLE;
    }

    void tick() {
        long now = level.getGameTime();
        refresh(now);
        runTasks();
        Object[] event;
        while ((event = incoming.poll()) != null) wake(event);
        parked.removeIf(p -> {
            if (now <= p.until()) return false;
            p.done().accept(Result.error("timed out waiting for " + (p.filter() == null ? "an event" : p.filter())));
            return true;
        });

        Set<String> polledNow = new HashSet<>();
        Request r;
        for (int n = 0; n < CALLS_PER_TICK && (r = requests.poll()) != null; ) {
            Request request = r;
            if (request.ticket() == 0) {
                String key = request.key();
                if (!polledNow.add(key) || (!polls.containsKey(key) && polls.size() >= MAX_POLLS)) continue;
                n++;
                call(request, result -> polls.put(key, new Poll(result, now)));
            } else {
                n++;
                if (tickets.size() >= MAX_TICKETS) {
                    tickets.put(request.ticket(), new Done(Result.error("too many calls waiting"), now));
                    continue;
                }
                call(request, result -> tickets.put(request.ticket(), new Done(result, level.getGameTime())));
            }
        }
        polls.values().removeIf(p -> now - p.asked() > POLL_FORGET);
        tickets.values().removeIf(d -> now - d.at() > TICKET_FORGET);
        publish(now);
    }

    private void runTasks() {
        Task t;
        for (int n = 0; n < CALLS_PER_TICK && (t = tasks.poll()) != null; n++) {
            Object[] event;
            try {
                Object[] values = t.task().execute();
                event = new Object[3 + (values == null ? 0 : values.length)];
                event[2] = true;
                if (values != null) System.arraycopy(values, 0, event, 3, values.length);
            } catch (LuaException e) {
                event = new Object[]{null, null, false, e.getMessage()};
            } catch (RuntimeException e) {
                CcPeripherals.LOGGER.warn("Main-thread task of the Luacuit at {} failed", pos, e);
                event = new Object[]{null, null, false, "Java exception: " + e};
            }
            event[0] = "task_complete";
            event[1] = t.id();
            queueEvent(event);
        }
    }

    private void publish(long now) {
        Map<String, Info> infos = new TreeMap<>();
        attached.forEach((name, a) -> infos.put(name, a.info()));
        Map<String, Result> pollResults = new HashMap<>();
        polls.forEach((key, p) -> pollResults.put(key, p.result()));
        Map<Long, Result> done = new HashMap<>();
        tickets.forEach((ticket, d) -> done.put(ticket, d.result()));
        snapshot = new Snapshot(this, Collections.unmodifiableMap(infos), Map.copyOf(pollResults), Map.copyOf(done),
                List.of(), now, level.getDayTime());
    }

    /** Attaches what the cables now reach and detaches what they no longer do, as CC does for a computer. */
    private void refresh(long now) {
        LuacuitCables cables = LuacuitCables.get(level);
        if (cables.version() == cablesVersion && now - refreshed < REFRESH) return;
        cablesVersion = cables.version();
        refreshed = now;
        Map<String, IPeripheral> found = new LinkedHashMap<>();
        found.put(LuacuitModem.NAME, modem);
        for (LuacuitCables.Cable c : cables.of(pos)) {
            if (!level.isLoaded(c.pos())) continue;
            IPeripheral p = CcPeripherals.end(level, pos, c);
            if (p != null) found.put(c.name(), p);
        }
        for (Iterator<Map.Entry<String, Attached>> it = attached.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, Attached> e = it.next();
            IPeripheral current = found.get(e.getKey());
            if (current != null && current.equals(e.getValue().peripheral())) continue;
            detach(e.getValue());
            it.remove();
        }
        found.forEach((name, p) -> {
            if (attached.containsKey(name)) return;
            Map<String, PeripheralMethod> methods = CcPeripherals.methods(level, p);
            Set<String> types = new HashSet<>(p.getAdditionalTypes());
            Info info = new Info(p.getType(), Set.copyOf(types), methods.keySet().stream().sorted().toList());
            Attached a = new Attached(p, methods, info, new Access(name));
            attached.put(name, a);
            try {
                p.attach(a.access());
            } catch (RuntimeException ex) {
                CcPeripherals.LOGGER.warn("Peripheral {} failed to attach to the Luacuit at {}", name, pos, ex);
            }
        });
        available = currentPeripherals();
        live = Collections.unmodifiableMap(new LinkedHashMap<>(attached));
    }

    private Map<String, IPeripheral> currentPeripherals() {
        Map<String, IPeripheral> map = new HashMap<>();
        attached.forEach((name, a) -> map.put(name, a.peripheral()));
        return Map.copyOf(map);
    }

    private static void detach(Attached a) {
        try {
            a.peripheral().detach(a.access());
        } catch (RuntimeException ex) {
            CcPeripherals.LOGGER.warn("Peripheral {} failed to detach", a.access().name, ex);
        }
    }

    void close() {
        attached.values().forEach(PeripheralHost::detach);
        attached.clear();
        live = Map.of();
        available = Map.of();
        parked.clear();
    }

    private void call(Request request, Consumer<Result> done) {
        Attached a = attached.get(request.name());
        if (a == null) {
            done.accept(Result.error("No such peripheral: " + request.name()));
            return;
        }
        PeripheralMethod method = a.methods().get(request.method());
        if (method == null) {
            done.accept(Result.error("No such method " + request.method()));
            return;
        }
        Context context = new Context();
        try {
            resume(method.apply(a.peripheral(), context, a.access(), new ObjectArguments(request.args())), context, done);
        } catch (LuaException e) {
            done.accept(Result.error(e.getMessage()));
        } catch (RuntimeException e) {
            CcPeripherals.LOGGER.warn("Peripheral call {}.{} failed", request.name(), request.method(), e);
            done.accept(Result.error("Java exception: " + e));
        }
    }

    /** Runs a yielding result on with the events it waits for, parking it if one has not come yet. */
    private void resume(MethodResult result, Context context, Consumer<Result> done) throws LuaException {
        while (result.getCallback() != null) {
            Object[] yielded = result.getResult();
            String filter = yielded != null && yielded.length > 0 && yielded[0] instanceof String s ? s : null;
            Object[] event = context.take(filter);
            if (event == null) {
                parked.add(new Parked(result.getCallback(), filter, context, done, level.getGameTime() + PARK_TICKS));
                return;
            }
            result = result.getCallback().resume(event);
        }
        done.accept(Result.ok(result.getResult()));
    }

    private void wake(Object[] event) {
        String name = event.length > 0 && event[0] instanceof String s ? s : null;
        for (Iterator<Parked> it = parked.iterator(); it.hasNext(); ) {
            Parked p = it.next();
            if (p.filter() != null ? !p.filter().equals(name) : "terminate".equals(name)) continue;
            it.remove();
            try {
                resume(p.callback().resume(event), p.context(), p.done());
            } catch (LuaException e) {
                p.done().accept(Result.error(e.getMessage()));
            } catch (RuntimeException e) {
                p.done().accept(Result.error("Java exception: " + e));
            }
            return;
        }
    }

    private void queueEvent(Object[] event) {
        scriptEvents.add(event);
        while (scriptEvents.size() > MAX_EVENTS) scriptEvents.poll();
        incoming.add(event);
    }

    /** One call's main-thread tasks: we are on the main thread already, so each runs at once and its result waits here. */
    private static final class Context implements ILuaContext {

        private long tasks;
        private final List<Object[]> events = new ArrayList<>();

        @Override
        public long issueMainThreadTask(LuaTask task) {
            long id = ++tasks;
            try {
                Object[] values = task.execute();
                Object[] event = new Object[3 + (values == null ? 0 : values.length)];
                event[0] = "task_complete";
                event[1] = id;
                event[2] = true;
                if (values != null) System.arraycopy(values, 0, event, 3, values.length);
                events.add(event);
            } catch (LuaException e) {
                events.add(new Object[]{"task_complete", id, false, e.getMessage()});
            }
            return id;
        }

        Object[] take(String filter) {
            for (Iterator<Object[]> it = events.iterator(); it.hasNext(); ) {
                Object[] e = it.next();
                if (filter == null || filter.equals(e[0])) {
                    it.remove();
                    return e;
                }
            }
            return null;
        }
    }

    /** What one attached peripheral sees as its computer. */
    private final class Access implements IComputerAccess {

        private final String name;

        Access(String name) {
            this.name = name;
        }

        @Override
        public String mount(String desiredLocation, Mount mount, String driveName) {
            return null;
        }

        @Override
        public String mountWritable(String desiredLocation, WritableMount mount, String driveName) {
            return null;
        }

        @Override
        public void unmount(String location) {}

        @Override
        public int getID() {
            return id;
        }

        @Override
        public void queueEvent(String event, Object... arguments) {
            Object[] e = new Object[1 + arguments.length];
            e[0] = event;
            System.arraycopy(arguments, 0, e, 1, arguments.length);
            PeripheralHost.this.queueEvent(e);
        }

        @Override
        public String getAttachmentName() {
            return name;
        }

        @Override
        public Map<String, IPeripheral> getAvailablePeripherals() {
            return available;
        }

        @Override
        public IPeripheral getAvailablePeripheral(String name) {
            return available.get(name);
        }

        @Override
        public WorkMonitor getMainThreadMonitor() {
            return MONITOR;
        }
    }
}
