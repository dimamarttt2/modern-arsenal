package dev.modernarsenal.compat.sableschematic;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.synaxis.cable.LuacuitCables;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockRef;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintPlaceSession;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintSaveSession;
import dev.rew1nd.sableschematicapi.api.blueprint.SableBlueprintEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Luacuit cables are not kept by any block of ours (the Luacuit is Synaxis'), so the whole schematic carries them:
 * a cable with both ends inside is saved as two block refs and laid again between the placed blocks.
 */
final class CableEvent implements SableBlueprintEvent {

    private static final ResourceLocation ID = ModernArsenal.id("luacuit_cables");

    @Override
    public ResourceLocation id() {
        return ID;
    }

    @Override
    public void onSaveAfterBlocks(BlueprintSaveSession session, CompoundTag tag) {
        ListTag list = new ListTag();
        for (LuacuitCables.Cable c : LuacuitCables.get(session.level()).all()) {
            Optional<BlueprintBlockRef> luacuit = session.blockRef(c.luacuit());
            Optional<BlueprintBlockRef> end = session.blockRef(c.pos());
            if (luacuit.isEmpty() || end.isEmpty()) continue;
            CompoundTag t = new CompoundTag();
            write(t, "luacuit", luacuit.get());
            write(t, "end", end.get());
            t.putByte("face", (byte) c.face().get3DDataValue());
            t.putString("name", c.name());
            list.add(t);
        }
        if (!list.isEmpty()) tag.put("cables", list);
    }

    @Override
    public void onPlaceAfterBlocks(BlueprintPlaceSession session, CompoundTag tag) {
        List<LuacuitCables.Cable> cables = new ArrayList<>();
        for (Tag raw : tag.getList("cables", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) raw;
            BlockPos luacuit = session.mapBlock(read(t, "luacuit"));
            BlockPos end = session.mapBlock(read(t, "end"));
            if (luacuit == null || end == null) continue;
            cables.add(new LuacuitCables.Cable(luacuit, end, Direction.from3DDataValue(t.getByte("face")), t.getString("name")));
        }
        if (!cables.isEmpty()) LuacuitCables.get(session.level()).restore(session.level(), cables);
    }

    private static void write(CompoundTag t, String key, BlueprintBlockRef ref) {
        t.putInt(key + "_sub", ref.subLevelId());
        t.putLong(key + "_pos", ref.localPos().asLong());
    }

    private static BlueprintBlockRef read(CompoundTag t, String key) {
        return new BlueprintBlockRef(t.getInt(key + "_sub"), BlockPos.of(t.getLong(key + "_pos")));
    }
}
