package dev.modernarsenal.weapons.navy;

import com.verr1.synaxis.foundation.ui.SynaxisUiText;
import com.verr1.synaxis.foundation.ui.UiSchema;
import dev.modernarsenal.offset.OffsetBlockEntity;
import dev.modernarsenal.optics.bus.PortRegistration;
import dev.modernarsenal.optics.net.LoaderPacket;
import dev.modernarsenal.weapons.atgm.Atgm;
import dev.modernarsenal.weapons.atgm.Torpedo;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Listens all round for what makes noise in the water: that gives a bearing and betrays nothing. A ping finds silent
 * hulls too, with their distance and depth, and every other sonar in twice its reach hears where it came from.
 */
public class SonarBlockEntity extends OffsetBlockEntity {

    /** In the order of danger. */
    public enum Kind { TORPEDO, PING, SUBMARINE, SHIP, OWN_TORPEDO }

    /** Something heard; {@code echo} is where the last ping found it, null when none did or it is too old. */
    public static final class Contact {

        final int id;
        Kind kind;
        /** Level direction to it in the world, 0..1 how loud it is, when it was heard. */
        Vec3 way;
        double loud;
        long tick;
        Vec3 echo;
        double depth;
        long echoed;

        private Contact(int id) {
            this.id = id;
        }
    }

    public static final double PING_RANGE = 320;
    public static final int PING_PAUSE = 60, ECHO_KEPT = 160;
    private static final int LISTEN = 5, KEPT = 40, WATCHED = 40;
    /** Noise: blocks a hull is heard at when it barely moves, more for each block a second, and never more than. */
    private static final double HUM = 48, SPEED_NOISE = 14, MOST = 400;
    /** Slower is silent, blocks a second; one already heard fades out later, so that it does not flicker. */
    private static final double SILENT = 0.6, FADES = 0.25;
    private static final double TORPEDO_NOISE = 300;
    /** The own ship's noise: deaf by this much at {@code DEAF_SPEED} blocks a second. */
    private static final double DEAF = 0.75, DEAF_SPEED = 16;

    private static final Set<SonarBlockEntity> ALL = Collections.newSetFromMap(new WeakHashMap<>());

    private final PortRegistration port = new PortRegistration();
    private final Map<UUID, Contact> contacts = new HashMap<>();
    private final Map<ServerPlayer, Long> watching = new WeakHashMap<>();
    private int ids;
    private long pinged = Long.MIN_VALUE / 2, alarmed = Long.MIN_VALUE / 2;

    public SonarBlockEntity(BlockPos pos, BlockState state) {
        super(Navy.SONAR_BE.get(), pos, state);
    }

    @Override
    protected String defaultDeviceName() {
        return "Sonar";
    }

    @Override
    protected void defineUi(UiSchema.Builder ui) {
        addDeviceNameUi(ui.page("settings", SynaxisUiText.text("common.page.settings"))
                .group("identity", SynaxisUiText.text("common.group.identity")));
    }

    @Override
    public boolean canPlayerUse(Player player) {
        return super.canPlayerUse(player) || LoaderPacket.near(player, worldPosition);
    }

    private SubLevel body() {
        return Sable.HELPER.getContaining(level, worldPosition);
    }

    private UUID own() {
        SubLevel body = body();
        return body == null ? null : body.getUniqueId();
    }

    Vec3 inWorld() {
        SubLevel body = body();
        return body == null ? centerLocal() : body.logicalPose().transformPosition(centerLocal());
    }

    /** Where the bow mark looks, degrees clockwise from north. */
    double heading() {
        Vector3f bow = turn().transform(facing().step());
        SubLevel body = body();
        if (body != null) new Quaternionf(body.logicalPose().orientation()).transform(bow);
        return bearing(new Vec3(bow));
    }

    private static double bearing(Vec3 way) {
        return Math.toDegrees(Math.atan2(way.x, -way.z));
    }

    /** From the bow, + to the right, -180..180. */
    double azimuth(Contact contact) {
        return fromBow(contact.way);
    }

    double azimuth(Vec3 point) {
        return fromBow(point.subtract(inWorld()));
    }

    private double fromBow(Vec3 way) {
        return Math.IEEEremainder(bearing(way) - heading(), 360);
    }

    boolean works() {
        return Water.at(level, inWorld());
    }

    /** Ticks until the next ping. */
    int pause() {
        return (int) Math.max(0, pinged + PING_PAUSE - level.getGameTime());
    }

    /** The most dangerous first, then the loudest. */
    List<Contact> contacts() {
        return contacts.values().stream().sorted(Comparator.<Contact, Kind>comparing(c -> c.kind)
                .thenComparing(c -> -c.loud).thenComparing(c -> c.id)).toList();
    }

    // --- listening ---

    private Contact hear(UUID source, Kind kind, Vec3 at, Vec3 from, double loud) {
        Contact c = contacts.computeIfAbsent(source, u -> new Contact(++ids));
        c.kind = kind;
        c.way = at.subtract(from).multiply(1, 0, 1).normalize();
        c.loud = loud;
        c.tick = level.getGameTime();
        return c;
    }

    private static Kind kind(Hulls.Hull hull) {
        return hull.depth() > 0.5 ? Kind.SUBMARINE : Kind.SHIP;
    }

