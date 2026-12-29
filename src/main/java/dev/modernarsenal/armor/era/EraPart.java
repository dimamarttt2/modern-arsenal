package dev.modernarsenal.armor.era;

import dev.modernarsenal.core.era.EraCells;
import dev.modernarsenal.core.era.EraPanels;
import dev.modernarsenal.core.era.EraShape;
import dev.modernarsenal.core.era.EraSpec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * One reactive armour module or stand held by an ERA node: a turned box or wedge in the node's block space (blocks, from
 * the node block's corner), free of the grid. A module has a preset; each of its cells goes off once, and a broken cover
 * knocks the whole module out. A stand only carries modules. Any part may be covered with a block's texture, for the
 * look only.
 */
public final class EraPart {

    /** A module or a plate with bolting strips at its ends; the box and wedge stands are no longer made, but placed ones stay. */
    public enum Kind { ELEMENT, STAND, WEDGE_STAND, MOUNT }

    /** Groups one within another that a part is saved with. */
    private static final int MAX_NESTED = 16;

    public final UUID id;
    public final Kind kind;
    /** The element's preset; null for a stand. */
    @Nullable
    public final ResourceLocation preset;
    public final Vector3f centre;
    public final Quaternionf rotation;
    /** Full sizes in blocks: x along the module, y across, z along its normal. */
    public final Vector3f size;
    /** Elements one behind another in each cell of a stretched module. */
    public int layers = 1;
    /** How a stretched module's front slopes ({@link EraShape}); the older ones have their shape from the preset. */
    public float slopeX;
    public float slopeY;
    /** The most a stretched module's tile grows to before it divides in two, blocks; zero until it is first resized. */
    public final Vector3f tile = new Vector3f();
    /** Cells of a module without a tile size yet, or of a {@link #fixed} one; 0 for as many as fill it. */
    public int columns;
    public int rows;
    /** Whether the module keeps its cells and layers whatever its size, rather than dividing at its tile size. */
    public boolean fixed;
    /** The groups the part is in, each within the one before it; empty when it stands alone. */
    public List<UUID> groups = List.of();
    /** Area of the joined modules of its make over its own; the node counts it. */
    public float joined = 1;
    /** Elements gone off ({@link EraCells}). */
    public long spent;
    /** Whether the elements were taken out by hand: the base stays clean, to be filled again. */
    public boolean emptied;
    /** Power the cover has taken from bullets, fragments, blast and rounds that did not set a cell off. */
    public float damage;
    /** The block whose texture covers the part, as on a gun; null keeps the preset's colour. */
    @Nullable
    public BlockState material;
    /** Whether the cover's texture frames each tile on its own instead of going on over the parts beside. */
    public boolean apart;
    /** The panel the part's cover is laid on, by axis; the node measures it ({@link EraNodeBlockEntity#panels}). */
    public EraPanels.Run @Nullable [] runs;

    public EraPart(UUID id, Kind kind, @Nullable ResourceLocation preset, Vector3f centre, Quaternionf rotation,
                   Vector3f size, long spent, float damage) {
        this.id = id;
        this.kind = kind;
        this.preset = preset;
        this.centre = centre;
        this.rotation = rotation;
        this.size = size;
        this.spent = spent;
        this.damage = damage;
    }

    /** The same part under another id (a copy); {@code id} the same gives a snapshot. */
    public EraPart copy(UUID id) {
        EraPart copy = new EraPart(id, kind, preset, new Vector3f(centre), new Quaternionf(rotation), new Vector3f(size),
                spent, damage);
        copy.material = material;
        copy.apart = apart;
        copy.build(this);
        copy.groups = groups;
        copy.emptied = emptied;
        copy.joined = joined;
        return copy;
    }

    /** The part's shape; {@code spec} is its preset (null for a stand or an unknown preset). */
    public EraShape shape(@Nullable EraSpec spec) {
        Vector3f half = new Vector3f(size).mul(0.5F);
        if (kind == Kind.WEDGE_STAND) return new EraShape(centre, rotation, half, -EraShape.WEDGE, 0, 1, 1);
        if (spec == null) return EraShape.box(centre, rotation, half);
        boolean own = slopeX != 0 || slopeY != 0;
        float x = own ? slopeX : spec.shape() == EraSpec.Shape.WEDGE ? -EraShape.WEDGE : 0;
        return new EraShape(centre, rotation, half, x, slopeY, spec.columns(), spec.rows());
    }

    /** Layers left in a cell. */
    public int layersLeft(int cell, @Nullable EraSpec spec) {
        return layers - EraCells.spentLayers(spent, cell, spec == null ? 1 : spec.cells(), layers);
    }

