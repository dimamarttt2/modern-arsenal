package dev.modernarsenal.armor.era;

import dev.modernarsenal.armor.ArmorRegistries;
import dev.modernarsenal.offset.CoverBlock;
import dev.modernarsenal.core.era.EraCells;
import dev.modernarsenal.core.era.EraSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * A node's workspace: the box around it where its modules and stands may go, and the edits a player makes there. Out
 * of creative, a new part takes its item from the inventory and a part taken off whole gives it back; a stretched module
 * takes and gives elements by its volume ({@link EraStock}).
 */
public final class EraWorkspace {

    /** Blocks from the node's centre to the workspace's side. */
    public static final int RADIUS = 8;
    /** How far from the node a player may edit it. */
    public static final double REACH = 16;

    /** The workspace in the node's block space. */
    public static AABB box() {
        return new AABB(0.5, 0.5, 0.5, 0.5, 0.5, 0.5).inflate(RADIUS);
    }

    public static boolean inside(Vector3f centre) {
        return box().contains(centre.x, centre.y, centre.z);
    }

    public static boolean inReach(Player player, EraNodeBlockEntity node) {
        return player.getEyePosition().distanceTo(node.toWorld(new Vec3(0.5, 0.5, 0.5))) <= REACH;
    }

    /**
     * A batch from the editor: {@code parts} are moved or rebuilt (known ids) or added (new ids), {@code removed} are
     * deleted, {@code reloaded} get new elements in their spent cells; {@code split} modules first fall into pieces;
     * the elements of {@code taken} go to the inventory, a creative player's too, and their cases stay to be reloaded.
     * Whatever breaks the rules is skipped; the clients are told the result either way.
     */
    public static void apply(ServerPlayer player, EraNodeBlockEntity node, List<EraPart> parts, List<UUID> removed,
                             List<UUID> reloaded, List<UUID> split, List<UUID> taken) {
        if (!inReach(player, node)) return;
        Level level = player.level();
        for (UUID id : split) node.split(id);
        for (UUID id : removed) {
            node.find(id).ifPresent(part -> {
                node.editable().remove(part);
                refund(player, part);
            });
        }
        for (UUID id : taken) {
            node.find(id).ifPresent(part -> empty(player, part));
        }
        for (EraPart edit : parts) {
            if (!edit.centre.isFinite() || !inside(edit.centre) || !Float.isFinite(edit.rotation.lengthSquared())) continue;
            Quaternionf rotation = new Quaternionf(edit.rotation).normalize();
            EraPart known = node.find(edit.id).orElse(null);
            if (known != null) {
                if (!known.sameBuild(edit) && !rebuild(player, known, edit)) continue;
                known.centre.set(edit.centre);
                known.rotation.set(rotation);
                known.groups = edit.groups;
                if (!Objects.equals(known.material, edit.material) && canPaint(player, node, edit.material)) {
                    known.material = edit.material;
                }
                known.apart = edit.apart;
                continue;
            }
            Vector3f size = size(level, edit);
            if (size == null) continue;
            EraPart part = new EraPart(edit.id, edit.kind, edit.preset, new Vector3f(edit.centre), rotation, size, 0, 0);
            if (EraPreset.stretches(level.registryAccess(), edit)) {
                part.build(edit);
                // an undone removal comes back as worn as it was, and is paid for as such
                part.spent = edit.spent;
                part.emptied = edit.emptied;
                part.damage = Math.max(0, edit.damage);
            }
            part.groups = edit.groups;
            if (!pay(player, part)) continue;
            if (canPaint(player, node, edit.material)) part.material = edit.material;
            part.apart = edit.apart;
            node.editable().add(part);
        }
        for (UUID id : reloaded) node.find(id).ifPresent(part -> reload(player, part));
        node.commit();
    }

