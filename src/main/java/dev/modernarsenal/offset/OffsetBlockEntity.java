package dev.modernarsenal.offset;

import com.verr1.synaxis.foundation.blockentity.OnPhysicsBodyBlockEntity;
import com.verr1.synaxis.foundation.state.StateSchema;
import dev.modernarsenal.solid.Pose;
import dev.modernarsenal.solid.Solid;
import dev.modernarsenal.solid.SolidOwner;
import dev.modernarsenal.solid.SolidParts;
import dev.modernarsenal.solid.Solids;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * A small part drawn away from its block by an offset in 1/16 steps (up to 10 blocks per axis), like Vestalihy's
 * modules, and turned about its centre. The adjuster tool moves and turns it; both are in the block space of the body
 * it stands on.
 * A Synaxis block: it has a device name and settings, and may put a port on the bus.
 */
public abstract class OffsetBlockEntity extends OnPhysicsBodyBlockEntity implements SolidOwner {

    public static final int MAX_OFFSET = 160;

    /** Bullet damage a part takes before it breaks: a module or a gun is not knocked out like earth. */
    public static final float INTEGRITY = 200;

    private float wear;
    /** The block whose texture covers the part's paint, as a copycat takes one; null keeps its own. */
    private BlockState material;

    /** Loaded on the client, for the adjuster to pick through walls. */
    private static final Set<OffsetBlockEntity> CLIENT_LOADED = Collections.newSetFromMap(new WeakHashMap<>());

    /** What a part rides: a turret mount turning it about its axes without a body of its own. */
    public interface Carrier extends Pose {

        boolean gone();
    }

    private Carrier carrier;

    private int offsetX;
    private int offsetY;
    private int offsetZ;
    private final Quaternionf turn = new Quaternionf();

    private final Solids solid = new Solids(this, () -> List.of(new Solids.Piece(solids(), rides() ? carrier : null)));

    protected OffsetBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public static Set<OffsetBlockEntity> clientLoaded() {
        return CLIENT_LOADED;
    }

    public int offsetX() {
        return offsetX;
    }

    public int offsetY() {
        return offsetY;
    }

    public int offsetZ() {
        return offsetZ;
    }

    /** Takes the part along with a carrier, or lets it go with null; the carrier says so every tick. */
    public void ride(Carrier carrier) {
        this.carrier = carrier;
    }

    private boolean rides() {
        if (carrier != null && carrier.gone()) carrier = null;
        return carrier != null;
    }

    /** The offset set with the adjuster, in blocks: where the part is while its carrier stands at zero. */
    public Vec3 restOffset() {
        return new Vec3(offsetX / 16.0, offsetY / 16.0, offsetZ / 16.0);
    }

    /** The rotation set with the adjuster. */
    public Quaternionf restTurn() {
        return new Quaternionf(turn);
    }

    /** An offset at rest as its carrier holds it now. */
    public Vec3 carried(Vec3 rest, float partialTick) {
        if (!rides()) return rest;
        Vec3 centre = Vec3.atCenterOf(worldPosition);
        return carrier.move(centre.add(rest), partialTick).subtract(centre);
    }

    /** A rotation at rest as its carrier holds it now. */
    public Quaternionf carried(Quaternionf rest, float partialTick) {
        return rides() ? carrier.turn(partialTick).mul(rest) : rest;
    }

    /** Offset from the block centre, in blocks. */
    public Vec3 offset() {
        return offset(1);
    }

    public Vec3 offset(float partialTick) {
        return carried(restOffset(), partialTick);
    }

    /** Centre of the part in the body's block space. */
    public Vec3 centerLocal() {
        return centerLocal(1);
    }

    public Vec3 centerLocal(float partialTick) {
        return Vec3.atCenterOf(worldPosition).add(offset(partialTick));
    }

    /** The part's rotation about its centre, on top of its facing. */
    public Quaternionf turn() {
        return turn(1);
    }

    public Quaternionf turn(float partialTick) {
        return carried(restTurn(), partialTick);
    }

