package dev.modernarsenal.compat.tweakedcontrollers;

import com.getitemfromblock.create_tweaked_controllers.controller.TweakedLinkedControllerClientHandler;
import com.getitemfromblock.create_tweaked_controllers.item.ModItems;
import dev.modernarsenal.optics.client.BinocularsControllers;

final class TweakedControllersClient {

    static void init() {
        BinocularsControllers.register(
                () -> TweakedLinkedControllerClientHandler.MODE != TweakedLinkedControllerClientHandler.Mode.IDLE,
                ModItems.TWEAKED_LINKED_CONTROLLER::isIn);
    }

    private TweakedControllersClient() {}
}
