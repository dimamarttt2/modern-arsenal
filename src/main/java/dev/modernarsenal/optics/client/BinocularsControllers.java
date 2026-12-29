package dev.modernarsenal.optics.client;

import com.simibubi.create.AllItems;
import com.simibubi.create.content.redstone.link.controller.LinkedControllerClientHandler;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * Controllers that take the player's input (Create's linked controller, Tweaked Controllers): while one is on or in a
 * hand, binoculars read their buttons themselves and keep the use button from reaching the controller item.
 */
public final class BinocularsControllers {

    private record Controller(BooleanSupplier active, Predicate<ItemStack> item) {}

    private static final List<Controller> CONTROLLERS = new ArrayList<>(List.of(new Controller(
            () -> LinkedControllerClientHandler.MODE != LinkedControllerClientHandler.Mode.IDLE, AllItems.LINKED_CONTROLLER::isIn)));

    public static void register(BooleanSupplier active, Predicate<ItemStack> item) {
        CONTROLLERS.add(new Controller(active, item));
    }

    /** A controller is on, or held in a hand. */
    static boolean engaged(LocalPlayer player) {
        for (Controller c : CONTROLLERS) {
            if (c.active().getAsBoolean()) return true;
            for (InteractionHand hand : InteractionHand.values()) if (c.item().test(player.getItemInHand(hand))) return true;
        }
        return false;
    }

    private BinocularsControllers() {}
}