    /** Elements left to go off. */
    public int elementsLeft(@Nullable EraSpec spec) {
        return EraCells.left(spent, spec == null ? 1 : spec.cells(), layers);
    }

    /** Whether nothing is left to go off. */
    public boolean dead(@Nullable EraSpec spec) {
        return !stand() && elementsLeft(spec) == 0;
    }

    /** Whether nothing at all is left of the part: a light one goes off with its case. */
    public boolean gone(@Nullable EraSpec spec) {
        return kind == Kind.ELEMENT && (spec == null || dead(spec) && spec.fragile() && !emptied);
    }

    /** Takes the size, layers, shape and tile of {@code other}. */
    public void build(EraPart other) {
        size.set(other.size);
        layers = other.layers;
        slopeX = other.slopeX;
        slopeY = other.slopeY;
        columns = other.columns;
        rows = other.rows;
        fixed = other.fixed;
        tile.set(other.tile);
    }

    /** Whether the two are built alike: size, layers, shape and tile. */
    public boolean sameBuild(EraPart other) {
        return size.equals(other.size, 1e-4F) && layers == other.layers && slopeX == other.slopeX
                && slopeY == other.slopeY && columns == other.columns && rows == other.rows && fixed == other.fixed
                && tile.equals(other.tile, 1e-4F);
    }

    /** The id the {@code cell} of module {@code id} has once it is split off, the same on both sides. */
    public static UUID pieceId(UUID id, int cell) {
        return UUID.nameUUIDFromBytes((id + ":" + cell).getBytes(StandardCharsets.UTF_8));
    }

    /** Tiles the module can come apart into: its cells, each layer on its own unless the front slopes. */
    public int pieces(EraSpec spec) {
        return spec.cells() * (sloped(shape(spec)) ? 1 : layers);
    }

    private static boolean sloped(EraShape shape) {
        return shape.slopeX() != 0 || shape.slopeY() != 0;
    }

    /** The tile, as {@link #piece} counts them, that a point (block space) of {@code cell} lies in. */
    public int pieceAt(EraSpec spec, int cell, double x, double y, double z) {
        EraShape shape = shape(spec);
        if (sloped(shape)) return cell;
        double deep = shape.toLocal(new Vector3d(x, y, z)).z / size.z + 0.5;
        return Math.clamp((int) (deep * layers), 0, layers - 1) * spec.cells() + cell;
    }

    /**
     * One tile of the module as a module of its own, grouped with the others, looking and worn as it does here. The
     * cells of the innermost layer come first.
     */
    public EraPart piece(EraSpec spec, int index) {
        EraShape shape = shape(spec);
        int cell = index % spec.cells(), layer = index / spec.cells();
        int split = sloped(shape) ? 1 : layers;
        int columns = spec.columns(), rows = spec.rows();
        float u = (2 * (cell % columns) + 1F) / columns - 1;
        float v = (2 * (cell / columns) + 1F) / rows - 1;
        float mean = EraShape.mean(shape.slopeX(), shape.slopeY()) + shape.slopeX() * u + shape.slopeY() * v;
        float x = shape.slopeX() / columns, y = shape.slopeY() / rows;
        float deep = mean + Math.abs(x) + Math.abs(y);
        Vector3f middle = shape.cellMiddle(cell);
        middle.z = split > 1 ? size.z * ((layer + 0.5F) / split - 0.5F) : size.z * (deep - 1) / 2;
        int left = layersLeft(cell, spec);
        EraPart piece = new EraPart(pieceId(id, index), kind, preset, shape.world(middle), new Quaternionf(rotation),
                new Vector3f(size.x / columns, size.y / rows, size.z * deep / split),
                split > 1 ? layer < left ? 0 : 1 : EraCells.spend(0, 0, 1, layers, layers - left), damage);
        piece.layers = layers / split;
        piece.slopeX = x / deep;
        piece.slopeY = y / deep;
        piece.tile.set(tile.x, tile.y, tile.z * deep);
        piece.fixed = fixed;
        if (fixed || tile.x == 0) piece.columns = piece.rows = 1;
        piece.material = material;
        piece.apart = apart;
        piece.emptied = emptied;
        piece.groups = new ArrayList<>(groups);
        piece.groups.add(id);
        piece.joined = joined * columns * rows;
        return piece;
    }

    /** Whether the two are pieces of one joined module lying side by side: a round sets off one of them, not both. */
    boolean beside(EraPart other) {
        if (groups.isEmpty() || other.groups.isEmpty() || !groups.getFirst().equals(other.groups.getFirst()) || !Objects.equals(preset, other.preset)) return false;
        Vector3f apart = other.rotation.transformInverse(new Vector3f(centre).sub(other.centre));
        return Math.abs(apart.z) < (size.z + other.size.z) / 4;
    }

