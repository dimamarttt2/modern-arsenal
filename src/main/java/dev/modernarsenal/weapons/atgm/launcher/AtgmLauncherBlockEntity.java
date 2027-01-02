package dev.modernarsenal.weapons.atgm.launcher;

import java.util.UUID;
import java.util.Optional;
import dev.modernarsenal.weapons.atgm.AtgmScript;
import dev.modernarsenal.optics.bus.PortRegistration;
import dev.modernarsenal.weapons.WeaponsRegistries;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import dev.modernarsenal.offset.Assembly;
import dev.modernarsenal.offset.OffsetBlock;
import dev.modernarsenal.offset.OffsetBlockEntity;
import dev.modernarsenal.weapons.atgm.Atgm;
import dev.modernarsenal.weapons.navy.Water;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.modernarsenal.solid.Solid;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * A bundle of single tubes: one missile a tube, the last loaded fired first, each from its own muzzle as the part's pose and Sable body stand now. A tube block is a bundle of one that takes any
 * number of others. Mounts grouped by the connector fire in turns and count as one.
 */
public class AtgmLauncherBlockEntity extends OffsetBlockEntity implements Assembly {

    /** Ticks between two launches. */
    private static final int COOLDOWN = 20;
    /** Spacing of newly added tubes, 1/16. */
    private static final int SPACING = 8;

    /** A tube of a bundle: its kind and pose in the bundle's frame. */
    private record Tube(AtgmTubeBlock kind, int x, int y, int z, Quaternionf turn) {}

    private final List<Tube> bundle = new ArrayList<>();
    final Rounds items = new Rounds();
    /** The tubes joined; null once the bundle changed. */
    private VoxelShape shape;

    /** The other mounts of this one's group. */
    private final Set<BlockPos> mates = new LinkedHashSet<>();
    private long lastLaunch;
    private long nextLaunch;
    private boolean powered;
    private final PortRegistration port = new PortRegistration();

    public AtgmLauncherBlockEntity(BlockPos pos, BlockState state) {
        super(AtgmLaunchers.LAUNCHER_BE.get(), pos, state);
        bundle.add(new Tube((AtgmTubeBlock) state.getBlock(), 0, 0, 0, new Quaternionf()));
    }

    /** A slot a tube. */
    final class Rounds extends ItemStackHandler {

        /** To the bundle's size, keeping what is loaded. */
        private void fit() {
            NonNullList<ItemStack> old = stacks;
            stacks = NonNullList.withSize(bundle.size(), ItemStack.EMPTY);
            for (int i = 0; i < Math.min(old.size(), stacks.size()); i++) stacks.set(i, old.get(i));
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return takes(slot, stack);
        }

        @Override
        public int getSlotLimit(int slot) {
            return 1;
        }

        @Override
        protected void onContentsChanged(int slot) {
            changed();
        }
    }

    private int capacity() {
        return bundle.size();
    }

    private boolean takes(int slot, ItemStack stack) {
        return slot < capacity() && bundle.get(slot).kind.takes(stack);
    }

    /** Whether some tube is for this kind of missile. */
    boolean accepts(ItemStack stack) {
        for (int i = 0; i < capacity(); i++) if (takes(i, stack)) return true;
        return false;
    }

    /** Adds a tube beside the others, the pack growing as a square: right and up. False past where a part may be moved. */
    public boolean addTube(AtgmTubeBlock kind) {
        int widest = Math.max(kind.width(), bundle.stream().mapToInt(t -> t.kind.width()).max().orElse(0));
        int spacing = widest > SPACING ? widest + 2 : SPACING;
        Vec3 right = Vec3.atLowerCornerOf(facing().getClockWise().getNormal());
        for (int slot = 0; ; slot++) {
            // shell s of the square: up its right column, then along its top row
            int s = (int) Math.sqrt(slot), at = slot - s * s;
            int column = at < s ? s : at - s, row = Math.min(at, s);
            if (s * spacing > MAX_OFFSET) return false;
            int x = (int) right.x * column * spacing, y = row * spacing, z = (int) right.z * column * spacing;
            boolean taken = bundle.stream().anyMatch(t -> Math.abs(t.x - x) < spacing - 2
                    && Math.abs(t.y - y) < spacing - 2 && Math.abs(t.z - z) < spacing - 2);
            if (taken) continue;
            bundle.add(new Tube(kind, x, y, z, new Quaternionf()));
            items.fit();
            changed();
            return true;
        }
    }

