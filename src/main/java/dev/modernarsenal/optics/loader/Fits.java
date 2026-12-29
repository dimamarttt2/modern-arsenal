package dev.modernarsenal.optics.loader;

import dev.modernarsenal.mount.MountPoint;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Whether a weapon is made for an item, loaded or not at the moment. */
public final class Fits {

    /** Null for a weapon the rule knows nothing of. */
    @FunctionalInterface
    public interface Rule {
        Boolean test(ServerLevel level, BlockPos weapon, ItemStack stack);
    }

    private static final List<Rule> RULES = new ArrayList<>();

    public static void register(Rule rule) {
        RULES.add(rule);
    }

    /** True for a weapon no rule knows, and for anything an arm could put in right now. */
    static boolean test(ServerLevel level, List<LoaderArm> arms, BlockPos weapon, ItemStack stack) {
        for (Rule rule : RULES) {
            Boolean fits = rule.test(level, weapon, stack);
            if (fits != null) return fits || takesNow(arms, weapon, stack);
        }
        return true;
    }

    private static boolean takesNow(List<LoaderArm> arms, BlockPos weapon, ItemStack stack) {
        for (LoaderArm arm : arms) {
            for (var point : arm.modernarsenal$outputs()) {
                if (MountPoint.weapon(point).equals(weapon) && Loaders.accepts(arm, point, stack)) return true;
            }
        }
        return false;
    }

    private Fits() {}
}
