package dev.modernarsenal.solid;

import dev.modernarsenal.registry.MARegistries;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Makes offset parts solid where they are drawn: the part's own cell by itself, each empty cell it reaches into by a
 * {@link PartColliderBlock}. A cell with another block in it is solid already.
 */
public final class SolidParts {

    public static final DeferredBlock<PartColliderBlock> PART_COLLIDER = MARegistries.BLOCKS.registerBlock("part_collider",
            PartColliderBlock::new, BlockBehaviour.Properties.of().strength(0).sound(SoundType.METAL).replaceable()
                    .noLootTable().noOcclusion().dynamicShape().pushReaction(PushReaction.DESTROY)
                    .isSuffocating((s, l, p) -> false).isViewBlocking((s, l, p) -> false));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PartColliderBlockEntity>> PART_COLLIDER_BE =
            MARegistries.BLOCK_ENTITIES.register("part_collider",
                    () -> BlockEntityType.Builder.of(PartColliderBlockEntity::new, PART_COLLIDER.get()).build(null));

    /** Ticks between two passes over the loaded parts. */
    private static final int PERIOD = 10;

    private static final Set<BlockEntity> LOADED = new LinkedHashSet<>();
    /** Loaded since the last pass: Sable may have read their cells before they were there. */
    private static final Set<BlockEntity> FRESH = new LinkedHashSet<>();


    public static void init() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            if (e.getServer().getTickCount() % PERIOD == 0) pass();
        });
        // while Sable's physics is still there to take them out of
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> LOADED.forEach(be -> {
            if (be instanceof SolidOwner part) part.solid().release();
        }));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> {
            LOADED.clear();
            FRESH.clear();
        });
    }

    /** Takes a loaded {@link SolidCell} into the next passes (server side). */
    public static void track(BlockEntity be) {
        if (!(be.getLevel() instanceof ServerLevel)) return;
        FRESH.add(be);
        if (be instanceof SolidOwner || be instanceof PartColliderBlockEntity) LOADED.add(be);
    }

    /** Parts first: a collider lets go of what no part claims any more. */
    private static void pass() {
        List<BlockEntity> fresh = List.copyOf(FRESH);
        FRESH.clear();
        for (BlockEntity be : fresh) if (!be.isRemoved()) refresh(be.getLevel(), be.getBlockPos());
        LOADED.removeIf(be -> be.isRemoved() || be.getLevel() == null);
        List<BlockEntity> all = List.copyOf(LOADED);
        for (BlockEntity be : all) if (be instanceof SolidOwner part && !be.isRemoved()) place(be, part.solid());
        for (BlockEntity be : all) {
            if (!(be instanceof PartColliderBlockEntity collider) || collider.isRemoved()) continue;
            collider.prune();
        }
    }

    private static void place(BlockEntity owner, Solids solid) {
        Level level = owner.getLevel();
        Map<BlockPos, Solids.Share> cells = solid.cells();
        if (solid.stillChanged()) refresh(level, owner.getBlockPos());
        solid.embody();
        cells.forEach((offset, share) -> {
            BlockPos pos = owner.getBlockPos().offset(offset);
            if (offset.equals(BlockPos.ZERO) || level.isOutsideBuildHeight(pos) || !level.isLoaded(pos)) return;
            if (level.getBlockState(pos).isAir()) {
                level.setBlock(pos, PART_COLLIDER.get().defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
            if (level.getBlockEntity(pos) instanceof PartColliderBlockEntity collider) collider.share(offset.multiply(-1), share);
        });
    }

    /** Takes a part's colliders away at once, as the part goes. */
    public static void drop(Level level, BlockPos owner, Solids solid) {
        if (level.isClientSide) return;
        for (BlockPos offset : solid.cells().keySet()) {
            BlockPos pos = owner.offset(offset);
            if (level.isLoaded(pos) && level.getBlockEntity(pos) instanceof PartColliderBlockEntity collider) {
                collider.share(offset.multiply(-1), null);
            }
        }
    }

    /** Has Sable read a cell again whose voxels changed without its block state (server side). */
    public static void refresh(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel)) return;
        SubLevelPhysicsSystem physics = SubLevelPhysicsSystem.get(level);
        if (physics == null) return;
        BlockState state = level.getBlockState(pos);
        physics.getPipeline().handleBlockChange(SectionPos.of(pos), level.getChunkAt(pos).getSection(level.getSectionIndex(pos.getY())),
                pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15, state, state);
        physics.wakeUpObjectsAt(pos.getX(), pos.getY(), pos.getZ());
    }

    private SolidParts() {}
}