    /** Takes a tube out of the bundle with its missile; the base tube stays, the last one goes in its stead. */
    List<ItemStack> removeTube(int tube) {
        if (bundle.size() < 2) return List.of();
        int at = tube > 0 && tube < bundle.size() ? tube : bundle.size() - 1;
        List<ItemStack> out = new ArrayList<>();
        out.add(new ItemStack(bundle.get(at).kind));
        if (!items.getStackInSlot(at).isEmpty()) out.add(items.getStackInSlot(at));
        for (int i = at; i < bundle.size() - 1; i++) items.setStackInSlot(i, items.getStackInSlot(i + 1));
        items.setStackInSlot(bundle.size() - 1, ItemStack.EMPTY);
        bundle.remove(at);
        items.fit();
        changed();
        return out;
    }

    /** The tube a ray in world space meets first, -1 for none. */
    int tubeAt(Vec3 from, Vec3 to) {
        SubLevel body = Sable.HELPER.getContaining(level, worldPosition);
        if (body != null) {
            from = body.logicalPose().transformPositionInverse(from);
            to = body.logicalPose().transformPositionInverse(to);
        }
        Vec3 centre = centerLocal();
        Vec3 a = rotate(turn().conjugate(), from.subtract(centre));
        Vec3 b = rotate(turn().conjugate(), to.subtract(centre));
        int best = -1;
        double nearest = Double.MAX_VALUE;
        for (int i = 0; i < bundle.size(); i++) {
            Tube tube = bundle.get(i);
            Vec3 at = blocks(tube);
            Quaternionf back = new Quaternionf(tube.turn).conjugate();
            Vec3 start = rotate(back, a.subtract(at));
            for (AABB box : boxes(i)) {
                var hit = box.clip(start, rotate(back, b.subtract(at)));
                if (hit.isPresent() && hit.get().distanceToSqr(start) < nearest) {
                    nearest = hit.get().distanceToSqr(start);
                    best = i;
                }
            }
        }
        return best;
    }

    private static Vec3 rotate(Quaternionf turn, Vec3 v) {
        Vector3f t = turn.transform(v.toVector3f());
        return new Vec3(t.x, t.y, t.z);
    }

    private static Vec3 blocks(Tube tube) {
        return new Vec3(tube.x / 16.0, tube.y / 16.0, tube.z / 16.0);
    }

    VoxelShape shape() {
        if (shape == null) shape = AtgmTubeBlock.shape(this);
        return shape;
    }

    /** Each tube by itself: as one shape a turned tube would be the box around it. */
    @Override
    protected List<Solid> solids() {
        List<Solid> tubes = new ArrayList<>();
        for (int i = 0; i < count(); i++) {
            Vec3 at = blocks(bundle.get(i));
            Vector3f moved = restTurn().transform(new Vector3f((float) at.x, (float) at.y, (float) at.z));
            tubes.add(new Solid(bundle.get(i).kind.partShape(tubeState(i)), restTurn().mul(turnOf(i)),
                    restOffset().add(moved.x, moved.y, moved.z)));
        }
        return tubes;
    }

    /** How far the tubes reach from the base one, blocks. */
    public double spread() {
        return bundle.stream().mapToDouble(t -> blocks(t).length()).max().orElse(0);
    }

    /** The block state whose model draws tube {@code i}. */
    public BlockState tubeState(int i) {
        AtgmTubeBlock kind = bundle.get(i).kind;
        return kind.defaultBlockState().setValue(OffsetBlock.FACING, facing())
                .setValue(AtgmTubeBlock.LOADED, items.getStackInSlot(i).isEmpty() ? 0 : 1);
    }

    @Override
    public int count() {
        return bundle.size();
    }

    @Override
    public int[] at(int piece) {
        Tube tube = bundle.get(piece);
        return new int[]{tube.x, tube.y, tube.z};
    }

    @Override
    public Quaternionf turnOf(int piece) {
        return new Quaternionf(bundle.get(piece).turn);
    }