    /** A vector from the part's centre, turned with the part. */
    public Vec3 turned(Vec3 v) {
        Vector3f t = turn().transform(new Vector3f((float) v.x, (float) v.y, (float) v.z));
        return new Vec3(t.x, t.y, t.z);
    }

    public Direction facing() {
        return getBlockState().getValue(OffsetBlock.FACING);
    }

    /** The part's shapes at rest, for its collision. */
    protected List<Solid> solids() {
        return getBlockState().getBlock() instanceof OffsetBlock block
                ? List.of(new Solid(block.partShape(getBlockState(), this), restTurn(), restOffset())) : List.of();
    }

    @Override
    public Solids solid() {
        return solid;
    }

    /** What the part holds, handed to the player when it is taken off a contraption. */
    public List<ItemStack> contents() {
        return List.of();
    }

    /** Writes an offset into saved block entity data, clamped like {@link #setOffset}. */
    public static void writeOffset(CompoundTag tag, int x, int y, int z) {
        tag.putInt("offsetX", Mth.clamp(x, -MAX_OFFSET, MAX_OFFSET));
        tag.putInt("offsetY", Mth.clamp(y, -MAX_OFFSET, MAX_OFFSET));
        tag.putInt("offsetZ", Mth.clamp(z, -MAX_OFFSET, MAX_OFFSET));
    }

    /** Writes a rotation into saved block entity data. */
    public static void writeTurn(CompoundTag tag, Quaternionf turn) {
        if (Math.abs(turn.w) > 0.99999F) {
            tag.remove("turn");
            return;
        }
        ListTag list = new ListTag();
        for (float v : new float[] {turn.x, turn.y, turn.z, turn.w}) list.add(FloatTag.valueOf(v));
        tag.put("turn", list);
    }

    public void setPose(int x, int y, int z, Quaternionf rotation) {
        turn.set(rotation).normalize();
        setOffset(x, y, z);
    }

    public void setOffset(int x, int y, int z) {
        offsetX = Mth.clamp(x, -MAX_OFFSET, MAX_OFFSET);
        offsetY = Mth.clamp(y, -MAX_OFFSET, MAX_OFFSET);
        offsetZ = Mth.clamp(z, -MAX_OFFSET, MAX_OFFSET);
        setChanged();
        if (level != null && !level.isClientSide) sendData();
    }

    @Override
    protected void defineBodyState(StateSchema.Builder builder) {}

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && level.isClientSide) CLIENT_LOADED.add(this);
        SolidParts.track(this);
    }

    @Override
    public void invalidate() {
        CLIENT_LOADED.remove(this);
        solid.release();
        super.invalidate();
    }

    /** Takes a hit of {@code damage}; the part breaks, dropping itself, once worn through. Server only. */
    public void wear(float damage) {
        if (level == null || level.isClientSide || damage <= 0) return;
        wear += damage;
        setChanged();
        if (wear >= INTEGRITY) level.destroyBlock(worldPosition, true);
    }

    public float integrity() {
        return Math.max(0, INTEGRITY - wear);
    }

    public BlockState material() {
        return material;
    }

    /** Covers the paint with a block's texture, or takes it off with null. */
    public void setMaterial(BlockState material) {
        this.material = material;
        setChanged();
        if (level != null && !level.isClientSide) sendData();
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        writeOffset(tag, offsetX, offsetY, offsetZ);
        writeTurn(tag, turn);
        if (wear > 0) tag.putFloat("wear", wear);
        if (material != null) tag.put("material", NbtUtils.writeBlockState(material));
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        offsetX = tag.getInt("offsetX");
        offsetY = tag.getInt("offsetY");
        offsetZ = tag.getInt("offsetZ");
        ListTag q = tag.getList("turn", Tag.TAG_FLOAT);
        if (q.size() == 4) turn.set(q.getFloat(0), q.getFloat(1), q.getFloat(2), q.getFloat(3)).normalize();
        else turn.identity();
        wear = tag.getFloat("wear");
        material = tag.contains("material")
                ? NbtUtils.readBlockState(registries.lookupOrThrow(Registries.BLOCK), tag.getCompound("material")) : null;
    }
}
