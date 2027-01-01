package dev.modernarsenal.optics.ballistics;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.WeaponInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.conditions.ICondition;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Guns whose rounds are known before they fire, from data tables ({@code data/<ns>/modernarsenal_guns/*.json}): for
 * each gun block, what each round in its first slot leaves as (projectile, speed, how much it is lifted above the
 * barrel, where the muzzle is from the block's centre), and how projectiles fly.
 */
public final class GunTables extends SimpleJsonResourceReloadListener {

    private record Round(Set<ResourceLocation> ammo, ResourceLocation projectile, double speed, double lift) {}

    private record Gun(double forward, double up, List<Round> rounds) {}

    /** A projectile's step: its velocity is kept by {@code keep} and loses {@code fall} upward each tick. */
    public record Flight(double keep, double fall) {}

    private static volatile Map<ResourceLocation, Gun> guns = Map.of();
    private static volatile Map<ResourceLocation, Flight> flights = Map.of();

    private GunTables() {
        super(new Gson(), "modernarsenal_guns");
    }

    static void onReload(AddReloadListenerEvent event) {
        event.addListener(new GunTables());
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, Gun> g = new HashMap<>();
        Map<ResourceLocation, Flight> f = new HashMap<>();
        files.forEach((file, json) -> {
            if (!json.isJsonObject() || !ICondition.conditionsMatched(JsonOps.INSTANCE, json)) return;
            JsonObject root = json.getAsJsonObject();
            for (JsonElement e : GsonHelper.getAsJsonArray(root, "guns", new JsonArray())) {
                JsonObject gun = e.getAsJsonObject();
                List<Round> rounds = GsonHelper.getAsJsonArray(gun, "rounds").asList().stream().map(r -> {
                    JsonObject o = r.getAsJsonObject();
                    Set<ResourceLocation> ammo = new HashSet<>();
                    for (JsonElement a : GsonHelper.getAsJsonArray(o, "ammo", new JsonArray())) ammo.add(ResourceLocation.parse(a.getAsString()));
                    return new Round(ammo, ResourceLocation.parse(GsonHelper.getAsString(o, "projectile")),
                            GsonHelper.getAsDouble(o, "speed"), GsonHelper.getAsDouble(o, "lift", 0));
                }).toList();
                Gun parsed = new Gun(GsonHelper.getAsDouble(gun, "forward", 0.5), GsonHelper.getAsDouble(gun, "up", 0), rounds);
                for (JsonElement b : GsonHelper.getAsJsonArray(gun, "blocks")) g.put(ResourceLocation.parse(b.getAsString()), parsed);
            }
            GsonHelper.getAsJsonObject(root, "flights", new JsonObject()).entrySet().forEach(en -> {
                JsonObject o = en.getValue().getAsJsonObject();
                f.put(ResourceLocation.parse(en.getKey()), new Flight(GsonHelper.getAsDouble(o, "keep"), GsonHelper.getAsDouble(o, "fall")));
            });
        });
        guns = Map.copyOf(g);
        flights = Map.copyOf(f);
        ModernArsenal.LOGGER.info("Gun tables: {} guns, {} flights", g.size(), f.size());
    }

    public static Flight flight(ResourceLocation projectile) {
        return flights.get(projectile);
    }

    public static boolean known(ServerLevel level, BlockPos pos) {
        return level.isLoaded(pos) && guns.containsKey(BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()));
    }

    /** The shot the gun at {@code pos} would fire now by its table, in the frame its block is in; null if none. */
    public static Shot shot(ServerLevel level, BlockPos pos) {
        if (guns.isEmpty() || !level.isLoaded(pos)) return null;
        BlockState state = level.getBlockState(pos);
        Gun gun = guns.get(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
        Direction facing = gun == null ? null : facing(state);
        if (facing == null) return null;
        WeaponInfo info = WeaponInfo.of(level, pos);
        ItemStack ammo = info == null ? ItemStack.EMPTY : info.ammo();
        ResourceLocation item = ammo.isEmpty() ? null : BuiltInRegistries.ITEM.getKey(ammo.getItem());
        for (Round round : gun.rounds) {
            if (!round.ammo.isEmpty() && (item == null || !round.ammo.contains(item))) continue;
            Vec3 step = Vec3.atLowerCornerOf(facing.getNormal());
            Vec3 muzzle = Vec3.atCenterOf(pos).add(step.scale(gun.forward)).add(0, gun.up, 0);
            return new Shot(muzzle, step.add(0, round.lift, 0).normalize(), round.speed, 0, round.projectile,
                    new CompoundTag(), Shot.roundOf(round.projectile), 0);
        }
        return null;
    }

    /** The way a gun block points: its {@code facing}, else the positive end of its {@code axis}. */
    private static Direction facing(BlockState state) {
        for (Property<?> p : state.getProperties()) {
            Object v = state.getValue(p);
            if (p.getName().equals("facing") && v instanceof Direction d) return d;
            if (p.getName().equals("axis") && v instanceof Direction.Axis a) return Direction.fromAxisAndDirection(a, Direction.AxisDirection.POSITIVE);
        }
        return null;
    }
}
