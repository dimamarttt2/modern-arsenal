package dev.modernarsenal.optics.loader;

import com.simibubi.create.content.kinetics.mechanicalArm.ArmBlockEntity;
import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPoint;
import dev.modernarsenal.mount.MountPoint;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;

/**
 * Rounds the gunner asked for, one a press. Each goes to the first of the channel's weapons, in their order, that
 * takes it now, by an arm that is free; the rest wait for a weapon or an arm.
 */
public final class LoaderQueue {

    private static final int MAX = 16;

    /** A weapon an arm can bring a round to: {@code output} is the arm's, 1-based. */
    private record Way(LoaderArm arm, ArmInteractionPoint point, int output, int weapon) {}

    private final List<ItemStack> waiting = new ArrayList<>();

    public void add(List<LoaderArm> arms, ItemStack round) {
        // an arm working on its own or on a standing order is the gunner's from here on
        for (LoaderArm arm : arms) {
            LoaderOrder order = arm.modernarsenal$order();
            if (order == null || order.on() && !order.single()) Loaders.hold(List.of(arm), true);
        }
        if (waiting.size() < MAX) waiting.add(round.copyWithCount(1));
    }

    /** Drops what was asked for; a round on its way goes back. */
    public void clear(List<LoaderArm> arms) {
        waiting.clear();
        arms.forEach(LoaderArm::modernarsenal$free);
        Loaders.hold(arms, true);
    }

    /** Everything asked for and not in a weapon yet. */
    public int size(List<LoaderArm> arms) {
        return waiting.size() + (int) arms.stream().filter(LoaderQueue::busy).count();
    }

    /** How many of this round are asked for and not in a weapon yet. */
    public int count(List<LoaderArm> arms, ItemStack round) {
        int n = 0;
        for (ItemStack w : waiting) if (ItemStack.isSameItemSameComponents(w, round)) n++;
        for (LoaderArm arm : arms) if (busy(arm) && ItemStack.isSameItemSameComponents(arm.modernarsenal$order().round(), round)) n++;
        return n;
    }

    public void tick(List<LoaderArm> arms, List<BlockPos> weapons) {
        if (waiting.isEmpty()) return;
        List<Way> ways = ways(arms, weapons);
        for (Iterator<ItemStack> it = waiting.iterator(); it.hasNext(); ) {
            ItemStack round = it.next();
            for (Way way : ways) {
                if (!free(way.arm) || targeted(arms, MountPoint.weapon(way.point)) || !Loaders.has(way.arm, round)) continue;
                if (!Loaders.accepts(way.arm, way.point, round)) continue;
                Loaders.load(List.of(way.arm), round, true, way.output);
                it.remove();
                break;
            }
        }
    }

    private static List<Way> ways(List<LoaderArm> arms, List<BlockPos> weapons) {
        List<Way> ways = new ArrayList<>();
        for (LoaderArm arm : arms) {
            List<ArmInteractionPoint> outputs = arm.modernarsenal$outputs();
            for (int i = 0; i < outputs.size(); i++) {
                int weapon = weapons.indexOf(MountPoint.weapon(outputs.get(i)));
                if (weapon < 0 && Propellant.get().isBin((ArmBlockEntity) arm, outputs.get(i))) continue;
                ways.add(new Way(arm, outputs.get(i), i + 1, weapon < 0 ? Integer.MAX_VALUE : weapon));
            }
        }
        ways.sort(Comparator.comparingInt(Way::weapon));
        return ways;
    }

    private static boolean busy(LoaderArm arm) {
        LoaderOrder order = arm.modernarsenal$order();
        return order != null && order.on() && order.single();
    }

    /** Nothing in the claw, and nothing to fetch: no order, or its round has run out. */
    private static boolean free(LoaderArm arm) {
        LoaderOrder order = arm.modernarsenal$order();
        return arm.modernarsenal$job() == null && arm.modernarsenal$held().isEmpty() && order != null && (!order.on() || order.single() && !Loaders.has(arm, order.round()));
    }

    private static boolean targeted(List<LoaderArm> arms, BlockPos weapon) {
        for (LoaderArm arm : arms) {
            if (!busy(arm)) continue;
            int target = arm.modernarsenal$order().target();
            List<ArmInteractionPoint> outputs = arm.modernarsenal$outputs();
            if (target > 0 && target <= outputs.size() && MountPoint.weapon(outputs.get(target - 1)).equals(weapon)) return true;
        }
        return false;
    }
}
