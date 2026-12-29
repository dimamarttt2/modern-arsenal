package dev.modernarsenal.mount;

import com.verr1.synaxis.foundation.cimulink.core.component.ComponentSchema;
import com.verr1.synaxis.foundation.cimulink.core.component.ComponentTypeId;
import com.verr1.synaxis.foundation.cimulink.core.signal.PortDef;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalType;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue;
import com.verr1.synaxis.foundation.cimulink.game.endpoint.EndpointId;
import dev.modernarsenal.synaxis.BlockPlantPort;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.joml.Vector3f;

import java.util.List;

/**
 * The mount on the bus. In: {@code yaw} (+ right) and {@code pitch} (+ up) to go to, degrees from its front, or
 * {@code direction}, a world direction held while it is written. Out: {@code yaw_now} and {@code pitch_now}; Synaxis wants every
 * port name once. {@code fire} is the trigger of a cannon the mount holds itself.
 */
final class MountPort extends BlockPlantPort<BlockEntity> {

    private static final ComponentTypeId TYPE = ComponentTypeId.of("modernarsenal:plant/mount");
    private static final ComponentSchema SCHEMA = ComponentSchema.of(
            List.of(PortDef.input("yaw", SignalType.REAL), PortDef.input("pitch", SignalType.REAL), PortDef.input("direction", SignalType.VEC3),
                    PortDef.input("fire", SignalType.BOOLEAN), PortDef.input("yaw_lock", SignalType.BOOLEAN), PortDef.input("pitch_lock", SignalType.BOOLEAN)),
            List.of(PortDef.output("yaw_now", SignalType.REAL), PortDef.output("pitch_now", SignalType.REAL),
                    PortDef.output("yaw_speed", SignalType.REAL), PortDef.output("pitch_speed", SignalType.REAL),
                    PortDef.output("yaw_locked", SignalType.BOOLEAN), PortDef.output("pitch_locked", SignalType.BOOLEAN),
                    PortDef.output("assembled", SignalType.BOOLEAN)));

    private final Mount mount;
    private final String name;

    MountPort(BlockEntity host, Mount mount, EndpointId endpoint, String name) {
        super(host, endpoint, name);
        this.mount = mount;
        this.name = name;
    }

    @Override
    public String deviceName() {
        return name;
    }

    @Override
    public ComponentTypeId componentType() {
        return TYPE;
    }

    @Override
    public ComponentSchema schema() {
        return SCHEMA;
    }

    @Override
    public void applyInput(String port, SignalValue value) {
        if (port.equals("fire")) {
            if (bool(value)) mount.fire();
        } else if (port.endsWith("_lock")) {
            mount.setLocked(axis(port), bool(value));
        } else if (value instanceof SignalValue.Real real && Double.isFinite(real.value())) {
            mount.setTarget(axis(port), (float) real.value());
        } else if (value instanceof SignalValue.Vec3 v) {
            Vector3f way = new Vector3f((float) v.x(), (float) v.y(), (float) v.z());
            if (!way.isFinite() || way.lengthSquared() < 1.0e-9F) return;
            mount.lay(true, null, way, true, Float.MAX_VALUE, true);
            mount.lay(false, null, way, true, Float.MAX_VALUE, true);
        }
    }

    @Override
    public SignalValue readOutput(String port) {
        return switch (port) {
            case "yaw_now" -> new SignalValue.Real(Mth.wrapDegrees(mount.yaw(1)));
            case "pitch_now" -> new SignalValue.Real(mount.pitch(1));
            case "yaw_speed", "pitch_speed" -> new SignalValue.Real(mount.speed(axis(port)));
            case "yaw_locked", "pitch_locked" -> new SignalValue.Bool(mount.locked(axis(port)));
            case "assembled" -> new SignalValue.Bool(mount.assembled());
            default -> null;
        };
    }

    private static int axis(String port) {
        return port.startsWith("yaw") ? 0 : 1;
    }
}