    /**
     * Gives the module the build of {@code edit}; false, leaving it be, if it cannot be built so or the
     * elements are short.
     */
    private static boolean rebuild(ServerPlayer player, EraPart part, EraPart edit) {
        Level level = player.level();
        if (part.stand()) {
            if (!EraPreset.buildable(level.registryAccess(), edit)) return false;
            part.size.set(edit.size);
            return true;
        }
        if (!EraPreset.stretches(level.registryAccess(), part)) return true;
        EraPart now = part.copy(part.id);
        now.build(edit);
        if (!EraPreset.buildable(level.registryAccess(), now)) return false;
        EraSpec was = EraPreset.spec(level.registryAccess(), part);
        EraSpec spec = EraPreset.spec(level.registryAccess(), now);
        now.centre.set(edit.centre);
        now.spent = EraCells.remap(part.spent, part.shape(was), part.layers, now.shape(spec), now.layers);
        int more = worth(level, now) - worth(level, part);
        if (more > 0 && !EraStock.take(player, s -> makes(s, part), part.preset, more)) return false;
        EraStock.give(player, item(part), part.preset, -more);
        part.build(now);
        part.spent = now.spent;
        return true;
    }

    /** Takes out the elements left, for as much as filling the cells again will cost. */
    private static void empty(ServerPlayer player, EraPart part) {
        EraSpec spec = part.stand() ? null : EraPreset.spec(player.level().registryAccess(), part);
        if (spec == null || part.dead(spec)) return;
        EraCellItem filling = filling(part, spec);
        EraStock.put(player, new ItemStack(filling), filling.preset(), held(player.level(), part, spec));
        part.spent = EraCells.GONE;
        part.emptied = true;
    }

    /** What the elements left in the part give when taken out, in units. */
    private static int held(Level level, EraPart part, EraSpec spec) {
        return EraPreset.stretches(level.registryAccess(), part) ? worth(level, part) : part.elementsLeft(spec) * EraStock.UNIT;
    }

    /** Units of each element that filling the parts takes or, with {@code take}, that emptying them gives. */
    public static Map<EraCellItem, Integer> units(Level level, List<EraPart> parts, boolean take) {
        Map<EraCellItem, Integer> units = new LinkedHashMap<>();
        for (EraPart part : parts) {
            EraSpec spec = part.stand() ? null : EraPreset.spec(level.registryAccess(), part);
            if (spec == null) continue;
            int count = held(level, part, spec);
            if (!take) {
                EraPart full = part.copy(part.id);
                full.spent = 0;
                count = held(level, full, spec) - count;
            }
            units.merge(filling(part, spec), count, Integer::sum);
        }
        return units;
    }

    /** What a right-click on a part from outside does: with an element, an empty hand, a block or a wrench. */
    public enum Act { FILL, TAKE, PAINT, STRIP, FRAME }

    /** A wrench takes the cover off or, with {@code alt}, frames its tiles apart or together; null when the item does nothing. */
    public static @Nullable Act act(ItemStack held, Level level, boolean alt) {
        if (held.isEmpty()) return Act.TAKE;
        if (held.getItem() instanceof EraPartItem) return Act.FILL;
        if (held.is(Tags.Items.TOOLS_WRENCH)) return alt ? Act.FRAME : Act.STRIP;
        return CoverBlock.of(held, level, BlockPos.ZERO, null) == null ? null : Act.PAINT;
    }

