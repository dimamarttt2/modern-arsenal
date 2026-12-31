package dev.modernarsenal.weapons;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.OrientedContraptionEntity;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.mount.Mount;
import dev.modernarsenal.mount.Seat;
import dev.modernarsenal.offset.ContraptionParts;
import dev.modernarsenal.offset.OffsetBlock;
import dev.modernarsenal.weapons.block.MachineGunBlock;
import dev.modernarsenal.weapons.block.MachineGunBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Predicate;

/**
 * Coaxial machine guns on a cannon: the only parts that go on one. A gun stands beside the barrel and looks along it,
 * and the cannon takes it along each time it is assembled.
 */
public final class CoaxMount {

    /** A loaded cannon's Sable body is there by then, so what comes off the cannon lands next to it. */
    private static final int SWEEP_AGE = 20;
    private static final double NOTICE_RANGE = 32;

    private static Predicate<Contraption> cannons = c -> false;
    private static final Set<AbstractContraptionEntity> UNSWEPT = Collections.newSetFromMap(new WeakHashMap<>());

    public static void init() {
        NeoForge.EVENT_BUS.addListener(CoaxMount::onJoin);
        NeoForge.EVENT_BUS.addListener(CoaxMount::onTick);
    }

    /** Tells which contraptions are cannons; set by the mod that has them. */
    public static void registerCannons(Predicate<Contraption> test) {
        cannons = test;
    }

    /** The coaxial gun the stack places, or null. */
    @Nullable
    public static MachineGunBlock gun(ItemStack stack) {
        return stack.getItem() instanceof BlockItem item && coaxial(item.getBlock().defaultBlockState())
                ? (MachineGunBlock) item.getBlock() : null;
    }

    private static boolean coaxial(BlockState state) {
        return state.getBlock() instanceof MachineGunBlock gun && gun.mount() == MachineGunProfile.Mount.COAX;
    }

    /** Where the cannon's barrel points in its block space; null when it is no cannon or was built upright. */
    @Nullable
    public static Direction barrel(AbstractContraptionEntity entity) {
        return entity.getContraption() != null && cannons.test(entity.getContraption())
                && entity instanceof OrientedContraptionEntity oriented && oriented.isInitialOrientationPresent()
                && oriented.getInitialOrientation().getAxis().isHorizontal() ? oriented.getInitialOrientation() : null;
    }

    /** Whether a gun can stand on that face: beside the barrel, not before the muzzle or behind the breech. */
    public static boolean free(AbstractContraptionEntity entity, BlockPos clicked, Direction face) {
        Direction barrel = barrel(entity);
        Map<BlockPos, StructureBlockInfo> blocks = entity.getContraption().getBlocks();
        return barrel != null && face.getAxis() != barrel.getAxis() && blocks.containsKey(clicked)
                && !(blocks.get(clicked).state().getBlock() instanceof OffsetBlock) && !blocks.containsKey(clicked.relative(face));
    }

    /** Puts the gun held in {@code hand} onto an assembled cannon. */
    public static void place(ServerPlayer player, AbstractContraptionEntity entity, BlockPos clicked, Direction face, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        MachineGunBlock block = gun(stack);
        BlockPos local = clicked.relative(face);
        if (block == null || !free(entity, clicked, face) || !ContraptionParts.near(player, entity, Vec3.atCenterOf(local))) return;
        BlockState state = block.defaultBlockState().setValue(OffsetBlock.FACING, barrel(entity));
        if (!(block.newBlockEntity(local, state) instanceof MachineGunBlockEntity gun)) return;
        gun.applyComponentsFromItemStack(stack);
        gun.settle();
        ContraptionParts.add(entity, gun);
        if (!player.getAbilities().instabuild) stack.shrink(1);
    }

