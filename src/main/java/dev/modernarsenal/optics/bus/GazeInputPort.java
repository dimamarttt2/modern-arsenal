package dev.modernarsenal.optics.bus;

import com.verr1.synaxis.foundation.blockentity.OnPhysicsBodyBlockEntity;
import com.verr1.synaxis.foundation.cimulink.core.component.ComponentSchema;
import com.verr1.synaxis.foundation.cimulink.core.component.ComponentTypeId;
import com.verr1.synaxis.foundation.cimulink.core.signal.PortDef;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalType;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue;
import com.verr1.synaxis.foundation.cimulink.game.endpoint.EndpointId;
import com.verr1.synaxis.foundation.input.ControlChairButton;
import dev.modernarsenal.optics.block.SightBlockEntity;
import dev.modernarsenal.synaxis.BlockPlantPort;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The operator's controls while looking through a sight, on the Synaxis bus, with the control chair's port names:
 * {@code used}, the aim signal {@code x_pos x_neg y_pos y_neg} (0..1, held until the barrel reaches the gaze), the axes
 * {@code rx ly} (roll, thrust) and the buttons {@code b0..b31}, plus the gaze in world space. All zero while nobody
 * looks.
 */
public abstract class GazeInputPort<T extends OnPhysicsBodyBlockEntity> extends BlockPlantPort<T> {

    /** Halves of the aim axes: gaze axis 0 is x, 1 is y. */
    private static final String[][] AIM = {{"x_pos", "x_neg"}, {"y_pos", "y_neg"}};
    /** Plain axes, by gaze axis index. */
    private static final String[] AXES = {null, null, "rx", "ly"};

    protected GazeInputPort(T blockEntity, EndpointId endpointId) {
        super(blockEntity, endpointId, "");
    }

    /** The gaze this port reports, if someone is looking right now. */
    protected abstract Optional<SightBlockEntity.Gaze> gaze();

    /** Outputs of a subclass beyond the controls; null for an unknown name. */
    protected SignalValue extra(String name) {
        return null;
    }

    protected static List<PortDef> controls() {
        List<PortDef> outputs = new ArrayList<>();
        outputs.add(PortDef.output("used", SignalType.BOOLEAN));
        for (String[] aim : AIM) for (String half : aim) outputs.add(PortDef.output(half, SignalType.REAL));
        for (String axis : AXES) if (axis != null) outputs.add(PortDef.output(axis, SignalType.REAL));
        outputs.add(PortDef.output("gaze", SignalType.VEC3));
        for (ControlChairButton button : ControlChairButton.values()) {
            outputs.add(PortDef.output(button.serializedName(), SignalType.BOOLEAN));
        }
        return outputs;
    }

    protected static ComponentSchema schema(List<PortDef> outputs) {
        return ComponentSchema.of(List.of(), outputs);
    }

    protected static ComponentTypeId type(String id) {
        return ComponentTypeId.of(id);
    }

    @Override
    public String deviceName() {
        return blockEntity.deviceName();
    }

    @Override
    public void applyInput(String name, SignalValue value) {}

    @Override
    public SignalValue readOutput(String name) {
        SignalValue own = extra(name);
        if (own != null) return own;
        Optional<SightBlockEntity.Gaze> gaze = gaze();
        if (name.equals("used")) return new SignalValue.Bool(gaze.isPresent());
        if (name.equals("gaze")) {
            return new SignalValue.Vec3(gaze.map(g -> new Vector3d(g.direction())).orElseGet(Vector3d::new));
        }
        for (int i = 0; i < AIM.length; i++) {
            for (int sign = 0; sign < 2; sign++) {
                if (!name.equals(AIM[i][sign])) continue;
                int axis = i;
                double v = gaze.map(g -> (double) g.axes()[axis]).orElse(0.0);
                return new SignalValue.Real(Math.max(0, sign == 0 ? v : -v));
            }
        }
        for (int i = 0; i < AXES.length; i++) {
            int axis = i;
            if (name.equals(AXES[i])) return new SignalValue.Real(gaze.map(g -> (double) g.axes()[axis]).orElse(0.0));
        }
        for (ControlChairButton button : ControlChairButton.values()) {
            if (name.equals(button.serializedName())) {
                return new SignalValue.Bool(gaze.map(g -> (g.buttons() >>> button.ordinal() & 1L) != 0).orElse(false));
            }
        }
        return new SignalValue.Real(0);
    }
}
