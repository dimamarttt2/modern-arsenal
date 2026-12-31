package dev.modernarsenal.optics.client;

import org.lwjgl.glfw.GLFW;
import com.verr1.synaxis.foundation.input.ControlChairAxis;
import com.verr1.synaxis.foundation.input.ControlChairBindingsProfile;
import com.verr1.synaxis.foundation.input.ControlChairBindingsProfile.ButtonBindings;
import com.verr1.synaxis.foundation.input.ControlChairBindingsProfile.DirectionBinding;
import com.verr1.synaxis.foundation.input.ControlChairBindingsStore;
import com.verr1.synaxis.foundation.input.ControlChairButton;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.optics.bus.ChairMask;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

import java.util.HashSet;
import java.util.Set;

/**
 * The sight against the control chair's key capture, on the client. While a player looks through an optics module,
 * the chair bindings the module lists in {@code chair_ignore} are not sampled by the chair at all, so the chair gives
 * nothing for them anywhere (bus, wires, API), and a controller in the hands listed there sends nothing pressed; and
 * the sight's own keys (exit, cycle, world mode) are reserved, so
 * the chair lets them through to the game. Read by the chair's sampler thread.
 */
public final class ChairCapture {

    private static volatile Set<ButtonBindings> buttons = Set.of();
    private static volatile Set<DirectionBinding> directions = Set.of();
    private static boolean linked, tweaked;

    /** Called every client tick with the module looked through, or null. */
    static void update(OpticsModuleBlockEntity module) {
        linked = module != null && module.chairIgnore().contains(ChairMask.LINKED);
        tweaked = module != null && module.chairIgnore().contains(ChairMask.TWEAKED);
        if (module == null || module.chairIgnore().isEmpty()) {
            buttons = Set.of();
            directions = Set.of();
            return;
        }
        Set<String> ignore = module.chairIgnore();
        ControlChairBindingsProfile profile = ControlChairBindingsStore.current();
        Set<ButtonBindings> b = new HashSet<>();
        for (ControlChairButton button : ControlChairButton.values()) {
            if (ignore.contains(button.serializedName())) b.add(profile.buttonBindings(button));
        }
        Set<DirectionBinding> d = new HashSet<>();
        ControlChairAxis[] axes = ControlChairAxis.values();
        for (int i = 0; i < axes.length; i++) {
            if (!ignore.contains(ChairMask.AXES.get(i))) continue;
            d.add(profile.axisBindings(axes[i]).positive());
            d.add(profile.axisBindings(axes[i]).negative());
        }
        buttons = Set.copyOf(b);
        directions = Set.copyOf(d);
    }

    public static boolean blocked(ButtonBindings binding) {
        return buttons.contains(binding);
    }

    public static boolean blocked(DirectionBinding binding) {
        return directions.contains(binding);
    }

    /** Create's linked controller is taken for the sight. */
    public static boolean mutesLinked() {
        return linked;
    }

    /** The controller of Tweaked Controllers is. */
    public static boolean mutesTweaked() {
        return tweaked;
    }

    /** Keys the chair must leave to the game while in the sight. */
    public static boolean reserved(int key, int scancode) {
        Minecraft mc = Minecraft.getInstance();
        if (OpticsClient.holdingExitShift() && mc.options.keyShift.matches(key, scancode)) return true;
        if (key >= GLFW.GLFW_KEY_0 && key <= GLFW.GLFW_KEY_9 && BinocularsClient.digitsTaken()) return true;
        if (!SightSession.active()) return false;
        if (key >= GLFW.GLFW_KEY_0 && key <= GLFW.GLFW_KEY_9 && OpticsClient.digitsTaken()) return true;
        for (KeyMapping mapping : new KeyMapping[]{mc.options.keyShift, OpticsClient.CYCLE, OpticsClient.WEAPON, OpticsClient.THERMAL, OpticsClient.PALETTE}) {
            if (mapping.matches(key, scancode)) return true;
        }
        return false;
    }

    private ChairCapture() {}
}