    /** A gun just placed in the level against {@code clicked}: on a cannon it turns along the barrel and stays with it. */
    public static void settle(ServerLevel level, BlockPos pos, BlockPos clicked) {
        BlockState state = level.getBlockState(pos);
        if (!coaxial(state)) return;
        Direction barrel = Mount.cannonFront(level, clicked);
        if (barrel == null || barrel.getAxis().isVertical() || !beside(pos, clicked, barrel)) return;
        level.setBlockAndUpdate(pos, state.setValue(OffsetBlock.FACING, barrel));
        if (level.getBlockEntity(pos) instanceof MachineGunBlockEntity gun) gun.settle();
    }

    private static boolean beside(BlockPos gun, BlockPos cannon, Direction barrel) {
        return gun.get(barrel.getAxis()) == cannon.get(barrel.getAxis());
    }

    /**
     * Adds the guns settled on a cannon to it, before its blocks leave the level. {@code origin} is where its block
     * space starts, {@code live} the block entities it keeps.
     */
    public static void collect(Contraption cannon, Map<BlockPos, BlockEntity> live, Level level, BlockPos origin, Direction barrel) {
        if (barrel == null || barrel.getAxis().isVertical()) return;
        Map<BlockPos, StructureBlockInfo> blocks = cannon.getBlocks();
        for (BlockPos local : List.copyOf(blocks.keySet())) {
            for (Direction face : Direction.values()) {
                BlockPos at = local.relative(face);
                BlockPos pos = at.offset(origin);
                if (face.getAxis() == barrel.getAxis() || blocks.containsKey(at) || Seat.at(level, pos).isPresent()) continue;
                BlockState state = level.getBlockState(pos);
                if (!coaxial(state) || state.getValue(OffsetBlock.FACING) != barrel
                        || !(level.getBlockEntity(pos) instanceof MachineGunBlockEntity gun) || !gun.settled()) continue;
                StructureBlockInfo info = new StructureBlockInfo(at, state, ContraptionParts.data(gun, level.registryAccess()));
                blocks.put(at, info);
                BlockEntity copy = BlockEntity.loadStatic(at, state, info.nbt(), level.registryAccess());
                if (copy == null) continue;
                copy.setLevel(level);
                live.put(at, copy);
            }
        }
    }

    private static void onJoin(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide && event.getEntity() instanceof AbstractContraptionEntity entity) UNSWEPT.add(entity);
    }

    private static void onTick(LevelTickEvent.Post event) {
        if (UNSWEPT.isEmpty() || !(event.getLevel() instanceof ServerLevel level)) return;
        for (AbstractContraptionEntity entity : List.copyOf(UNSWEPT)) {
            if (entity.level() != level || entity.isAlive() && entity.tickCount < SWEEP_AGE) continue;
            UNSWEPT.remove(entity);
            if (entity.isAlive() && entity.getContraption() != null && cannons.test(entity.getContraption())) sweep(level, entity);
        }
    }

    /** Up to 0.39.0 any part stuck to a cannon, where it did nothing: those come off as items. */
    private static void sweep(ServerLevel level, AbstractContraptionEntity entity) {
        List<ItemStack> loose = new ArrayList<>();
        Vec3 at = ContraptionParts.toWorld(entity, Vec3.atCenterOf(BlockPos.ZERO).add(0, 1, 0), 1F);
        for (StructureBlockInfo info : List.copyOf(entity.getContraption().getBlocks().values())) {
            if (!(info.state().getBlock() instanceof OffsetBlock)) continue;
            if (!coaxial(info.state())) loose.addAll(ContraptionParts.take(level, entity, info.pos()));
            else if (ContraptionParts.part(level, entity, info.pos()) instanceof MachineGunBlockEntity gun && !gun.settled()) {
                gun.settle();
                ContraptionParts.add(entity, gun);
            }
        }
        if (loose.isEmpty()) return;
        for (ItemStack stack : loose) {
            ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, stack);
            item.setUnlimitedLifetime();
            level.addFreshEntity(item);
        }
        ModernArsenal.LOGGER.info("Took {} stray parts off the cannon at {}", loose.size(), at);
        for (ServerPlayer player : level.players()) {
            if (player.position().closerThan(at, NOTICE_RANGE)) player.displayClientMessage(Component.translatable("weapons.modernarsenal.cannon.swept"), false);
        }
    }

    private CoaxMount() {}
}
