package dev.modernarsenal.weapons;

import com.simibubi.create.api.registry.CreateRegistries;
import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPoint;
import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPointType;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.registry.MARegistries;
import dev.modernarsenal.weapons.atgm.launcher.AtgmLauncherBlockEntity;
import dev.modernarsenal.weapons.block.MachineGunBlock;
import dev.modernarsenal.weapons.block.MachineGunBlockEntity;
import dev.modernarsenal.weapons.block.WeaponStationBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;

public final class WeaponsRegistries {

    private static final BlockBehaviour.Properties METAL = BlockBehaviour.Properties.of()
            .strength(3.0F, 6.0F).sound(SoundType.METAL).noOcclusion();

    /**
     * One block per mount and caliber; each takes every machine_gun profile of both as a variant, chosen in its
     * settings. A coaxial mount's hitbox is its default gun model. Ids pkt, kord, rail_machine_gun and weapon_station
     * stay for existing worlds.
     */
    public static final DeferredBlock<MachineGunBlock> PKT = MARegistries.BLOCKS.registerBlock("pkt",
            p -> new MachineGunBlock(p, Block.box(6, 8.1, -32, 10, 13.5, 20), MachineGunProfile.Mount.COAX, "7_62", "pkt"), METAL);
    public static final DeferredBlock<MachineGunBlock> COAX_12_7 = MARegistries.BLOCKS.registerBlock("coax_machine_gun_12_7",
            p -> new MachineGunBlock(p, Block.box(6, 8.1, -30, 10, 13.5, 20), MachineGunProfile.Mount.COAX, "12_7", "m2_over_gun"), METAL);
    public static final DeferredBlock<MachineGunBlock> KORD = MARegistries.BLOCKS.registerBlock("kord",
            p -> new MachineGunBlock(p, MachineGunBlock.RING, MachineGunProfile.Mount.PIVOT, "12_7", "kord"), METAL);
    public static final DeferredBlock<MachineGunBlock> PIVOT_7_62 = MARegistries.BLOCKS.registerBlock("pivot_machine_gun_7_62",
            p -> new MachineGunBlock(p, MachineGunBlock.RING, MachineGunProfile.Mount.PIVOT, "7_62", "l37a2_challenger"), METAL);
    public static final DeferredBlock<MachineGunBlock> RAIL_MG = MARegistries.BLOCKS.registerBlock("rail_machine_gun",
            p -> new MachineGunBlock(p, MachineGunBlock.RING, MachineGunProfile.Mount.RAIL, "7_62", "m240_skate"), METAL);
    public static final DeferredBlock<MachineGunBlock> STATION_MG = MARegistries.BLOCKS.registerBlock("weapon_station",
            p -> new MachineGunBlock(p, Block.box(2, 0, 2, 14, 14, 14), MachineGunProfile.Mount.STATION, "12_7", "station_12_7"), METAL);
    /** The variant a machine gun item carries. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ResourceLocation>> VARIANT =
            MARegistries.DATA_COMPONENTS.registerComponentType("variant",
                    b -> b.persistent(ResourceLocation.CODEC).networkSynchronized(ResourceLocation.STREAM_CODEC));

    public static final List<DeferredBlock<MachineGunBlock>> MACHINE_GUNS =
            List.of(PKT, COAX_12_7, KORD, PIVOT_7_62, RAIL_MG, STATION_MG);

    public static final DeferredItem<MachineGunItem> PKT_ITEM = MARegistries.ITEMS.registerItem("pkt",
            p -> new MachineGunItem(PKT.get(), p));
    public static final DeferredItem<MachineGunItem> COAX_12_7_ITEM = MARegistries.ITEMS.registerItem("coax_machine_gun_12_7",
            p -> new MachineGunItem(COAX_12_7.get(), p));
    public static final DeferredItem<MachineGunItem> KORD_ITEM = MARegistries.ITEMS.registerItem("kord",
            p -> new MachineGunItem(KORD.get(), p));
    public static final DeferredItem<MachineGunItem> PIVOT_7_62_ITEM = MARegistries.ITEMS.registerItem("pivot_machine_gun_7_62",
            p -> new MachineGunItem(PIVOT_7_62.get(), p));
    public static final DeferredItem<MachineGunItem> RAIL_MG_ITEM = MARegistries.ITEMS.registerItem("rail_machine_gun",
            p -> new MachineGunItem(RAIL_MG.get(), p));
    public static final DeferredItem<MachineGunItem> STATION_MG_ITEM = MARegistries.ITEMS.registerItem("weapon_station",
            p -> new MachineGunItem(STATION_MG.get(), p));

    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ModernArsenal.MOD_ID);
    public static final DeferredHolder<SoundEvent, SoundEvent> KORD_FIRE =
            SOUNDS.register("kord_fire", () -> SoundEvent.createVariableRangeEvent(ModernArsenal.id("kord_fire")));
    public static final DeferredHolder<SoundEvent, SoundEvent> ATGM_LAUNCH =
            SOUNDS.register("atgm_launch", () -> SoundEvent.createFixedRangeEvent(ModernArsenal.id("atgm_launch"), 160));
    public static final DeferredHolder<SoundEvent, SoundEvent> ATGM_MOTOR =
            SOUNDS.register("atgm_motor", () -> SoundEvent.createFixedRangeEvent(ModernArsenal.id("atgm_motor"), 128));

    public static final DeferredHolder<SoundEvent, SoundEvent> ATGM_HIT =
            SOUNDS.register("atgm_hit", () -> SoundEvent.createFixedRangeEvent(ModernArsenal.id("atgm_hit"), 256));
    public static final DeferredHolder<SoundEvent, SoundEvent> ERA_BLAST =
            SOUNDS.register("era_blast", () -> SoundEvent.createFixedRangeEvent(ModernArsenal.id("era_blast"), 256));

    public static final DeferredItem<MagazineItem> BELT_7_62 = MARegistries.ITEMS.registerItem("belt_box_7_62",
            p -> new MagazineItem("7_62", 250, false, p), new Item.Properties());
    public static final DeferredItem<MagazineItem> BELT_12_7 = MARegistries.ITEMS.registerItem("belt_box_12_7",
            p -> new MagazineItem("12_7", 50, false, p), new Item.Properties());
    public static final DeferredItem<CartridgeItem> CARTRIDGES_7_62 = MARegistries.ITEMS.registerItem("cartridges_7_62",
            p -> new CartridgeItem("7_62", 50, p));
    public static final DeferredItem<CartridgeItem> CARTRIDGES_12_7 = MARegistries.ITEMS.registerItem("cartridges_12_7",
            p -> new CartridgeItem("12_7", 10, p));
    public static final DeferredItem<Item> GUN_BARREL = MARegistries.ITEMS.registerSimpleItem("gun_barrel");
    public static final DeferredItem<Item> GUN_RECEIVER = MARegistries.ITEMS.registerSimpleItem("gun_receiver");
    /** What a barrel and cartridges are on the assembly line. */
    public static final DeferredItem<Item> INCOMPLETE_BARREL = MARegistries.ITEMS.registerSimpleItem("incomplete_gun_barrel");
    public static final DeferredItem<Item> INCOMPLETE_CARTRIDGES = MARegistries.ITEMS.registerSimpleItem("incomplete_cartridges");
    public static final DeferredHolder<RecipeSerializer<?>, SimpleCraftingRecipeSerializer<BeltRefillRecipe>> BELT_REFILL =
            MARegistries.RECIPE_SERIALIZERS.register("belt_refill", () -> new SimpleCraftingRecipeSerializer<>(BeltRefillRecipe::new));
    public static final DeferredItem<MagazineItem> CREATIVE_BELT = MARegistries.ITEMS.registerItem("creative_belt_box",
            p -> new MagazineItem("", 0, true, p), new Item.Properties());

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MachineGunBlockEntity>> MACHINE_GUN_BE =
            MARegistries.BLOCK_ENTITIES.register("machine_gun", () -> BlockEntityType.Builder.of(MachineGunBlockEntity::new,
                    MACHINE_GUNS.stream().filter(b -> b != STATION_MG).map(DeferredBlock::get).toArray(MachineGunBlock[]::new)).build(null));
    /** The station is a machine gun and an optics module at once. */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WeaponStationBlockEntity>> WEAPON_STATION_BE =
            MARegistries.BLOCK_ENTITIES.register("weapon_station", () -> BlockEntityType.Builder.of(WeaponStationBlockEntity::new,
                    STATION_MG.get()).build(null));

