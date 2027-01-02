package dev.modernarsenal.weapons.atgm;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.armor.era.EraShots;
import dev.modernarsenal.optics.ballistics.FarShells;
import dev.modernarsenal.optics.fcs.Guidance;
import dev.modernarsenal.registry.MARegistries;
import dev.modernarsenal.registry.TabSection;
import dev.modernarsenal.weapons.atgm.client.AtgmClient;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.conditions.ICondition;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Our guided missiles: one entity whose kind comes from data ({@link AtgmType}), launched by {@link #launch} and
 * steered by whatever the launching channel's guidance says ({@link #guide}).
 */
public final class Atgm {

    /**
     * Where a missile should go now: a point, how fast it moves (blocks per tick), whether it is on a locked vehicle, and
     * the target itself (the lock or crosshair point), which the point is short of while the missile rides the beam.
     */
    public record Target(Vec3 point, Vec3 velocity, boolean locked, Vec3 mark) {}

    /** The fire control's side: it binds a missile to the channel it left from and says where it should go. */
    public interface Guide {
        Optional<Target> target(ServerLevel level, UUID missile);

        void launch(ServerLevel level, UUID missile, BlockPos channel);
    }

    /** A block's armour toughness, the number one toughness of the warhead's {@link #MM_PER_TOUGHNESS} goes through. */
    public interface Toughness {
        double of(ServerLevel level, BlockState state, BlockPos pos);
    }

    /** Millimetres of a warhead's penetration one unit of a block's armour toughness takes (22, the pack's limit, takes 110). */
    public static final double MM_PER_TOUGHNESS = 5;

    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ModernArsenal.MOD_ID);
    public static final DeferredHolder<EntityType<?>, EntityType<AtgmMissile>> MISSILE = ENTITIES.register("atgm",
            () -> EntityType.Builder.<AtgmMissile>of(AtgmMissile::new, MobCategory.MISC).sized(0.3f, 0.3f)
                    .clientTrackingRange(16).updateInterval(1).build("atgm"));
    public static final DeferredHolder<EntityType<?>, EntityType<Torpedo>> TORPEDO = ENTITIES.register("torpedo",
            () -> EntityType.Builder.<Torpedo>of(Torpedo::new, MobCategory.MISC).sized(0.6f, 0.6f)
                    .clientTrackingRange(16).updateInterval(1).build("torpedo"));
    public static final List<DeferredItem<Item>> ROUNDS = List.of(
            MARegistries.ITEMS.registerSimpleItem("atgm_9m133", new Item.Properties().stacksTo(4)),
            MARegistries.ITEMS.registerSimpleItem("atgm_9m113m", new Item.Properties().stacksTo(4)),
            MARegistries.ITEMS.registerSimpleItem("atgm_bgm71e", new Item.Properties().stacksTo(4)),
            MARegistries.ITEMS.registerSimpleItem("atgm_9m120", new Item.Properties().stacksTo(4)),
            MARegistries.ITEMS.registerSimpleItem("atgm_bgm71f", new Item.Properties().stacksTo(4)),
            MARegistries.ITEMS.registerSimpleItem("atgm_spike", new Item.Properties().stacksTo(4)),
            MARegistries.ITEMS.registerSimpleItem("atgm_spike_er", new Item.Properties().stacksTo(4)),
            MARegistries.ITEMS.registerSimpleItem("atgm_spike_direct", new Item.Properties().stacksTo(4)),
            MARegistries.ITEMS.registerSimpleItem("atgm_spike_er_direct", new Item.Properties().stacksTo(4)));

    public static final DeferredItem<Item> STRAIGHT_TORPEDO = MARegistries.ITEMS.registerSimpleItem("torpedo_straight", new Item.Properties().stacksTo(1));
    public static final DeferredItem<Item> ACOUSTIC_TORPEDO = MARegistries.ITEMS.registerSimpleItem("torpedo_acoustic", new Item.Properties().stacksTo(1));

    /** The modules a modular torpedo is assembled from, and the torpedo they make. */
    public static final DeferredItem<Item> HEAD_STRAIGHT = MARegistries.ITEMS.registerSimpleItem("torpedo_head_straight");
    public static final DeferredItem<Item> HEAD_ACOUSTIC = MARegistries.ITEMS.registerSimpleItem("torpedo_head_acoustic");
    public static final DeferredItem<Item> FUSE_CONTACT = MARegistries.ITEMS.registerSimpleItem("torpedo_fuse_contact");
    public static final DeferredItem<Item> FUSE_MAGNETIC = MARegistries.ITEMS.registerSimpleItem("torpedo_fuse_magnetic");
    public static final DeferredItem<Item> FUSE_REMOTE = MARegistries.ITEMS.registerSimpleItem("torpedo_fuse_remote");
    public static final DeferredItem<Item> CHARGE = MARegistries.ITEMS.registerSimpleItem("torpedo_charge");
    public static final DeferredItem<Item> FUEL = MARegistries.ITEMS.registerSimpleItem("torpedo_fuel");
    public static final DeferredItem<Item> ENGINE_GAS = MARegistries.ITEMS.registerSimpleItem("torpedo_engine_gas");
    public static final DeferredItem<Item> ENGINE_ELECTRIC = MARegistries.ITEMS.registerSimpleItem("torpedo_engine_electric");
    public static final DeferredItem<Item> MODULAR_TORPEDO = MARegistries.ITEMS.registerItem("torpedo_modular",
            TorpedoItem::new, new Item.Properties().stacksTo(1));
    private static final List<DeferredItem<Item>> MODULES = List.of(HEAD_STRAIGHT, HEAD_ACOUSTIC, FUSE_CONTACT, FUSE_MAGNETIC,
            FUSE_REMOTE, CHARGE, FUEL, ENGINE_GAS, ENGINE_ELECTRIC);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<TorpedoBuild>> BUILD =
            MARegistries.DATA_COMPONENTS.registerComponentType("torpedo_build",
                    b -> b.persistent(TorpedoBuild.CODEC).networkSynchronized(TorpedoBuild.STREAM_CODEC));
    static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<TorpedoAssemblyRecipe>> ASSEMBLY =
            MARegistries.RECIPE_SERIALIZERS.register("torpedo_assembly",
                    () -> new SimpleCraftingRecipeSerializer<>(TorpedoAssemblyRecipe::new));

    public static final List<DeferredItem<Item>> PARTS = List.of(
            MARegistries.ITEMS.registerSimpleItem("atgm_warhead"),
            MARegistries.ITEMS.registerSimpleItem("atgm_motor"),
            MARegistries.ITEMS.registerSimpleItem("atgm_guidance"));

    private static volatile Map<ResourceLocation, AtgmType> types = Map.of();
    private static volatile Map<ResourceLocation, AtgmType> byAmmo = Map.of();
    /** By default a missile flies at its channel's crosshair point ({@link Guidance#point}), as the sight says it. */
    private static final Map<UUID, BlockPos> CHANNELS = new ConcurrentHashMap<>();
    private static Guide guide = new Guide() {
        @Override
        public Optional<Target> target(ServerLevel level, UUID missile) {
            BlockPos channel = CHANNELS.get(missile);
            return channel == null ? Optional.empty() : Guidance.point(level, channel).map(p -> new Target(p, Vec3.ZERO, false, p));
        }

        @Override
        public void launch(ServerLevel level, UUID missile, BlockPos channel) {
            if (channel != null) CHANNELS.put(missile, channel.immutable());
        }
    };
    private static Toughness toughness = (level, state, pos) -> Math.min(state.getBlock().getExplosionResistance(), 1000);

    private Atgm() {}

    public static void init(IEventBus modBus) {
        ENTITIES.register(modBus);
        ROUNDS.forEach(TabSection.ATGM.items::add);
        TabSection.ATGM.items.addAll(List.of(STRAIGHT_TORPEDO, ACOUSTIC_TORPEDO, MODULAR_TORPEDO));
        TabSection.ATGM.items.addAll(MODULES);
        EraShots.ownHook(AtgmMissile.class);
        EraShots.ownHook(Torpedo.class);
        NeoForge.EVENT_BUS.addListener((AddReloadListenerEvent e) -> e.addListener(new Types()));
        if (FMLEnvironment.dist.isClient()) AtgmClient.init(modBus);
    }

    /** The fire control sets where missiles are steered. */
    public static void guide(Guide value) {
        guide = value;
    }

    /** CBC sets the armour toughness the warhead's jet is spent on; without it, blast resistance stands in. */
    public static void toughness(Toughness value) {
        toughness = value;
    }

    static void gone(UUID missile) {
        CHANNELS.remove(missile);
        AtgmScript.gone(missile);
    }

    static Guide guide() {
        return guide;
    }

    public static double toughness(ServerLevel level, BlockState state, BlockPos pos) {
        return toughness.of(level, state, pos);
    }

    public static Optional<AtgmType> type(ResourceLocation id) {
        return Optional.ofNullable(types.get(id));
    }

    /** The missile an item is, empty when it is none. */
    public static Optional<AtgmType> typeOf(ItemStack round) {
        return round.isEmpty() ? Optional.empty()
                : Optional.ofNullable(byAmmo.get(BuiltInRegistries.ITEM.getKey(round.getItem()))).map(t -> t.of(round));
    }

    /**
     * Launches the missile {@code round} is from {@code muzzle} along {@code dir}, bound to {@code channel}'s guidance;
     * a wire-guided one trails its wire from {@code anchor}, the muzzle in the launcher's block space;
     * empty when the item is no missile. The round is not taken from anywhere: the launcher does that. Without a
     * channel, the one whose weapon stands nearest the muzzle is taken ({@link Guidance#claim}).
     */
    public static Optional<UUID> launch(ServerLevel level, Vec3 muzzle, Vec3 dir, ItemStack round, BlockPos channel, Vec3 anchor) {
        Optional<AtgmType> type = typeOf(round);
        if (type.isEmpty() || dir.lengthSqr() < 1e-8) return Optional.empty();
        AtgmMissile missile = type.get().torpedo() == null
                ? new AtgmMissile(MISSILE.get(), level, type.get(), round, muzzle, dir.normalize(), anchor)
                : new Torpedo(level, type.get(), round, muzzle, dir.normalize(), anchor);
        if (!level.addFreshEntity(missile)) return Optional.empty();
        FarShells.track(missile);
        BlockPos guiding = channel != null ? channel : Guidance.claim(level, muzzle).orElse(null);
        guide.launch(level, missile.getUUID(), guiding);
        ModernArsenal.LOGGER.debug("[atgm] {} launched from {}, guided by {}", type.get().id(), AtgmWarhead.at(muzzle),
                guiding == null ? "nobody" : "channel " + guiding.toShortString());
        return Optional.of(missile.getUUID());
    }

    private static final class Types extends SimpleJsonResourceReloadListener {
        Types() {
            super(new Gson(), "modernarsenal_atgm");
        }

        @Override
        protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
            Map<ResourceLocation, AtgmType> all = new HashMap<>();
            Map<ResourceLocation, AtgmType> ammo = new HashMap<>();
            files.forEach((id, json) -> {
                if (!json.isJsonObject() || !ICondition.conditionsMatched(JsonOps.INSTANCE, json)) return;
                try {
                    AtgmType type = AtgmType.parse(id, json.getAsJsonObject());
                    all.put(id, type);
                    ammo.put(type.ammo(), type);
                } catch (RuntimeException e) {
                    ModernArsenal.LOGGER.warn("Bad missile type {}: {}", id, e.getMessage());
                }
            });
            types = Map.copyOf(all);
            byAmmo = Map.copyOf(ammo);
            ModernArsenal.LOGGER.info("Missile types: {}", all.keySet());
        }
    }
}