    /**
     * The parts a right-click on {@code part} from outside changes: of all that is joined with it or, with
     * {@code single}, of its tile {@code piece} alone.
     */
    public static List<EraPart> touched(EraNodeBlockEntity node, EraPart part, int piece, boolean single, Act act, ItemStack held) {
        Level level = Objects.requireNonNull(node.getLevel());
        List<EraPart> aimed;
        if (single) {
            EraSpec spec = EraPreset.stretches(level.registryAccess(), part) ? EraPreset.spec(level.registryAccess(), part) : null;
            boolean divides = spec != null && piece >= 0 && piece < part.pieces(spec) && part.pieces(spec) > 1;
            aimed = List.of(divides ? part.piece(spec, piece) : part);
        } else {
            aimed = part.groups.isEmpty() ? List.of(part) : node.parts().stream()
                    .filter(p -> !p.groups.isEmpty() && p.groups.getFirst().equals(part.groups.getFirst())).toList();
        }
        if (act == Act.PAINT) {
            Block block = ((BlockItem) held.getItem()).getBlock();
            List<EraPart> others = aimed.stream().filter(p -> p.material == null || !p.material.is(block)).toList();
            // all covered with it already: the click turns it
            return !others.isEmpty() ? others : aimed.stream().filter(p -> CoverBlock.turned(p.material) != p.material).toList();
        }
        return aimed.stream().filter(p -> switch (act) {
            case FILL -> fills(level, held, p);
            case TAKE -> !p.stand() && !p.dead(EraPreset.spec(level.registryAccess(), p));
            default -> p.material != null;
        }).toList();
    }

    private static boolean fills(Level level, ItemStack held, EraPart part) {
        if (part.stand() || part.spent == 0 && part.damage <= 0) return false;
        EraSpec spec = EraPreset.spec(level.registryAccess(), part);
        return spec != null && held.is(filling(part, spec));
    }

    /**
     * Does what {@link #touched} says with the player's main hand; a tile touched alone comes off its module, as in the
     * editor. {@code face} is the side of the part clicked, which a new cover turns to.
     */
    public static void touch(ServerPlayer player, EraNodeBlockEntity node, EraPart part, int piece, boolean single,
                             boolean alt, Direction face) {
        if (player.isSpectator() || !inReach(player, node)) return;
        Level level = player.level();
        ItemStack held = player.getMainHandItem();
        Act act = act(held, level, alt);
        List<EraPart> touched = act == null ? List.of() : touched(node, part, piece, single, act, held);
        if (touched.isEmpty()) return;
        if (single && !touched.getFirst().id.equals(part.id)) {
            node.split(part.id);
            touched = node.find(touched.getFirst().id).stream().toList();
            if (touched.isEmpty()) return;
        }
        BlockState old = touched.getFirst().material;
        BlockState cover = act == Act.PAINT ? CoverBlock.of(held, level, node.getBlockPos(), face) : null;
        if (cover != null && old != null && old.is(cover.getBlock())) cover = CoverBlock.turned(old);
        boolean apart = !touched.getFirst().apart;
        for (EraPart target : touched) {
            switch (act) {
                case FILL -> {}
                case TAKE -> empty(player, target);
                case PAINT, STRIP -> target.material = cover;
                case FRAME -> target.apart = apart;
            }
            if (act == Act.FILL && !reload(player, target)) break;
        }
        if (act == Act.PAINT) sound(node, part, cover.getSoundType().getPlaceSound());
        else if (act == Act.STRIP) sound(node, part, old.getSoundType().getBreakSound());
        else if (act == Act.FRAME) sound(node, part, SoundEvents.ITEM_FRAME_ADD_ITEM);
        node.commit();
    }

    private static void sound(EraNodeBlockEntity node, EraPart part, SoundEvent sound) {
        Vec3 at = node.toWorld(new Vec3(part.centre.x, part.centre.y, part.centre.z));
        Objects.requireNonNull(node.getLevel()).playSound(null, at.x, at.y, at.z, sound, SoundSource.BLOCKS, 1, 0.75F);
    }

    /** Fills the spent cells anew and mends the cover; false when the player's elements ran short. */
    private static boolean reload(ServerPlayer player, EraPart part) {
        EraSpec spec = part.stand() ? null : EraPreset.spec(player.level().registryAccess(), part);
        if (spec == null) return true;
        for (int cell = 0; cell < spec.cells(); cell++) {
            if (!refill(player, part, spec, cell)) return false;
        }
        part.damage = 0;
        return true;
    }