    public static final DeferredRegister<ArmInteractionPointType> ARM_POINTS =
            DeferredRegister.create(CreateRegistries.ARM_INTERACTION_POINT_TYPE, ModernArsenal.MOD_ID);

    /** A mechanical arm loads full boxes into the gun and takes the spent ones, through the gun's belt slots. */
    public static final DeferredHolder<ArmInteractionPointType, ArmInteractionPointType> MACHINE_GUN_ARM_POINT =
            ARM_POINTS.register("machine_gun", () -> new ArmInteractionPointType() {
                @Override
                public boolean canCreatePoint(Level level, BlockPos pos, BlockState state) {
                    return state.getBlock() instanceof MachineGunBlock;
                }

                @Override
                public ArmInteractionPoint createPoint(Level level, BlockPos pos, BlockState state) {
                    return new ArmInteractionPoint(this, level, pos, state);
                }
            });

    /** A mechanical arm puts missiles into a launcher's tubes, and takes them out when the launcher is its source. */
    public static final DeferredHolder<ArmInteractionPointType, ArmInteractionPointType> ATGM_ARM_POINT =
            ARM_POINTS.register("atgm_launcher", () -> new ArmInteractionPointType() {
                @Override
                public boolean canCreatePoint(Level level, BlockPos pos, BlockState state) {
                    return level.getBlockEntity(pos) instanceof AtgmLauncherBlockEntity;
                }

                @Override
                public ArmInteractionPoint createPoint(Level level, BlockPos pos, BlockState state) {
                    return new ArmInteractionPoint(this, level, pos, state);
                }
            });

    /** Touching this class from the module's init is what registers everything above. */
    public static void init() {}

    private WeaponsRegistries() {}
}
