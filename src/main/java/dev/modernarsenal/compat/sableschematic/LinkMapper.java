package dev.modernarsenal.compat.sableschematic;

import dev.modernarsenal.optics.block.LinkRemap;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockPlaceContext;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockRef;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockSaveContext;
import dev.rew1nd.sableschematicapi.api.blueprint.SableBlueprintBlockMapper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.function.BiConsumer;

/**
 * Links are plot positions, which change when a schematic is placed. Saving, each one becomes an index into a list
 * of blueprint refs (body and position in it); placing, before the block entity reads its data, each index becomes
 * the placed block's position. A link to a block left out of the schematic is dropped.
 */
final class LinkMapper implements SableBlueprintBlockMapper {

    private static final String REFS = "modernarsenal:links";

    private final BiConsumer<CompoundTag, LinkRemap> links;

    LinkMapper(BiConsumer<CompoundTag, LinkRemap> links) {
        this.links = links;
    }

    @Override
    public CompoundTag save(BlueprintBlockSaveContext context, CompoundTag tag) {
        CompoundTag out = tag.copy();
        ListTag refs = new ListTag();
        links.accept(out, pos -> context.blockRef(BlockPos.of(pos)).map(ref -> {
            CompoundTag saved = new CompoundTag();
            saved.putInt("sub", ref.subLevelId());
            saved.putLong("pos", ref.localPos().asLong());
            refs.add(saved);
            return (long) refs.size() - 1;
        }).orElse(null));
        out.put(REFS, refs);
        return out;
    }

    @Override
    public void beforeLoadBlockEntity(BlueprintBlockPlaceContext context, CompoundTag tag) {
        if (!tag.contains(REFS, Tag.TAG_LIST)) return;
        ListTag refs = tag.getList(REFS, Tag.TAG_COMPOUND);
        tag.remove(REFS);
        links.accept(tag, index -> {
            if (index < 0 || index >= refs.size()) return null;
            CompoundTag saved = refs.getCompound((int) index);
            BlockPos placed = context.mapBlock(new BlueprintBlockRef(saved.getInt("sub"), BlockPos.of(saved.getLong("pos"))));
            return placed == null ? null : placed.asLong();
        });
    }
}
