package dev.modernarsenal.optics.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.verr1.synaxis.foundation.input.ControlChairAxis;
import com.verr1.synaxis.foundation.input.ControlChairBindingsProfile;
import com.verr1.synaxis.foundation.input.ControlChairBindingsProfile.DigitalBinding;
import com.verr1.synaxis.foundation.input.ControlChairBindingsStore;
import com.verr1.synaxis.foundation.input.ControlChairButton;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

import java.util.HashSet;
import java.util.Set;

/**
 * Samples the control chair bindings for the module looked through: the axes from their key and mouse-button
 * directions (-1..1), the buttons b0..b31 as bits. Analog and gamepad bindings are not read here.
 */
final class ModuleInput {

    /** Keys and mouse buttons held when the sight was entered: they give nothing until let go. */
    private static final Set<Long> latched = new HashSet<>();

    /** Latches every chair binding held right now. */
    static void latch() {
        latched.clear();
        ControlChairBindingsProfile binds = ControlChairBindingsStore.current();
        for (ControlChairAxis axis : ControlChairAxis.values()) {
            var b = binds.axisBindings(axis);
            latchIfDown(b.positive().buttonBinding());
            latchIfDown(b.negative().buttonBinding());
        }
        for (ControlChairButton button : ControlChairButton.values()) {
            var b = binds.buttonBindings(button);
            latchIfDown(b.primary());
            latchIfDown(b.secondary());
        }
    }

    private static void latchIfDown(DigitalBinding binding) {
        if (physical(binding)) latched.add(key(binding));
    }

    static float[] axes() {
        ControlChairBindingsProfile binds = ControlChairBindingsStore.current();
        ControlChairAxis[] all = ControlChairAxis.values();
        float[] axes = new float[all.length];
        for (int i = 0; i < all.length; i++) {
            var axis = binds.axisBindings(all[i]);
            axes[i] = (down(axis.positive().buttonBinding()) ? 1 : 0) - (down(axis.negative().buttonBinding()) ? 1 : 0);
        }
        return axes;
    }

    static long buttons() {
        ControlChairBindingsProfile binds = ControlChairBindingsStore.current();
        long mask = 0;
        for (ControlChairButton button : ControlChairButton.values()) {
            var b = binds.buttonBindings(button);
            if (down(b.primary()) || down(b.secondary())) mask |= 1L << button.ordinal();
        }
        return mask;
    }

    private static boolean down(DigitalBinding binding) {
        boolean down = physical(binding);
        if (latched.isEmpty() || binding == null || !latched.contains(key(binding))) return down;
        if (!down) latched.remove(key(binding));
        return false;
    }

    private static long key(DigitalBinding binding) {
        return (long) binding.type().ordinal() << 32 | binding.code() & 0xFFFFFFFFL;
    }

    private static boolean physical(DigitalBinding binding) {
        if (binding == null || !binding.isBound()) return false;
        long window = Minecraft.getInstance().getWindow().getWindow();
        return switch (binding.type()) {
            case KEYBOARD_KEY -> InputConstants.isKeyDown(window, binding.code());
            case MOUSE_BUTTON -> GLFW.glfwGetMouseButton(window, binding.code()) == GLFW.GLFW_PRESS;
            default -> false;
        };
    }

    private ModuleInput() {}
}
