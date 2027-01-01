package dev.modernarsenal.weapons.navy;

import com.verr1.synaxis.foundation.cimulink.core.component.ComponentSchema;
import com.verr1.synaxis.foundation.cimulink.core.component.ComponentTypeId;
import com.verr1.synaxis.foundation.cimulink.core.signal.PortDef;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalType;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue;
import com.verr1.synaxis.foundation.cimulink.game.endpoint.EndpointId;
import dev.modernarsenal.synaxis.BlockPlantPort;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.List;

/**
 * {@code ping} sends a pulse when it goes on, {@code auto} one after another while it is on; {@code contact} picks one of {@code contacts}, 0 is the most dangerous.
 * Of that one: {@code kind} (0 torpedo, 1 someone's ping, 2 submarine, 3 ship, 4 own torpedo, -1 none), {@code azimuth}
 * from the bow (+ right, degrees), level world {@code direction}, {@code loudness} 0..1; and from the last ping, else
 * -1 or zeroes: {@code distance}, {@code depth}, world {@code position}. {@code torpedo}, {@code pinged}: heard now.
 * {@code charge}: energy, 0..1.
 */
final class SonarPort extends BlockPlantPort<SonarBlockEntity> {

    private static final class Memory {
        boolean ping, auto;
        int contact;
    }

    private static final ComponentTypeId TYPE = ComponentTypeId.of("modernarsenal:plant/sonar");
    private static final ComponentSchema SCHEMA = ComponentSchema.of(
            List.of(PortDef.input("ping", SignalType.BOOLEAN), PortDef.input("auto", SignalType.BOOLEAN), PortDef.input("contact", SignalType.REAL)),
            List.of(PortDef.output("contacts", SignalType.REAL), PortDef.output("torpedo", SignalType.BOOLEAN),
                    PortDef.output("pinged", SignalType.BOOLEAN), PortDef.output("kind", SignalType.REAL),
                    PortDef.output("azimuth", SignalType.REAL), PortDef.output("direction", SignalType.VEC3),
                    PortDef.output("loudness", SignalType.REAL), PortDef.output("distance", SignalType.REAL),
                    PortDef.output("depth", SignalType.REAL), PortDef.output("position", SignalType.VEC3),
                    PortDef.output("charge", SignalType.REAL)));

    private final Memory memory = memory(Memory::new);

    SonarPort(SonarBlockEntity sonar, EndpointId endpoint) {
        super(sonar, endpoint, "");
    }

    @Override
    public String deviceName() {
        return blockEntity.deviceName();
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
    public void applyInput(String name, SignalValue value) {
        if (name.equals("contact")) memory.contact = (int) real(value);
        if (name.equals("auto")) {
            boolean auto = bool(value);
            // a wire at rest leaves the key on the monitor alone
            if (auto != memory.auto) blockEntity.auto(auto);
            memory.auto = auto;
        }
        if (!name.equals("ping")) return;
        boolean on = bool(value);
        if (on && !memory.ping) blockEntity.ping();
        memory.ping = on;
    }

    @Override
    public SignalValue readOutput(String name) {
        List<SonarBlockEntity.Contact> all = blockEntity.contacts();
        SonarBlockEntity.Contact c = memory.contact >= 0 && memory.contact < all.size() ? all.get(memory.contact) : null;
        Vec3 echo = c == null ? null : c.echo;
        return switch (name) {
            case "charge" -> new SignalValue.Real(blockEntity.charge());
            case "contacts" -> new SignalValue.Real(all.size());
            case "torpedo" -> heard(all, SonarBlockEntity.Kind.TORPEDO);
            case "pinged" -> heard(all, SonarBlockEntity.Kind.PING);
            case "kind" -> new SignalValue.Real(c == null ? -1 : c.kind.ordinal());
            case "azimuth" -> new SignalValue.Real(c == null ? 0 : blockEntity.azimuth(c));
            case "direction" -> vector(c == null ? Vec3.ZERO : c.way);
            case "loudness" -> new SignalValue.Real(c == null ? 0 : c.loud);
            case "distance" -> new SignalValue.Real(echo == null ? -1 : echo.distanceTo(blockEntity.inWorld()));
            case "depth" -> new SignalValue.Real(echo == null ? -1 : c.depth);
            default -> vector(echo == null ? Vec3.ZERO : echo);
        };
    }

    private static SignalValue heard(List<SonarBlockEntity.Contact> all, SonarBlockEntity.Kind kind) {
        return new SignalValue.Bool(all.stream().anyMatch(c -> c.kind == kind));
    }

    private static SignalValue vector(Vec3 v) {
        return new SignalValue.Vec3(new Vector3d(v.x, v.y, v.z));
    }
}