    private void listen(ServerLevel level, Vec3 at) {
        SubLevel body = body();
        double speed = body == null ? 0 : Hulls.speed(body);
        double hearing = 1 - DEAF * Math.min(1, speed / DEAF_SPEED);
        for (Hulls.Hull hull : Hulls.near(level, at, MOST * hearing, own())) {
            if (hull.speed() < (contacts.containsKey(hull.body().getUniqueId()) ? FADES : SILENT)) continue;
            double size = Math.clamp(hull.box().getSize() / 10, 0.5, 2);
            double range = Math.min(MOST, (HUM + SPEED_NOISE * hull.speed()) * size) * hearing;
            double distance = hull.mark().distanceTo(at);
            if (distance < range && Water.open(level, at, hull)) hear(hull.body().getUniqueId(), kind(hull), hull.mark(), at, 1 - distance / range);
        }
        for (Torpedo torpedo : torpedoes(level, at, TORPEDO_NOISE * hearing)) {
            double range = TORPEDO_NOISE * hearing, distance = torpedo.position().distanceTo(at);
            if (distance < range && Water.open(level, at, torpedo.position())) {
                hear(torpedo.getUUID(), kind(torpedo), torpedo.position(), at, 1 - distance / range);
            }
        }
    }

    private List<Torpedo> torpedoes(ServerLevel level, Vec3 at, double range) {
        return level.getEntities(Atgm.TORPEDO.get(), AABB.ofSize(at, 2 * range, 2 * range, 2 * range),
                t -> t.isAlive() && Water.at(level, t.position()));
    }

    private Kind kind(Torpedo torpedo) {
        SubLevel body = body();
        return body != null && SubLevelHelper.getConnectedChain(body).stream()
                .anyMatch(b -> torpedo.from(b.getUniqueId())) ? Kind.OWN_TORPEDO : Kind.TORPEDO;
    }

    // --- the ping ---

    /** Sends a pulse; false while the last one is still ringing or the dome is dry. */
    public boolean ping() {
        if (!(level instanceof ServerLevel server) || pause() > 0 || !works()) return false;
        pinged = level.getGameTime();
        Vec3 at = inWorld();
        for (Hulls.Hull hull : Hulls.near(server, at, PING_RANGE, own())) {
            if (Water.open(level, at, hull)) echo(hull.body().getUniqueId(), kind(hull), hull.mark(), at);
        }
        for (Torpedo torpedo : torpedoes(server, at, PING_RANGE / 2)) {
            if (torpedo.position().distanceTo(at) < PING_RANGE / 2 && Water.open(level, at, torpedo.position())) {
                echo(torpedo.getUUID(), kind(torpedo), torpedo.position(), at);
            }
        }
        sound(at, SoundEvents.AMETHYST_BLOCK_RESONATE, 8, 0.6f);
        UUID own = own(), source = own != null ? own : new UUID(worldPosition.asLong(), 0);
        for (SonarBlockEntity other : List.copyOf(ALL)) {
            if (other != this && other.level == level && !other.isRemoved()) other.pingedBy(source, at);
        }
        return true;
    }

    private void echo(UUID source, Kind kind, Vec3 mark, Vec3 at) {
        Contact c = hear(source, kind, mark, at, Math.max(0, 1 - mark.distanceTo(at) / PING_RANGE));
        c.echo = mark;
        c.depth = Water.surface(level, mark) - mark.y;
        c.echoed = level.getGameTime();
    }

    private void pingedBy(UUID source, Vec3 from) {
        Vec3 at = inWorld();
        SubLevel body = body();
        if (from.distanceTo(at) > 2 * PING_RANGE || !works() || body != null && Hulls.joined(body, source) || !Water.open(level, at, from)) return;
        // apart from the hull's own noise: a pinging ship is both
        hear(new UUID(~source.getMostSignificantBits(), source.getLeastSignificantBits()), Kind.PING, from, at, 1 - from.distanceTo(at) / (2 * PING_RANGE));
        sound(at, SoundEvents.AMETHYST_BLOCK_RESONATE, 1, 0.9f);
    }

    private void sound(Vec3 at, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.BLOCKS, volume, pitch);
    }

    // --- the display ---

    void show(ServerPlayer player) {
        watching.put(player, level.getGameTime());
        PacketDistributor.sendToPlayer(player, SonarView.of(this, true));
    }

    void watched(ServerPlayer player) {
        watching.put(player, level.getGameTime());
    }

    // --- lifecycle ---

    @Override
    protected void serverTick() {
        super.serverTick();
        ALL.add(this);
        long now = level.getGameTime();
        contacts.values().removeIf(c -> now - c.tick > (c.echo != null ? ECHO_KEPT : KEPT));
        for (Contact c : contacts.values()) if (c.echo != null && now - c.echoed > ECHO_KEPT) c.echo = null;
        if ((now + worldPosition.asLong()) % LISTEN == 0) {
            if (works()) listen((ServerLevel) level, inWorld());
            if (now - alarmed >= 20 && contacts.values().stream().anyMatch(c -> c.kind == Kind.TORPEDO)) {
                alarmed = now;
                sound(inWorld(), SoundEvents.NOTE_BLOCK_BIT.value(), 1.5f, 1.8f);
            }
            watching.values().removeIf(tick -> now - tick > WATCHED);
            if (!watching.isEmpty()) {
                SonarView view = SonarView.of(this, false);
                watching.keySet().forEach(p -> PacketDistributor.sendToPlayer(p, view));
            }
        }
        port.tick((ServerLevel) level, new SonarPort(this, port.endpoint()));
    }

    @Override
    public void remove() {
        ALL.remove(this);
        port.remove(level);
        super.remove();
    }

    @Override
    public void invalidate() {
        ALL.remove(this);
        port.remove(level);
        super.invalidate();
    }
}