    @Override
    public List<AABB> boxes(int piece) {
        AtgmTubeBlock kind = bundle.get(piece).kind;
        return kind.partShape(tubeState(piece)).toAabbs().stream().map(box -> box.move(-0.5, -0.5, -0.5)).toList();
    }

    @Override
    public void setPiece(int piece, int x, int y, int z, Quaternionf turn) {
        if (piece < 0 || piece >= bundle.size()) return;
        bundle.set(piece, new Tube(bundle.get(piece).kind, Math.clamp(x, -MAX_OFFSET, MAX_OFFSET),
                Math.clamp(y, -MAX_OFFSET, MAX_OFFSET), Math.clamp(z, -MAX_OFFSET, MAX_OFFSET), new Quaternionf(turn).normalize()));
        changed();
    }

    /** This mount and the others of its group that are there and count it as theirs. */
    private List<AtgmLauncherBlockEntity> group() {
        List<AtgmLauncherBlockEntity> group = new ArrayList<>();
        group.add(this);
        for (BlockPos pos : mates) {
            if (level != null && level.getBlockEntity(pos) instanceof AtgmLauncherBlockEntity mate
                    && mate.mates.contains(worldPosition)) group.add(mate);
        }
        return group;
    }

    public List<BlockPos> groupPositions() {
        return group().stream().map(AtgmLauncherBlockEntity::getBlockPos).toList();
    }

    /**
     * Takes {@code other} into this mount's group, or out of it when it is there already. True when now in.
     */
    public boolean toggleGroup(AtgmLauncherBlockEntity other) {
        boolean in = group().contains(other);
        other.leaveGroup();
        if (in) return false;
        List<AtgmLauncherBlockEntity> group = group();
        group.add(other);
        regroup(group);
        return true;
    }

    private void leaveGroup() {
        List<AtgmLauncherBlockEntity> rest = group();
        rest.remove(this);
        regroup(rest);
        mates.clear();
        changed();
    }

    private static void regroup(List<AtgmLauncherBlockEntity> group) {
        for (AtgmLauncherBlockEntity mount : group) {
            mount.mates.clear();
            for (AtgmLauncherBlockEntity mate : group) if (mate != mount) mount.mates.add(mate.worldPosition);
            mount.changed();
        }
    }

    /** The group's positions in saved block entity data, moved with a schematic. */
    public static void remapLinks(CompoundTag tag, java.util.function.LongFunction<Long> map) {
        if (!tag.contains("mates")) return;
        tag.putLongArray("mates", Arrays.stream(tag.getLongArray("mates")).mapToObj(map::apply).filter(Objects::nonNull)
                .mapToLong(Long::longValue).toArray());
    }

    /** Puts one missile into the first empty tube that takes it; false when there is none. */
    public boolean load(ItemStack missile) {
        for (int i = 0; i < capacity(); i++) {
            if (items.getStackInSlot(i).isEmpty() && takes(i, missile)) {
                items.setStackInSlot(i, missile);
                return true;
            }
        }
        return false;
    }

    /** Takes the last loaded missile out. */
    public ItemStack unload() {
        for (int i = capacity() - 1; i >= 0; i--) {
            if (!items.getStackInSlot(i).isEmpty()) return items.extractItem(i, 1, false);
        }
        return ItemStack.EMPTY;
    }

    private int ownLoaded() {
        int n = 0;
        for (int i = 0; i < capacity(); i++) if (!items.getStackInSlot(i).isEmpty()) n++;
        return n;
    }

    /** Loaded tubes of the whole group. */
    public int loaded() {
        return group().stream().mapToInt(AtgmLauncherBlockEntity::ownLoaded).sum();
    }

    public int tubes() {
        return group().stream().mapToInt(AtgmLauncherBlockEntity::capacity).sum();
    }

    @Override
    public List<ItemStack> contents() {
        List<ItemStack> out = new ArrayList<>();
        for (int i = 1; i < bundle.size(); i++) out.add(new ItemStack(bundle.get(i).kind));
        for (int i = 0; i < capacity(); i++) if (!items.getStackInSlot(i).isEmpty()) out.add(items.getStackInSlot(i));
        return out;
    }

    /**
     * Launches a missile, guided by the nearest channel it is linked to; a group takes turns, the
     * mount that fired longest ago first. False while empty or reloading between launches.
     */
    public boolean fire() {
        return fire(null);
    }

