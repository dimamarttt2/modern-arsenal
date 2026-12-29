package dev.modernarsenal.optics.loader;

import com.simibubi.create.content.kinetics.mechanicalArm.ArmBlockEntity;
import com.simibubi.create.content.kinetics.mechanicalArm.ArmBlockEntity.Phase;
import dev.modernarsenal.mount.MountPoint;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * How far a weapon that cannot fire yet is with the round {@code type}: the share of the loading time that has passed
 * and how much of it passes in a tick, 0 while the loading stands (no charge in reach, the arm does not turn).
 */
public record LoadProgress(ResourceLocation type, float fill, float rate) {

    /**
     * A breech that takes the round and its charge one after the other. {@code round}: the one in it without a charge,
     * null for none; {@code cooldown}: ticks until it takes the next item, {@code pause} of them after each.
     */
    public record Chamber(ResourceLocation round, int cooldown, int pause) {}

    /** Null for a weapon that fires as soon as the round is in. */
    @FunctionalInterface
    public interface Chambers {
        Chamber of(ServerLevel level, BlockPos weapon);
    }

    private static Chambers chambers = (level, weapon) -> null;

    public static void chambers(Chambers value) {
        chambers = value;
    }

    /** Null when nothing is on its way to the weapon. Only for a weapon that is not loaded. */
    static LoadProgress of(ServerLevel level, BlockPos weapon, List<LoaderArm> arms) {
        Chamber chamber = chambers.of(level, weapon);
        if (chamber != null && chamber.round != null) return charging(chamber, weapon, arms);
        for (LoaderArm arm : arms) {
            LoaderOrder order = arm.modernarsenal$order();
            if (arm.modernarsenal$job() != null || order == null || !order.on() || !bringsTo(arm, order, weapon)) continue;
            ItemStack held = arm.modernarsenal$held();
            boolean carrying = LoaderOrder.isRound(held) && order.wants(held);
            ItemStack round = carrying ? held : order.round();
            if (round.isEmpty() || !carrying && !held.isEmpty()) continue;
            float swing = swing(arm);
            float after = chamber == null ? 0 : chamber.pause + 2 * swing;
            float left = after + legs(arm, carrying, swing);
            return new LoadProgress(RoundStats.type(round), left, 2 * swing + after, arm);
        }
        return null;
    }

    private static LoadProgress charging(Chamber chamber, BlockPos weapon, List<LoaderArm> arms) {
        LoadProgress best = null;
        for (LoaderArm arm : arms) {
            if (arm.modernarsenal$outputs().stream().noneMatch(p -> MountPoint.weapon(p).equals(weapon))) continue;
            ItemStack held = arm.modernarsenal$held();
            boolean carrying = Propellant.get().cartridge(held) > 0;
            boolean fetching = held.isEmpty() && arm.modernarsenal$phase() == Phase.MOVE_TO_INPUT;
            float swing = swing(arm);
            float left = carrying || fetching ? legs(arm, carrying, swing) : chamber.cooldown + 2 * swing;
            boolean stands = !carrying && Loaders.supplies(List.of(arm)).stream().noneMatch(s -> Propellant.get().cartridge(s.round()) > 0);
            LoadProgress p = new LoadProgress(chamber.round, left, 4 * swing + chamber.pause, stands ? null : arm);
            if (best == null || p.rate > 0 && (best.rate == 0 || p.fill > best.fill)) best = p;
        }
        return best != null ? best : new LoadProgress(chamber.round, 0.5F, 0);
    }

    private LoadProgress(ResourceLocation type, float left, float total, LoaderArm arm) {
        this(type, Mth.clamp(1 - left / total, 0, 1), arm == null || ((ArmBlockEntity) arm).getSpeed() == 0 ? 0 : 1 / total);
    }

    private static boolean bringsTo(LoaderArm arm, LoaderOrder order, BlockPos weapon) {
        var outputs = arm.modernarsenal$outputs();
        if (order.target() > 0) return order.target() <= outputs.size() && MountPoint.weapon(outputs.get(order.target() - 1)).equals(weapon);
        return outputs.stream().anyMatch(p -> MountPoint.weapon(p).equals(weapon));
    }

    /** Ticks until what the arm fetches or carries is in the weapon. */
    private static float legs(LoaderArm arm, boolean carrying, float swing) {
        Phase phase = arm.modernarsenal$phase();
        boolean moving = phase == (carrying ? Phase.MOVE_TO_OUTPUT : Phase.MOVE_TO_INPUT);
        return (moving ? (1 - Mth.clamp(arm.modernarsenal$progress(), 0, 1)) * swing : swing) + (carrying ? 0 : swing);
    }

    /** Ticks the arm takes from one point to another, as {@code tickMovementProgress} has it. */
    private static float swing(LoaderArm arm) {
        float speed = Math.min(256, Math.abs(((ArmBlockEntity) arm).getSpeed()));
        return 1024 / (speed == 0 ? 256 : speed);
    }
}
