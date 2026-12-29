package dev.modernarsenal.armor.era;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.core.era.EraCells;
import dev.modernarsenal.core.era.EraShape;
import dev.modernarsenal.core.era.EraSpec;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.Locale;
import java.util.Optional;

/**
 * A reactive armour system as data ({@code data/<ns>/modernarsenal/era_preset/<id>.json}): the module's make, colour
 * With a {@code cell} it is a make to build modules of, not a finished one: the part's own size, shape and layers decide
 * how many cells of that size (mm) it holds, and each takes one {@link EraCellItem}. Without it the module is as given:
 * the older systems, kept for the vehicles that carry them. Looks:
 * the bolting tabs ({@code flange}, mm past each short end, as on a Kontakt-1 brick) and the {@code straps} of a soft packet. A new country's armour is a
 * new file, not new code or models.
 */
public record EraPreset(EraSpec spec, int colour, float flange, boolean straps, Optional<Cell> cell) {

    public record Cell(float width, float height) {

        static final Codec<Cell> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.FLOAT.fieldOf("width").forGetter(Cell::width),
                Codec.FLOAT.fieldOf("height").forGetter(Cell::height)
        ).apply(i, Cell::new));
    }

    /** The smallest side of a tile, mm; one that has just divided is half of it. */
    private static final float MIN_SIDE = 20;
    /** The least share of the depth its plates need. */
    private static final float MIN_GAP = 0.1F;
    /** The smallest side of a stand, mm. */
    private static final float MIN_STAND = 5;

    public static final ResourceKey<Registry<EraPreset>> KEY = ResourceKey.createRegistryKey(ModernArsenal.id("era_preset"));

    private static final Codec<EraSpec.Shape> SHAPE = Codec.STRING.xmap(
            n -> "wedge".equals(n) ? EraSpec.Shape.WEDGE : EraSpec.Shape.BOX, v -> v.name().toLowerCase(Locale.ROOT));

    /** Fields of a make of jets, apart as a codec group holds sixteen at most. */
    private record Jets(int chain, int tiers, float limit, float tandemLimit) {}

    private static final MapCodec<Jets> JETS = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.INT.optionalFieldOf("chain", 1).forGetter(Jets::chain),
            Codec.INT.optionalFieldOf("tiers", 1).forGetter(Jets::tiers),
            Codec.FLOAT.optionalFieldOf("limit", 1F).forGetter(Jets::limit),
            Codec.FLOAT.optionalFieldOf("tandem_limit", 1F).forGetter(Jets::tandemLimit)
    ).apply(i, Jets::new));

    private static final Codec<EraSpec> SPEC = RecordCodecBuilder.create(i -> i.group(
            Codec.FLOAT.fieldOf("width").forGetter(EraSpec::width),
            Codec.FLOAT.fieldOf("height").forGetter(EraSpec::height),
            Codec.FLOAT.fieldOf("depth").forGetter(EraSpec::depth),
            SHAPE.optionalFieldOf("shape", EraSpec.Shape.BOX).forGetter(EraSpec::shape),
            Codec.INT.optionalFieldOf("columns", 1).forGetter(EraSpec::columns),
            Codec.INT.optionalFieldOf("rows", 1).forGetter(EraSpec::rows),
            Codec.FLOAT.fieldOf("explosive").forGetter(EraSpec::explosive),
            Codec.INT.optionalFieldOf("plates", 1).forGetter(EraSpec::plates),
            Codec.FLOAT.optionalFieldOf("cover", 3F).forGetter(EraSpec::cover),
            Codec.BOOL.optionalFieldOf("cutting", false).forGetter(EraSpec::cutting),
            Codec.BOOL.optionalFieldOf("fragile", false).forGetter(EraSpec::fragile),
            Codec.FLOAT.optionalFieldOf("threshold", 40F).forGetter(EraSpec::threshold),
            Codec.FLOAT.optionalFieldOf("he_threshold", 15F).forGetter(EraSpec::heThreshold),
            Codec.FLOAT.optionalFieldOf("best_angle", 60F).forGetter(EraSpec::bestAngle),
            JETS.forGetter(s -> new Jets(s.chain(), s.tiers(), s.limit(), s.tandemLimit()))
    ).apply(i, (w, h, d, shape, columns, rows, explosive, plates, cover, cutting, fragile, threshold, he, angle, jets) ->
            new EraSpec(w, h, d, shape, columns, rows, explosive, plates, cover, cutting, fragile, threshold, he, angle, 1, 1, 1,
                    jets.chain, jets.tiers, jets.limit, jets.tandemLimit, Math.max(jets.chain, jets.tiers), 1, 1)));

    public static final Codec<EraPreset> CODEC = RecordCodecBuilder.create(i -> i.group(
            SPEC.fieldOf("element").forGetter(EraPreset::spec),
            Codec.STRING.xmap(s -> Integer.parseUnsignedInt(s.replace("#", ""), 16), c -> String.format("#%06X", c & 0xFFFFFF))
                    .optionalFieldOf("colour", 0x4E5B3C).forGetter(EraPreset::colour),
            Codec.FLOAT.optionalFieldOf("flange", 0F).forGetter(EraPreset::flange),
            Codec.BOOL.optionalFieldOf("straps", false).forGetter(EraPreset::straps),
            Cell.CODEC.optionalFieldOf("cell").forGetter(EraPreset::cell)
    ).apply(i, EraPreset::new));

    public static Optional<EraPreset> get(RegistryAccess access, @Nullable ResourceLocation id) {
        return id == null ? Optional.empty() : access.registry(KEY).map(r -> r.get(id));
    }

    /** The make of a module part; null for a stand or a preset that is gone. */
    public static @Nullable EraSpec spec(RegistryAccess access, EraPart part) {
        return get(access, part.preset).map(p -> p.fitted(part)).orElse(null);
    }

    private EraSpec fitted(EraPart part) {
        if (cell.isEmpty()) return spec;
        Vector3f mm = new Vector3f(part.size).mul(EraPartItem.MM_PER_BLOCK);
        Cell one = cell.get();
        double own = (double) mm.x * mm.y / (one.width * one.height);
        boolean divides = !part.fixed && part.tile.x > 0;
        int columns = divides ? EraSpec.tiles(part.size.x, part.tile.x) : part.columns > 0 ? part.columns : EraSpec.fitted(mm.x, one.width);
        int rows = divides ? EraSpec.tiles(part.size.y, part.tile.y) : part.rows > 0 ? part.rows : EraSpec.fitted(mm.y, one.height);
        return spec.fit(mm.x, mm.y, mm.z, EraShape.mean(part.slopeX, part.slopeY), part.layers, columns, rows,
                Math.max(own, Math.min(EraCells.MAX, own * part.joined)), own / (columns * rows));
    }

    /** The size a stretched module's tile divides at, blocks: its own, or the usual one of its make; if it does not divide, the size it has. */
    public static Vector3f tile(RegistryAccess access, EraPart part) {
        EraPreset preset = get(access, part.preset).orElseThrow();
        if (!part.fixed && part.tile.x > 0 || preset.cell.isEmpty()) return new Vector3f(part.tile);
        EraSpec spec = preset.fitted(part);
        if (part.fixed) return new Vector3f(part.size).div(spec.columns(), spec.rows(), part.layers);
        Cell one = preset.cell.get();
        return new Vector3f(one.width, one.height, preset.spec.depth()).div(EraPartItem.MM_PER_BLOCK)
                .max(new Vector3f(part.size).div(spec.columns(), spec.rows(), part.layers));
    }

    /** Divides a resized module anew: each way into as few tiles as leave none over the tile size. */
    public static void divide(RegistryAccess access, EraPart part) {
        if (part.fixed || part.stand()) return;
        part.tile.set(tile(access, part));
        part.columns = part.rows = 0;
        part.layers = EraSpec.tiles(part.size.z, part.tile.z);
    }

    /** Makes the module keep the cells it has, or divide at its tile size again. */
    public static void fix(RegistryAccess access, EraPart part, boolean fixed) {
        if (part.fixed == fixed) return;
        if (fixed) {
            EraSpec spec = get(access, part.preset).orElseThrow().fitted(part);
            part.tile.set(tile(access, part));
            part.columns = spec.columns();
            part.rows = spec.rows();
        }
        Vector3f now = tile(access, part);
        part.fixed = fixed;
        divide(access, part);
        if (fixed || buildable(access, part)) return;
        // too many tiles at the old size: it divides from the present one on
        part.tile.set(now);
        divide(access, part);
    }

    /** {@code tile} within what the make allows: a tile just divided must still be large enough to build. */
    public static Vector3f allowed(RegistryAccess access, EraPart part, Vector3f tile) {
        EraPreset preset = get(access, part.preset).orElseThrow();
        float side = MIN_SIDE / EraPartItem.MM_PER_BLOCK;
        return tile.max(new Vector3f(side, side, MIN_GAP * preset.spec.depth() / EraPartItem.MM_PER_BLOCK))
                .min(new Vector3f(EraWorkspace.RADIUS));
    }

    /** Whether the part's size may be changed: a stretched module's or a stand's. */
    public static boolean resizes(RegistryAccess access, EraPart part) {
        return part.stand() || stretches(access, part);
    }

    /** Whether the part is a module its owner may stretch. */
    public static boolean stretches(RegistryAccess access, EraPart part) {
        return get(access, part.preset).flatMap(EraPreset::cell).isPresent();
    }

    /**
     * Elements in the part, in {@link EraStock#UNIT}ths: a stretched module holds as many as its volume does, less its
     * spent cells; any other part is one item.
     */
    public static int units(RegistryAccess access, EraPart part) {
        EraPreset preset = get(access, part.preset).orElse(null);
        if (preset == null || preset.cell.isEmpty()) return EraStock.UNIT;
        EraSpec spec = preset.fitted(part);
        Cell one = preset.cell.get();
        double whole = (double) spec.width() * spec.height() * spec.depth() * EraShape.mean(part.slopeX, part.slopeY)
                / (one.width * one.height * preset.spec.depth());
        // rounded down, so that pieces are never worth more than the module they were split from
        return (int) Math.floor(whole * EraStock.UNIT * part.elementsLeft(spec) / (spec.cells() * part.layers) + 0.004);
    }

    /** Whether a stand's size, or a stretched module's size and layers, are ones it can be built with. */
    public static boolean buildable(RegistryAccess access, EraPart part) {
        if (part.stand()) {
            return part.size.isFinite() && part.size.get(part.size.minComponent()) >= MIN_STAND / EraPartItem.MM_PER_BLOCK - 1e-4F
                    && part.size.get(part.size.maxComponent()) <= EraWorkspace.RADIUS + 1e-3F;
        }
        EraPreset preset = get(access, part.preset).orElse(null);
        if (preset == null || !part.size.isFinite() || part.layers < 1) return false;
        Vector3f mm = new Vector3f(part.size).mul(EraPartItem.MM_PER_BLOCK);
        if (part.size.get(part.size.maxComponent()) > EraWorkspace.RADIUS + 1e-3F || preset.cell.isEmpty()) return false;
        // !(a <= b) also turns down NaN
        if (!(Math.abs(part.slopeX) + Math.abs(part.slopeY) <= EraShape.WEDGE + 1e-3F)) return false;
        if (!part.tile.isFinite() || Math.min(part.tile.x, Math.min(part.tile.y, part.tile.z)) <= 0 && part.tile.lengthSquared() > 0) return false;
        EraSpec spec = preset.fitted(part);
        if (Math.min(mm.x / spec.columns(), mm.y / spec.rows()) < MIN_SIDE / 2 - 0.5F) return false;
        float usual = preset.spec.depth() * part.layers;
        boolean sloped = part.slopeX != 0 || part.slopeY != 0;
        if (mm.z < usual * MIN_GAP / 2 * (sloped ? EraSpec.WEDGE_EDGE : 1) - 0.5F) return false;
        return (long) spec.columns() * spec.rows() * part.layers <= EraCells.MAX;
    }
}