    /** As {@link #fire()}, guided by {@code channel}; null for the nearest one. */
    public boolean fire(BlockPos channel) {
        if (!(level instanceof ServerLevel server) || server.getGameTime() < nextLaunch) return false;
        List<AtgmLauncherBlockEntity> group = group();
        boolean fired = group.stream().sorted(Comparator.comparingLong(mount -> mount.lastLaunch))
                .anyMatch(mount -> mount.launch(server, channel));
        if (!fired) return false;
        for (AtgmLauncherBlockEntity mount : group) mount.nextLaunch = server.getGameTime() + COOLDOWN;
        return true;
    }

    /** Sets off the remote-fused torpedoes this group has in the water. */
    public boolean detonate() {
        return level instanceof ServerLevel server && AtgmScript.detonate(server, groupPositions());
    }

    /** A missile is loaded and the launch cooldown is over. */
    public boolean ready() {
        return level != null && level.getGameTime() >= nextLaunch && loaded() > 0;
    }

    @Override
    public void tick() {
        super.tick();
        if (level instanceof ServerLevel server) port.tick(server, new LauncherPort(this, port.endpoint()));
    }

    @Override
    public void remove() {
        port.remove(level);
        super.remove();
    }

    @Override
    public void invalidate() {
        port.remove(level);
        super.invalidate();
    }

    /** The missile that would leave next, empty when none is loaded. */
    public ItemStack next() {
        for (AtgmLauncherBlockEntity mount : group().stream().sorted(Comparator.comparingLong(m -> m.lastLaunch)).toList()) {
            for (int i = mount.capacity() - 1; i >= 0; i--) if (!mount.items.getStackInSlot(i).isEmpty()) return mount.items.getStackInSlot(i);
        }
        return ItemStack.EMPTY;
    }

    private boolean launch(ServerLevel server, BlockPos channel) {
        for (int i = capacity() - 1; i >= 0; i--) {
            ItemStack missile = items.getStackInSlot(i);
            if (missile.isEmpty()) continue;
            Vec3[] muzzle = muzzle(server, i);
            Optional<UUID> launched = Atgm.launch(server, muzzle[0], muzzle[1], missile, channel, muzzle[2]);
            if (launched.isEmpty()) return false;
            AtgmScript.launchedFrom(server, launched.get(), groupPositions());
            if (Atgm.typeOf(missile).filter(t -> t.torpedo() != null).isPresent()) airBlast(server, muzzle[0], muzzle[1]);
            else backblast(server, muzzle[0], muzzle[1]);
            items.setStackInSlot(i, ItemStack.EMPTY);
            lastLaunch = server.getGameTime();
            return true;
        }
        return false;
    }

    /** The launch bang, smoke out of both ends of the tube. */
    private static void backblast(ServerLevel level, Vec3 muzzle, Vec3 dir) {
        level.playSound(null, muzzle.x, muzzle.y, muzzle.z, WeaponsRegistries.ATGM_LAUNCH.get(), SoundSource.BLOCKS,
                4F, 0.95F + level.random.nextFloat() * 0.1F);
        puff(level, ParticleTypes.FLAME, muzzle.subtract(dir.scale(2.6)), dir.scale(-1), 16, 0.5);
        puff(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, muzzle.subtract(dir.scale(3)), dir.scale(-1), 14, 0.35);
        puff(level, ParticleTypes.CLOUD, muzzle, dir, 12, 0.3);
    }

    /** A torpedo is pushed out with air. */
    private static void airBlast(ServerLevel level, Vec3 muzzle, Vec3 dir) {
        level.playSound(null, muzzle.x, muzzle.y, muzzle.z, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 3, 0.5f);
        boolean wet = Water.at(level, muzzle);
        puff(level, wet ? ParticleTypes.BUBBLE : ParticleTypes.CLOUD, muzzle, dir, 24, 0.4);
    }

    private static void puff(ServerLevel level, ParticleOptions kind, Vec3 at, Vec3 dir, int count, double speed) {
        for (int i = 0; i < count; i++) {
            Vec3 v = dir.scale(speed * (0.2 + level.random.nextDouble())).add((level.random.nextDouble() - 0.5) * 0.12,
                    (level.random.nextDouble() - 0.5) * 0.12, (level.random.nextDouble() - 0.5) * 0.12);
            // count 0: the offsets are the particle's velocity
            level.sendParticles(kind, at.x, at.y, at.z, 0, v.x, v.y, v.z, 1);
        }
    }