    private static boolean refill(Player player, EraPart part, EraSpec spec, int cell) {
        EraCellItem filling = filling(part, spec);
        boolean stretches = EraPreset.stretches(player.level().registryAccess(), part);
        while (part.layersLeft(cell, spec) < part.layers) {
            EraPart now = part.copy(part.id);
            now.spent = EraCells.restore(part.spent, cell, spec.cells(), part.layers, 1);
            int more = stretches ? worth(player.level(), now) - worth(player.level(), part) : EraStock.UNIT;
            if (!EraStock.take(player, s -> s.is(filling), filling.preset(), more)) return false;
            part.spent = now.spent;
        }
        if (part.spent == 0) part.emptied = false;
        return true;
    }

    /** The element that fills the part's cells; an older system takes the one that works as it does. */
    private static EraCellItem filling(EraPart part, EraSpec spec) {
        if (item(part).getItem() instanceof EraCellItem own) return own;
        return (spec.cutting() ? ArmorRegistries.ERA_CELL_CUTTER : spec.plates() > 1 ? ArmorRegistries.ERA_CELL_DUAL
                : spec.cover() >= 6 ? ArmorRegistries.ERA_CELL_HEAVY : ArmorRegistries.ERA_CELL_PLATES).get();
    }

    /** Takes the elements or the item a new part is made of; false if they are short. */
    static boolean pay(Player player, EraPart part) {
        return EraStock.take(player, s -> makes(s, part), part.preset, worth(player.level(), part));
    }

    static void refund(Player player, EraPart part) {
        EraStock.give(player, item(part), part.preset, worth(player.level(), part));
    }

    /** What the part is worth in units of its item: a stretched module by the elements left, another only if whole, a stand nothing. */
    public static int worth(Level level, EraPart part) {
        if (part.stand()) return 0;
        if (part.spent != 0 && !EraPreset.stretches(level.registryAccess(), part)) return 0;
        return EraPreset.units(level.registryAccess(), part);
    }

    /**
     * Whether the player may cover a part with {@code material} (null takes the cover off): a plain full block they
     * carry. The cover is only a look, so the block stays with them.
     */
    private static boolean canPaint(ServerPlayer player, EraNodeBlockEntity node, @Nullable BlockState material) {
        if (material == null) return true;
        if (!CoverBlock.accepts(material, node.getLevel(), node.getBlockPos())) return false;
        return player.getAbilities().instabuild || player.getInventory().contains(new ItemStack(material.getBlock()));
    }

    /** What a part is made from; stands cost nothing. */
    public static ItemStack item(EraPart part) {
        if (part.kind == EraPart.Kind.ELEMENT) {
            for (EraCellItem cell : ArmorRegistries.cells()) if (cell.preset().equals(part.preset)) return new ItemStack(cell);
            return EraElementItem.of(part.preset);
        }
        return ItemStack.EMPTY;
    }

    /** Whether {@code stack} makes the same part as {@code part}. */
    public static boolean makes(ItemStack stack, EraPart part) {
        if (!(stack.getItem() instanceof EraPartItem item) || item.kind() != part.kind) return false;
        return part.kind == EraPart.Kind.ELEMENT ? Objects.equals(item.preset(stack), part.preset)
                : Objects.requireNonNull(item.size(null, stack)).equals(part.size, 1e-4F);
    }

    /** The true size of a new part, or null if it cannot be made. */
    private static @Nullable Vector3f size(Level level, EraPart part) {
        if (EraPreset.resizes(level.registryAccess(), part)) {
            return EraPreset.buildable(level.registryAccess(), part) ? new Vector3f(part.size) : null;
        }
        return part.preset == null ? null : ArmorRegistries.ERA_ELEMENT.get().size(level, EraElementItem.of(part.preset));
    }

    private EraWorkspace() {}
}
