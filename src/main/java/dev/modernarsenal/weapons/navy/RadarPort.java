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

import java.util.ArrayList;
import java.util.List;

/**
 * {@code on} switches the radar when it changes; {@code contact} picks one of {@code contacts}, 0 is the one chosen on
 * the display, else the nearest. Of that one: {@code azimuth} from the bow mark (+ right, degrees), {@code distance}
 * (-1 without one), level world {@code direction}. A tracking radar adds {@code kind} (0 air, 1 ship, 2 ground, -1 none),
 * {@code height} over the radar, and in the world {@code position} and {@code velocity}, blocks a second. {@code charge}: energy, 0..1.
 */
final class RadarPort extends BlockPlantPort<RadarBlockEntity> {

    private static final class Memory {
        Boolean on;
        int contact;
    }

    private static final ComponentTypeId SEARCH = ComponentTypeId.of("modernarsenal:plant/radar_search");
    private static final ComponentTypeId TRACK = ComponentTypeId.of("modernarsenal:plant/radar_track");
    private static final ComponentSchema SEARCH_SCHEMA = schema(false), TRACK_SCHEMA = schema(true);

    private final Memory memory = memory(Memory::new);

    RadarPort(RadarBlockEntity radar, EndpointId endpoint) {
        super(radar, endpoint, "");
    }

    private static ComponentSchema schema(boolean tracks) {
        List<PortDef> out = new ArrayList<>(List.of(PortDef.output("radiates", SignalType.BOOLEAN), PortDef.output("contacts", SignalType.REAL),
                PortDef.output("azimuth", SignalType.REAL), PortDef.output("distance", SignalType.REAL), PortDef.output("direction", SignalType.VEC3), PortDef.output("charge", SignalType.REAL)));
        if (tracks) out.addAll(List.of(PortDef.output("kind", SignalType.REAL), PortDef.output("height", SignalType.REAL),
                PortDef.output("position", SignalType.VEC3), PortDef.output("velocity", SignalType.VEC3)));
        return ComponentSchema.of(List.of(PortDef.input("on", SignalType.BOOLEAN), PortDef.input("contact", SignalType.REAL)), List.copyOf(out));
    }

    @Override
    public String deviceName() {
        return blockEntity.deviceName();
    }

    @Override
    public ComponentTypeId componentType() {
        return blockEntity.tracks() ? TRACK : SEARCH;
    }

    @Override
    public ComponentSchema schema() {
        return blockEntity.tracks() ? TRACK_SCHEMA : SEARCH_SCHEMA;
    }

    @Override
    public void applyInput(String name, SignalValue value) {
        if (name.equals("contact")) memory.contact = (int) real(value);
        if (!name.equals("on")) return;
        boolean on = bool(value);
        // a wire that says nothing new leaves the switch to the display
        if (memory.on == null ? on : memory.on != on) blockEntity.turnOn(on);
        memory.on = on;
    }

    @Override
    public SignalValue readOutput(String name) {
        List<RadarBlockEntity.Contact> all = blockEntity.contacts();
        RadarBlockEntity.Contact c = memory.contact >= 0 && memory.contact < all.size() ? all.get(memory.contact) : null;
        Vec3 from = blockEntity.inWorld();
        return switch (name) {
            case "radiates" -> new SignalValue.Bool(blockEntity.on());
            case "charge" -> new SignalValue.Real(blockEntity.charge());
            case "contacts" -> new SignalValue.Real(all.size());
            case "azimuth" -> new SignalValue.Real(c == null ? 0 : blockEntity.azimuth(c.at));
            case "distance" -> new SignalValue.Real(c == null ? -1 : c.at.distanceTo(from));
            case "direction" -> vector(c == null ? Vec3.ZERO : c.at.subtract(from).multiply(1, 0, 1).normalize());
            case "kind" -> new SignalValue.Real(c == null ? -1 : c.kind.ordinal());
            case "height" -> new SignalValue.Real(c == null ? 0 : c.at.y - from.y);
            case "position" -> vector(c == null ? Vec3.ZERO : c.at);
            default -> vector(c == null ? Vec3.ZERO : c.velocity);
        };
    }

    static SignalValue vector(Vec3 v) {
        return new SignalValue.Vec3(new Vector3d(v.x, v.y, v.z));
    }
}
