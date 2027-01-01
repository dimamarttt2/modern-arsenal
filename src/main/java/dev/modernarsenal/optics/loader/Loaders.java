package dev.modernarsenal.optics.loader;

import com.simibubi.create.content.kinetics.mechanicalArm.ArmBlockEntity;
import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPoint;
import dev.modernarsenal.mount.MountPoint;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** The loading arms of a gun: what they can reach and the orders given to them, for the sight, scripts and the bus. */
public final class Loaders {

    /** A kind of round in reach of the arms, and how many there are. */
    public record Rounds(ItemStack round, int count) {}

    /** What an arm is doing; the ordinal goes to the bus. */
    public enum State { IDLE, FETCHING, LOADING, RETURNING, WAITING }

    private Loaders() {}

    /** The arms among {@code arms} that feed {@code weapon}: those with it as an output, or with no weapon known here. */
    public static List<LoaderArm> feeding(Level level, List<BlockPos> arms, BlockPos weapon, List<BlockPos> weapons) {
        List<LoaderArm> out = new ArrayList<>();
        for (BlockPos pos : arms) {
            if (!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof LoaderArm arm)) continue;
            List<BlockPos> outputs = arm.modernarsenal$outputs().stream().map(MountPoint::weapon).toList();
            if (weapon != null && outputs.contains(weapon) || outputs.stream().noneMatch(weapons::contains)) out.add(arm);
        }
        return out;
    }

    /** Every kind of round in reach, in a fixed order; the chosen one stays listed when it runs out. */
    public static List<Rounds> rounds(List<LoaderArm> arms) {
        return kinds(arms, LoaderOrder::isRound, true);
    }

    /** The propellant charges and full cartridges in reach. */
    public static List<Rounds> supplies(List<LoaderArm> arms) {
        Propellant propellant = Propellant.get();
        return kinds(arms, s -> propellant.is(s) && !propellant.isSpent(s), false);
    }

    private static List<Rounds> kinds(List<LoaderArm> arms, Predicate<ItemStack> wanted, boolean keepOrdered) {
        List<ItemStack> kinds = new ArrayList<>();
        List<Integer> counts = new ArrayList<>();
        List<BlockPos> seen = new ArrayList<>();
        for (LoaderArm arm : arms) {
            for (ArmInteractionPoint point : arm.modernarsenal$inputs()) {
                if (seen.contains(point.getPos()) || !point.isValid()) continue;
                seen.add(point.getPos());
                ArmBlockEntity self = (ArmBlockEntity) arm;
                for (int slot = 0; slot < point.getSlotCount(self); slot++) {
                    ItemStack offered = point.extract(self, slot, true);
                    if (!offered.isEmpty() && point instanceof StockedPoint stocked) offered = offered.copyWithCount(stocked.modernarsenal$stock(slot));
                    add(kinds, counts, offered, wanted);
                }
            }
            add(kinds, counts, arm.modernarsenal$held(), wanted);
            LoaderOrder order = arm.modernarsenal$order();
            if (keepOrdered && order != null && find(kinds, order.round()) < 0 && !order.round().isEmpty()) {
                kinds.add(order.round().copyWithCount(1));
                counts.add(0);
            }
        }
        List<Rounds> all = new ArrayList<>();
        for (int i = 0; i < kinds.size(); i++) all.add(new Rounds(kinds.get(i), counts.get(i)));
        all.sort(Comparator.comparing((Rounds r) -> id(r.round())).thenComparing(r -> r.round().getHoverName().getString())
                .thenComparing(r -> r.round().getComponentsPatch().toString()));
        return all;
    }

    /** Whether one of the arm's sources has this round. */
    static boolean has(LoaderArm arm, ItemStack round) {
        ArmBlockEntity self = (ArmBlockEntity) arm;
        for (ArmInteractionPoint point : arm.modernarsenal$inputs()) {
            if (!point.isValid()) continue;
            for (int slot = 0; slot < point.getSlotCount(self); slot++) {
                if (ItemStack.isSameItemSameComponents(point.extract(self, slot, true), round)) return true;
            }
        }
        return false;
    }

    private static void add(List<ItemStack> kinds, List<Integer> counts, ItemStack stack, Predicate<ItemStack> wanted) {
        if (stack.isEmpty() || !wanted.test(stack)) return;
        int at = find(kinds, stack);
        if (at < 0) {
            kinds.add(stack.copyWithCount(1));
            counts.add(stack.getCount());
        } else {
            counts.set(at, counts.get(at) + stack.getCount());
        }
    }

    static int find(List<ItemStack> kinds, ItemStack stack) {
        for (int i = 0; i < kinds.size(); i++) if (ItemStack.isSameItemSameComponents(kinds.get(i), stack)) return i;
        return -1;
    }

    /** Whether a script means this item by a name: its id or its name, empty for any. */
    static boolean matches(ItemStack stack, String name) {
        return name.isEmpty() || id(stack).equals(name) || stack.getHoverName().getString().equalsIgnoreCase(name);
    }

    /** Whether a weapon takes the round now; one with a spent cartridge gives that back for it. */
    static boolean accepts(LoaderArm arm, ArmInteractionPoint point, ItemStack round) {
        return point.isValid() && !ItemStack.matches(point.insert((ArmBlockEntity) arm, round.copy(), true), round);
    }

    public static String id(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    /** The number (1-based) of the round the arms are told to load, 0 while they load any. */
    public static int chosen(List<LoaderArm> arms, List<Rounds> rounds) {
        LoaderOrder order = order(arms);
        if (order == null || order.round().isEmpty()) return 0;
        for (int i = 0; i < rounds.size(); i++) if (ItemStack.isSameItemSameComponents(rounds.get(i).round(), order.round())) return i + 1;
        return 0;
    }

    /** The order of the arms, given to all of them alike; null while they work on their own. */
    public static LoaderOrder order(List<LoaderArm> arms) {
        return arms.isEmpty() ? null : arms.getFirst().modernarsenal$order();
    }

    /** Load this round from now on; {@code single}: one and stop. The output stays as it was when {@code target} is negative. */
    public static void load(List<LoaderArm> arms, ItemStack round, boolean single, int target) {
        for (LoaderArm arm : arms) {
            LoaderOrder was = arm.modernarsenal$order();
            arm.modernarsenal$order(new LoaderOrder(round.isEmpty() ? ItemStack.EMPTY : round.copyWithCount(1), true, single,
                    target >= 0 ? target : was == null ? 0 : was.target()));
        }
    }

    /** Load nothing, or go on with the chosen round. */
    public static void hold(List<LoaderArm> arms, boolean hold) {
        for (LoaderArm arm : arms) {
            LoaderOrder was = arm.modernarsenal$order();
            arm.modernarsenal$order(was == null ? new LoaderOrder(ItemStack.EMPTY, !hold, false, 0)
                    : new LoaderOrder(was.round(), !hold, false, was.target()));
        }
    }

    /** Bring anything to any weapon, unasked. */
    public static void auto(List<LoaderArm> arms) {
        for (LoaderArm arm : arms) arm.modernarsenal$order(new LoaderOrder(ItemStack.EMPTY, true, false, 0));
    }

    /** Create's own arm again, for one no longer linked. */
    public static void release(LoaderArm arm) {
        arm.modernarsenal$order(null);
    }

    /** A linked arm without an order (placed anew where the link points, say) waits for one. */
    public static void await(List<LoaderArm> arms) {
        for (LoaderArm arm : arms) if (arm.modernarsenal$order() == null) hold(List.of(arm), true);
    }

    /** A round by its number in the list, its item id or its name. */
    public static ItemStack named(List<LoaderArm> arms, String name) {
        List<Rounds> rounds = rounds(arms);
        if (name.matches("\\d+(\\.0)?")) {
            int n = (int) Double.parseDouble(name);
            if (n >= 1 && n <= rounds.size()) return rounds.get(n - 1).round();
        }
        for (Rounds r : rounds) if (matches(r.round(), name)) return r.round();
        throw new IllegalArgumentException("no round " + name);
    }

    public static State state(LoaderArm arm) {
        boolean empty = arm.modernarsenal$held().isEmpty();
        return switch (arm.modernarsenal$phase()) {
            case MOVE_TO_INPUT -> empty ? State.FETCHING : State.RETURNING;
            case MOVE_TO_OUTPUT -> State.LOADING;
            case SEARCH_OUTPUTS -> State.WAITING;
            default -> State.IDLE;
        };
    }

    /** Everything about the arms for a script. */
    public static Map<String, Object> describe(List<LoaderArm> arms) {
        if (arms.isEmpty()) throw new IllegalArgumentException("no loading arm");
        LoaderArm first = arms.getFirst();
        LoaderOrder order = first.modernarsenal$order();
        List<Rounds> rounds = rounds(arms);
        List<Object> list = new ArrayList<>();
        for (Rounds r : rounds) {
            list.add(Map.of("id", id(r.round()), "name", r.round().getHoverName().getString(), "count", (double) r.count()));
        }
        Map<String, Object> t = new HashMap<>();
        t.put("arms", (double) arms.size());
        t.put("auto", order == null || order.on() && !order.single() && order.round().isEmpty() && order.target() == 0);
        t.put("on", order == null || order.on());
        t.put("single", order != null && order.single());
        t.put("target", (double) (order == null ? 0 : order.target()));
        t.put("chosen", (double) chosen(arms, rounds));
        t.put("rounds", list);
        List<Object> supplies = new ArrayList<>();
        for (Rounds r : supplies(arms)) {
            supplies.add(Map.of("id", id(r.round()), "count", (double) r.count(), "power", (double) Propellant.get().cartridge(r.round())));
        }
        t.put("supplies", supplies);
        ArmJob job = first.modernarsenal$job();
        t.put("job", job == null ? "none" : first.modernarsenal$phase() == ArmBlockEntity.Phase.MOVE_TO_INPUT ? "taking"
                : first.modernarsenal$phase() == ArmBlockEntity.Phase.MOVE_TO_OUTPUT ? "putting" : "holding");
        t.put("trouble", first.modernarsenal$trouble());
        t.put("state", state(first).name().toLowerCase(java.util.Locale.ROOT));
        if (!first.modernarsenal$held().isEmpty()) t.put("held", id(first.modernarsenal$held()));
        t.put("outputs", (double) first.modernarsenal$outputs().size());
        return t;
    }
}
