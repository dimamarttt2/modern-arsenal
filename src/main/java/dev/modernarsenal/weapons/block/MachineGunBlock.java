package dev.modernarsenal.weapons.block;

import com.mojang.serialization.MapCodec;
import com.verr1.synaxis.foundation.ui.ldlib.NetworkBlockEntityBlockUi;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.offset.OffsetBlock;
import dev.modernarsenal.offset.OffsetBlockEntity;
import dev.modernarsenal.weapons.MachineGunProfile;
import dev.modernarsenal.weapons.MagazineItem;
import dev.modernarsenal.weapons.WeaponsRegistries;
import dev.modernarsenal.weapons.client.GunnerSession;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A machine gun: right-click with a belt box loads it (and hands back the old box), sneak + right-click with an
 * empty hand takes the box out, right-click with an empty hand stands behind the gun.
 */
public class MachineGunBlock extends OffsetBlock implements NetworkBlockEntityBlockUi {

    /** The ring round a hatch: open in the middle, so the hatch inside stays clickable. */
    public static final VoxelShape RING = ring(6.5);

    private static final Map<Integer, VoxelShape> RINGS = new ConcurrentHashMap<>();
    private static final Map<MachineGunProfile, Map<Direction, VoxelShape>> COAX = new ConcurrentHashMap<>();

    /** A square frame round the block's centre line, 2 px either side of a ring of {@code radius} px. */
    private static VoxelShape ring(double radius) {
        double out = radius + 2;
        double in = radius - 2;
        if (in <= 0.5) return Block.box(8 - out, 0, 8 - out, 8 + out, 4, 8 + out);
        return Shapes.or(Block.box(8 - out, 0, 8 - out, 8 + out, 4, 8 - in),
                Block.box(8 - out, 0, 8 + in, 8 + out, 4, 8 + out),
                Block.box(8 - out, 0, 8 - in, 8 - in, 4, 8 + in),
                Block.box(8 + in, 0, 8 - in, 8 + out, 4, 8 + in));
    }

    private static Map<Direction, VoxelShape> coax(MachineGunProfile p) {
        Vec3 at = p.pivot();
        return byFacing(Block.box(at.x - 2, at.y - 3.2, at.z - p.muzzle() * 16, at.x + 2, at.y + 2.2, at.z + 10));
    }

    public static final MapCodec<MachineGunBlock> CODEC =
            simpleCodec(p -> new MachineGunBlock(p, RING, MachineGunProfile.Mount.PIVOT, "12_7", "kord"));

    private final Map<Direction, VoxelShape> shapes;
    private final MachineGunProfile.Mount mount;
    private final String caliber;
    private final ResourceLocation defaultVariant;

    /**
     * {@code north} is the hitbox facing north; a gun that never turns (coaxial) gets its whole model. The block is
     * one kind of mount and one caliber and takes any profile of both, {@code defaultVariant} until another is chosen.
     */
    public MachineGunBlock(BlockBehaviour.Properties properties, VoxelShape north, MachineGunProfile.Mount mount,
                           String caliber, String defaultVariant) {
        super(properties);
        shapes = byFacing(north);
        this.mount = mount;
        this.caliber = caliber;
        this.defaultVariant = ModernArsenal.id(defaultVariant);
    }

    public MachineGunProfile.Mount mount() {
        return mount;
    }

    /** True for a profile this block takes as a variant. */
    public boolean takes(MachineGunProfile profile) {
        return profile.mount() == mount && profile.caliber().equals(caliber);
    }

    /** Every profile this mount takes, by id. */
    public List<ResourceLocation> variants(RegistryAccess access) {
        return access.registry(MachineGunProfile.KEY).map(r -> r.entrySet().stream()
                .filter(e -> takes(e.getValue())).map(e -> e.getKey().location())
                .sorted(java.util.Comparator.comparing(ResourceLocation::toString)).toList()).orElse(List.of());
    }

    public ResourceLocation defaultVariant() {
        return defaultVariant;
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    public VoxelShape partShape(BlockState state) {
        return shapes.get(state.getValue(FACING));
    }

    /**
     * A rail and a pintle both stand on a hatch ring: their ring follows the radius set on the mount. A coaxial gun is
     * a box round its bore, from the muzzle to the back of the receiver, so it fits the chosen variant.
     */
    @Override
    public VoxelShape partShape(BlockState state, @Nullable BlockEntity part) {
        if (!(part instanceof GunHost host)) return partShape(state);
        if (mount == MachineGunProfile.Mount.COAX) {
            return host.gun().profile().map(p -> COAX.computeIfAbsent(p, MachineGunBlock::coax)
                    .get(state.getValue(FACING))).orElseGet(() -> partShape(state));
        }
        if (mount != MachineGunProfile.Mount.RAIL && mount != MachineGunProfile.Mount.PIVOT) return partShape(state);
        return RINGS.computeIfAbsent(Math.round(host.gun().radius() * 2), k -> ring(k / 2.0));
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return mount == MachineGunProfile.Mount.STATION ? new WeaponStationBlockEntity(pos, state) : new MachineGunBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (mount == MachineGunProfile.Mount.STATION) {
            return createTickerHelper(type, WeaponsRegistries.WEAPON_STATION_BE.get(), (l, p, s, station) -> station.tick());
        }
        return createTickerHelper(type, WeaponsRegistries.MACHINE_GUN_BE.get(), (l, p, s, gun) -> gun.tick());
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        ItemInteractionResult painted = super.useItemOn(stack, state, level, pos, player, hand, hit);
        if (painted != ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION) return painted;
        // any other item (the optics connector) acts itself; only an empty hand stands behind the gun
        if (stack.isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!(stack.getItem() instanceof MagazineItem)) return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        if (!(level.getBlockEntity(pos) instanceof GunHost host)) return ItemInteractionResult.FAIL;
        if (!level.isClientSide) {
            ItemStack box = stack.copyWithCount(1);
            ItemStack back = host.gun().swapMagazine(box);
            if (back == box) {
                player.displayClientMessage(Component.translatable("weapons.modernarsenal.magazine.wrong"), true);
                return ItemInteractionResult.FAIL;
            }
            stack.shrink(1);
            if (!back.isEmpty() && !player.getInventory().add(back)) player.drop(back, false);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof OffsetBlockEntity gun) || !(gun instanceof GunHost)) return InteractionResult.PASS;
        if (player.isShiftKeyDown()) {
            if (player instanceof ServerPlayer server) gun.openSettings(server);
        } else if (level.isClientSide) {
            GunnerSession.enter(level, pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof GunHost host) {
            host.gun().dropContents();
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