    /** What the part is a tile of: its innermost group, or itself. */
    UUID module() {
        return groups.isEmpty() ? id : groups.getLast();
    }

    public boolean stand() {
        return kind != Kind.ELEMENT;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", id);
        tag.putString("kind", kind.name());
        if (preset != null) tag.putString("preset", preset.toString());
        tag.put("centre", floats(centre.x, centre.y, centre.z));
        tag.put("rotation", floats(rotation.x, rotation.y, rotation.z, rotation.w));
        tag.put("size", floats(size.x, size.y, size.z));
        if (spent != 0) tag.putLong("spent", spent);
        if (layers != 1) tag.putInt("layers", layers);
        if (slopeX != 0) tag.putFloat("slope_x", slopeX);
        if (slopeY != 0) tag.putFloat("slope_y", slopeY);
        if (columns != 0) tag.putInt("columns", columns);
        if (rows != 0) tag.putInt("rows", rows);
        if (fixed) tag.putBoolean("fixed", true);
        if (tile.x != 0) tag.put("tile", floats(tile.x, tile.y, tile.z));
        if (!groups.isEmpty()) {
            ListTag list = new ListTag();
            for (UUID group : groups) list.add(NbtUtils.createUUID(group));
            tag.put("groups", list);
        }
        if (emptied) tag.putBoolean("emptied", true);
        if (damage > 0) tag.putFloat("damage", damage);
        if (material != null) tag.put("material", NbtUtils.writeBlockState(material));
        if (apart) tag.putBoolean("apart", true);
        return tag;
    }

    public static @Nullable EraPart load(CompoundTag tag) {
        float[] c = floats(tag, "centre", 3);
        float[] r = floats(tag, "rotation", 4);
        float[] s = floats(tag, "size", 3);
        if (c == null || r == null || s == null || !tag.hasUUID("id")) return null;
        Kind kind = switch (tag.getString("kind")) {
            case "STAND" -> Kind.STAND;
            case "WEDGE_STAND" -> Kind.WEDGE_STAND;
            case "MOUNT" -> Kind.MOUNT;
            default -> Kind.ELEMENT;
        };
        ResourceLocation preset = tag.contains("preset") ? ResourceLocation.tryParse(tag.getString("preset")) : null;
        if (kind == Kind.ELEMENT && preset == null) return null;
        EraPart part = new EraPart(tag.getUUID("id"), kind, preset, new Vector3f(c[0], c[1], c[2]),
                new Quaternionf(r[0], r[1], r[2], r[3]).normalize(), new Vector3f(s[0], s[1], s[2]),
                tag.getTagType("spent") == Tag.TAG_BYTE ? (tag.getBoolean("spent") ? -1L : 0) : tag.getLong("spent"),
                tag.getFloat("damage"));
        part.layers = Math.max(1, tag.getInt("layers"));
        part.slopeX = tag.getBoolean("wedge") ? -EraShape.WEDGE : tag.getFloat("slope_x");
        part.slopeY = tag.getFloat("slope_y");
        part.columns = Math.max(0, tag.getInt("columns"));
        part.rows = Math.max(0, tag.getInt("rows"));
        part.fixed = tag.getBoolean("fixed");
        part.emptied = tag.getBoolean("emptied");
        float[] tile = floats(tag, "tile", 3);
        if (tile != null) part.tile.set(tile);
        if (tag.hasUUID("group")) part.groups = List.of(tag.getUUID("group"));
        ListTag groups = tag.getList("groups", Tag.TAG_INT_ARRAY);
        if (!groups.isEmpty()) part.groups = groups.stream().limit(MAX_NESTED).map(NbtUtils::loadUUID).toList();
        part.apart = tag.getBoolean("apart");
        if (tag.contains("material", Tag.TAG_COMPOUND)) {
            BlockState material = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), tag.getCompound("material"));
            part.material = material.isAir() ? null : material;
        }
        return part;
    }

    private static ListTag floats(float... values) {
        ListTag list = new ListTag();
        for (float v : values) list.add(FloatTag.valueOf(v));
        return list;
    }

    private static float @Nullable [] floats(CompoundTag tag, String key, int n) {
        ListTag list = tag.getList(key, Tag.TAG_FLOAT);
        if (list.size() != n) return null;
        float[] out = new float[n];
        for (int i = 0; i < n; i++) out[i] = list.getFloat(i);
        return out;
    }
}
