package dev.modernarsenal.optics.laser;

import com.verr1.synaxis.foundation.cimulink.core.component.ComponentSchema;
import com.verr1.synaxis.foundation.cimulink.core.component.ComponentTypeId;
import com.verr1.synaxis.foundation.cimulink.core.signal.PortDef;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalType;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue;
import com.verr1.synaxis.foundation.cimulink.game.endpoint.EndpointId;
import com.verr1.synaxis.foundation.ui.SynaxisUiText;
import com.verr1.synaxis.foundation.ui.UiSchema;
import dev.modernarsenal.offset.OffsetBlockEntity;
import dev.modernarsenal.optics.OpticsRegistries;
import dev.modernarsenal.optics.bus.PortRegistration;
import dev.modernarsenal.synaxis.BlockPlantPort;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.List;
import java.util.Optional;

/**
 * Notices lasers falling on its vehicle from the half of the world in front of it, sounds the alarm and remembers
 * where the last one came from for a while.
 */
public class LaserReceiverBlockEntity extends OffsetBlockEntity {

    /** Where a laser came from, in the world, and what for; {@code id} changes with every new threat. */
    public record Contact(Vec3 source, Lasers.Kind kind, long tick, int id) {}

    /** How long a contact is kept after its last beam, ticks. */
    public static final int HOLD = 100;
    /** A missile's beam outranks a rangefinder's for this long after it was last seen, ticks. */
    private static final int MISSILE_HOLD = 20;
    private static final int BEEP = 10;
    /** A beam from this far off the last one is another threat. */
    private static final double SAME_THREAT = Math.toRadians(15);

    private static int ids;

    private final PortRegistration port = new PortRegistration();
    private Contact contact;
    private long beeped = Long.MIN_VALUE / 2;

    public LaserReceiverBlockEntity(BlockPos pos, BlockState state) {
        super(OpticsRegistries.LASER_RECEIVER_BE.get(), pos, state);
    }

    @Override
    protected String defaultDeviceName() {
        return "LaserReceiver";
    }

    @Override
    protected void defineUi(UiSchema.Builder ui) {
        addDeviceNameUi(ui.page("settings", SynaxisUiText.text("common.page.settings"))
                .group("identity", SynaxisUiText.text("common.group.identity")));
    }

    /** The receiver in the world. */
    Vec3 inWorld() {
        SubLevel body = Sable.HELPER.getContaining(level, worldPosition);
        return body == null ? centerLocal() : body.logicalPose().transformPosition(centerLocal());
    }

    /** A world direction to the receiver's own frame: x to the right, y up, z back. */
    private Vector3f toOwn(Vec3 world) {
        Vector3f d = world.toVector3f();
        SubLevel body = Sable.HELPER.getContaining(level, worldPosition);
        if (body != null) new Quaternionf(body.logicalPose().orientation()).conjugate().transform(d);
        turn().conjugate().transform(d);
        return d.rotateY((float) Math.toRadians(facing().toYRot() - 180));
    }

    void lit(Vec3 source, Lasers.Kind kind) {
        Vec3 way = source.subtract(inWorld()).normalize();
        if (toOwn(way).z > 0) return;
        long now = level.getGameTime();
        Contact last = contact().orElse(null);
        if (last != null && last.kind().compareTo(kind) > 0 && now - last.tick() <= MISSILE_HOLD) return;
        boolean fresh = last == null || kind.compareTo(last.kind()) > 0
                || way.dot(last.source().subtract(inWorld()).normalize()) < Math.cos(SAME_THREAT);
        contact = new Contact(source, kind, now, fresh ? ++ids : last.id());
        if (fresh || now - beeped >= BEEP) {
            beeped = now;
            Vec3 at = inWorld();
            level.playSound(null, at.x, at.y, at.z, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 0.7F,
                    kind == Lasers.Kind.MISSILE ? 2.0F : 1.4F);
        }
    }

    /** The threat seen last, empty once it has been quiet for {@link #HOLD}. Server only. */
    public Optional<Contact> contact() {
        if (contact != null && level.getGameTime() - contact.tick() > HOLD) contact = null;
        return Optional.ofNullable(contact);
    }

    // --- lifecycle ---

    @Override
    protected void serverTick() {
        super.serverTick();
        Lasers.add(this);
        port.tick((ServerLevel) level, new Port(this, port.endpoint()));
    }

    @Override
    public void remove() {
        Lasers.remove(this);
        port.remove(level);
        super.remove();
    }

    @Override
    public void invalidate() {
        Lasers.remove(this);
        port.remove(level);
        super.invalidate();
    }

    /**
     * {@code alert}, {@code missile} (bool), {@code direction} to the source (world), {@code azimuth} (+ right) and
     * {@code elevation} (+ up) from the receiver's front, degrees, {@code age} of the last beam, ticks (-1 none).
     */
    private static final class Port extends BlockPlantPort<LaserReceiverBlockEntity> {

        private static final ComponentTypeId TYPE = ComponentTypeId.of("modernarsenal:plant/laser_receiver");
        private static final ComponentSchema SCHEMA = ComponentSchema.of(List.of(), List.of(
                PortDef.output("alert", SignalType.BOOLEAN), PortDef.output("missile", SignalType.BOOLEAN),
                PortDef.output("direction", SignalType.VEC3), PortDef.output("azimuth", SignalType.REAL),
                PortDef.output("elevation", SignalType.REAL), PortDef.output("age", SignalType.REAL)));

        Port(LaserReceiverBlockEntity receiver, EndpointId endpoint) {
            super(receiver, endpoint, "");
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
        public void applyInput(String name, SignalValue value) {}

        @Override
        public SignalValue readOutput(String name) {
            Contact c = blockEntity.contact().orElse(null);
            Vec3 way = c == null ? new Vec3(0, 0, 0) : c.source().subtract(blockEntity.inWorld()).normalize();
            Vector3f own = blockEntity.toOwn(way);
            return switch (name) {
                case "alert" -> new SignalValue.Bool(c != null);
                case "missile" -> new SignalValue.Bool(c != null && c.kind() == Lasers.Kind.MISSILE);
                case "direction" -> new SignalValue.Vec3(new Vector3d(way.x, way.y, way.z));
                case "azimuth" -> new SignalValue.Real(c == null ? 0 : Math.toDegrees(Math.atan2(own.x, -own.z)));
                case "elevation" -> new SignalValue.Real(c == null ? 0 : Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, own.y)))));
                default -> new SignalValue.Real(c == null ? -1 : blockEntity.level.getGameTime() - c.tick());
            };
        }
    }
}