    /** The way its first tube points in the world. */
    public Vec3 axis(ServerLevel level) {
        return muzzle(level, 0)[1].normalize();
    }

    void redstone(boolean on) {
        if (on && !powered) fire();
        powered = on;
    }

    /** Tube {@code i}'s muzzle point and direction in the world, and the point in the block's own space. */
    private Vec3[] muzzle(ServerLevel server, int i) {
        Vec3 ahead = Vec3.atLowerCornerOf(facing().getNormal());
        Vec3 right = Vec3.atLowerCornerOf(facing().getClockWise().getNormal());
        Tube tube = bundle.get(i);
        Vec3 at = tube.kind.muzzle();
        Vec3 local = right.scale(at.x).add(0, at.y, 0).add(ahead.scale(at.z));
        local = blocks(tube).add(rotate(tube.turn, local));
        ahead = rotate(tube.turn, ahead);
        Vec3 point = centerLocal().add(turned(local));
        Vec3 forward = turned(ahead);
        SubLevel body = Sable.HELPER.getContaining(server, worldPosition);
        if (body == null) return new Vec3[]{point, forward, point};
        Vec3 from = body.logicalPose().transformPosition(point);
        return new Vec3[]{from, body.logicalPose().transformPosition(point.add(forward)).subtract(from), point};
    }

    private void changed() {
        shape = null;
        setChanged();
        if (level == null || level.isClientSide) return;
        BlockState state = getBlockState();
        int shown = items.getStackInSlot(0).isEmpty() ? 0 : 1;
        if (state.getValue(AtgmTubeBlock.LOADED) != shown) level.setBlock(worldPosition, state.setValue(AtgmTubeBlock.LOADED, shown), 3);
        sendData();
    }

    void dropContents() {
        if (level == null) return;
        leaveGroup();
        for (ItemStack stack : contents()) {
            Containers.dropItemStack(level, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), stack);
        }
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.put("tubes", items.serializeNBT(registries));
        if (!mates.isEmpty()) tag.putLongArray("mates", mates.stream().mapToLong(BlockPos::asLong).toArray());
        tag.putLong("lastLaunch", lastLaunch);
        ListTag list = new ListTag();
        for (Tube tube : bundle) {
            CompoundTag entry = new CompoundTag();
            entry.putString("kind", BuiltInRegistries.BLOCK.getKey(tube.kind).toString());
            entry.putInt("x", tube.x);
            entry.putInt("y", tube.y);
            entry.putInt("z", tube.z);
            writeTurn(entry, tube.turn);
            list.add(entry);
        }
        tag.put(Assembly.TAG, list);
        tag.putBoolean("powered", powered);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        items.deserializeNBT(registries, tag.getCompound("tubes"));
        mates.clear();
        for (long mate : tag.getLongArray("mates")) mates.add(BlockPos.of(mate));
        lastLaunch = tag.getLong("lastLaunch");
        ListTag list = tag.getList(Assembly.TAG, Tag.TAG_COMPOUND);
        if (!list.isEmpty()) {
            bundle.clear();
            for (int i = 0; i < list.size(); i++) {
                CompoundTag entry = list.getCompound(i);
                if (!(BuiltInRegistries.BLOCK.get(ResourceLocation.parse(entry.getString("kind"))) instanceof AtgmTubeBlock kind)) continue;
                Quaternionf turn = new Quaternionf();
                ListTag q = entry.getList("turn", Tag.TAG_FLOAT);
                if (q.size() == 4) turn.set(q.getFloat(0), q.getFloat(1), q.getFloat(2), q.getFloat(3)).normalize();
                bundle.add(new Tube(kind, entry.getInt("x"), entry.getInt("y"), entry.getInt("z"), turn));
            }
            if (bundle.isEmpty()) bundle.add(new Tube((AtgmTubeBlock) getBlockState().getBlock(), 0, 0, 0, new Quaternionf()));
        }
        items.fit();
        shape = null;
        powered = tag.getBoolean("powered");
    }
}
