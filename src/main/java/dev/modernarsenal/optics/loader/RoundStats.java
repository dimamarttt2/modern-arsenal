package dev.modernarsenal.optics.loader;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.ballistics.Shot;
import dev.modernarsenal.weapons.atgm.Atgm;
import dev.modernarsenal.weapons.atgm.AtgmType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.DoubleBinaryOperator;
import java.util.function.Function;

/**
 * A round's figures for the sight: the letter of its kind, the armour toughness it goes through square on at the
 * muzzle, its blast, its speed (blocks a tick); 0 where unknown. CBC's and its addons' rounds are read from their
 * {@code munition_properties} data, our missiles from their profiles.
 */
public record RoundStats(String letter, float pierce, float blast, float speed) {

    private record Munition(float mass, float blast, float addedCharge) {}

    private static final List<Function<ItemStack, ResourceLocation>> TYPES = new ArrayList<>();
    private static final Map<ResourceLocation, Optional<Munition>> MUNITIONS = new HashMap<>();
    private static Map<ResourceLocation, Item> items;
    private static DoubleBinaryOperator armour = (mass, speed) -> mass * speed;

    public static void init() {
        NeoForge.EVENT_BUS.addListener((AddReloadListenerEvent e) ->
                e.addListener((ResourceManagerReloadListener) manager -> MUNITIONS.clear()));
    }

    /** Mods with rounds of their own say which projectile an item is, null for other items. */
    public static void registerType(Function<ItemStack, ResourceLocation> type) {
        TYPES.add(type);
    }

    /** The toughness a projectile of a mass goes through at a speed. */
    public static void pierce(DoubleBinaryOperator value) {
        armour = value;
    }

    /** The projectile an item is; items without one of their own are taken for the projectile of the same id. */
    public static ResourceLocation type(ItemStack stack) {
        Optional<AtgmType> missile = Atgm.typeOf(stack);
        if (missile.isPresent()) return missile.get().id();
        for (var f : TYPES) {
            ResourceLocation type = f.apply(stack);
            if (type != null) return type;
        }
        return BuiltInRegistries.ITEM.getKey(stack.getItem());
    }

    /** The item of a projectile, empty when no item is known for it. */
    static ItemStack item(ResourceLocation type) {
        if (items == null) {
            Map<ResourceLocation, Item> all = new HashMap<>();
            for (Item item : BuiltInRegistries.ITEM) {
                for (var f : TYPES) {
                    ResourceLocation of = f.apply(item.getDefaultInstance());
                    if (of != null) all.putIfAbsent(of, item);
                }
            }
            items = all;
        }
        Item item = items.get(type);
        if (item == null) item = BuiltInRegistries.ITEM.getOptional(type).orElse(null);
        return item == null ? ItemStack.EMPTY : new ItemStack(item);
    }

    /** A round not loaded yet: {@code shot} is what the gun fires or fired last, whose charge this one would have. */
    public static RoundStats of(ServerLevel level, ItemStack stack, Shot shot) {
        Optional<AtgmType> missile = Atgm.typeOf(stack);
        if (missile.isPresent()) return missile(missile.get());
        ResourceLocation type = type(stack);
        if (shot == null || shot.type().equals(type)) return of(level, type, shot == null ? 0 : shot.speed());
        return of(level, type, shot.speed() - added(level, shot.type()) + added(level, type));
    }

    static RoundStats of(ServerLevel level, ResourceLocation type, double speed) {
        Munition m = munition(level, type).orElse(new Munition(0, 0, 0));
        return new RoundStats(Shot.roundOf(type), (float) armour.applyAsDouble(m.mass, speed), m.blast, (float) speed);
    }

    static RoundStats missile(AtgmType type) {
        return new RoundStats("К", (float) (type.penetrationMm() / Atgm.MM_PER_TOUGHNESS), type.blast(), (float) type.maxSpeed());
    }

    private static float added(ServerLevel level, ResourceLocation type) {
        return munition(level, type).map(Munition::addedCharge).orElse(0f);
    }

    private static Optional<Munition> munition(ServerLevel level, ResourceLocation type) {
        return MUNITIONS.computeIfAbsent(type, t -> level.getServer().getResourceManager()
                .getResource(t.withPath(p -> "munition_properties/projectiles/" + p + ".json")).map(resource -> {
                    try (Reader reader = resource.openAsReader()) {
                        JsonObject o = JsonParser.parseReader(reader).getAsJsonObject();
                        float blast = 0;
                        for (String key : new String[]{"explosive_power", "explosion_power", "block_damaging_explosive_power"}) {
                            blast = Math.max(blast, GsonHelper.getAsFloat(o, key, 0));
                        }
                        return new Munition(GsonHelper.getAsFloat(o, "durability_mass", 0), blast,
                                GsonHelper.getAsFloat(o, "added_charge_power", 0));
                    } catch (Exception e) {
                        ModernArsenal.LOGGER.warn("Unreadable munition properties of {}: {}", t, e.toString());
                        return null;
                    }
                }));
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("letter", letter);
        tag.putFloat("pierce", pierceRounded());
        tag.putFloat("blast", blast);
        tag.putFloat("speed", speed);
        return tag;
    }

    private float pierceRounded() {
        return Math.round(pierce * 10) / 10f;
    }

    /** The short name of the kind in the player's language; the letter itself is what scripts and sight files know. */
    public Component kind() {
        return switch (letter) {
            case "Б" -> Component.translatable("optics.modernarsenal.round.kind.ap");
            case "К" -> Component.translatable("optics.modernarsenal.round.kind.heat");
            case "О" -> Component.translatable("optics.modernarsenal.round.kind.he");
            default -> Component.literal(letter);
        };
    }

    static RoundStats load(CompoundTag tag) {
        return new RoundStats(tag.getString("letter"), tag.getFloat("pierce"), tag.getFloat("blast"), tag.getFloat("speed"));
    }
}
