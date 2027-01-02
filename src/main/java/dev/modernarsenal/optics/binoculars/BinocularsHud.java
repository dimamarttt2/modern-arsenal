package dev.modernarsenal.optics.binoculars;

import dev.modernarsenal.optics.ballistics.Ballistics;
import dev.modernarsenal.optics.ballistics.GunLayer;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.optics.block.SightBlockEntity;
import dev.modernarsenal.optics.item.BinocularsLinks;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * While a player holds binoculars, how every weapon of the ticked channels is laid: its barrel and where it has to
 * point for the station's point, in the world and in the hull's frame. The weapon the ballistics is for has the
 * station's own aim; the others are solved for the same point with their own shot, or the line to it while unknown.
 */
public final class BinocularsHud {

    private static final int PERIOD = 5;
    /** Who is shown the HUD, and the weapons last sent to them: those go again only when changed. */
    private static final Map<UUID, Map<Integer, CompoundTag>> SHOWN = new HashMap<>();
    /** Solvers of the weapons the station does not lay for: each keeps its last solution. */
    private static final Map<GlobalPos, GunLayer.Solver> SOLVERS = new HashMap<>();

    public static void tick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % PERIOD != 0) return;
        if (SOLVERS.size() > 512) SOLVERS.clear();
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            BinocularsLinks links = Binoculars.held(player).map(Binoculars::links).orElse(null);
            if (links == null) {
                if (SHOWN.remove(player.getUUID()) != null) PacketDistributor.sendToPlayer(player, new BinocularsHudPacket(List.of()));
                continue;
            }
            Map<Integer, CompoundTag> weapons = new HashMap<>();
            PacketDistributor.sendToPlayer(player, new BinocularsHudPacket(channels(player, links, weapons)));
            if (!weapons.equals(SHOWN.put(player.getUUID(), weapons))) {
                PacketDistributor.sendToPlayer(player, new BinocularsWeaponsPacket(weapons));
            }
        }
    }

    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        SHOWN.remove(event.getEntity().getUUID());
    }

    private static List<BinocularsHudPacket.Channel> channels(ServerPlayer player, BinocularsLinks links, Map<Integer, CompoundTag> views) {
        List<BinocularsHudPacket.Channel> out = new ArrayList<>();
        ServerLevel level = player.serverLevel();
        for (int i = 0; i < links.links().size(); i++) {
            BinocularsLinks.Link link = links.links().get(i);
            BlockPos pos = link.pos().pos();
            if (!link.on() || !link.pos().dimension().equals(level.dimension()) || !level.hasChunkAt(pos)
                    || !(level.getBlockEntity(pos) instanceof OpticsModuleBlockEntity module)) continue;
            Optional<SightBlockEntity> sight = module.sight().filter(level::hasChunkAt)
                    .map(level::getBlockEntity).filter(SightBlockEntity.class::isInstance).map(SightBlockEntity.class::cast);
            SightBlockEntity.Aim aim = sight.flatMap(s -> s.station(pos)).map(SightBlockEntity.Station::aim)
                    .orElse(SightBlockEntity.Aim.IDLE);
            SubLevel hull = sight.map(s -> Sable.HELPER.getContaining(level, s.getBlockPos())).orElse(null);
            module.watchLoader();
            views.put(i, module.saveWeaponsView());
            List<BlockPos> weapons = module.weapons();
            List<BinocularsHudPacket.Weapon> list = new ArrayList<>();
            for (int j = 0; j < weapons.size(); j++) {
                boolean selected = j == module.weapon();
                list.add(weapon(level, weapons.get(j), module.weaponName(j), selected, aim, hull));
            }
            out.add(new BinocularsHudPacket.Channel(i + 1, aim.aiming() && aim.point() != null, list));
        }
        return out;
    }

    private static BinocularsHudPacket.Weapon weapon(ServerLevel level, BlockPos pos, String name, boolean selected,
                                                     SightBlockEntity.Aim aim, SubLevel hull) {
        Vec3 now = Ballistics.axis(level, pos);
        Vec3 need = null;
        if (aim.aiming() && aim.point() != null) {
            need = selected && aim.target() != null ? new Vec3(aim.target().x, aim.target().y, aim.target().z) : solve(level, pos, aim.point());
        }
        float error = now == null || need == null ? Float.NaN
                : (float) Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, now.normalize().dot(need.normalize())))));
        return new BinocularsHudPacket.Weapon(name, level.getBlockState(pos).getBlock().getDescriptionId(), selected,
                angles(now), angles(need), angles(local(hull, now)), angles(local(hull, need)), error);
    }

    /** Where a weapon the station does not lay for has to point: its own shot to the point, else the line to it. */
    private static Vec3 solve(ServerLevel level, BlockPos pos, Vec3 point) {
        GunLayer layer = GunLayer.of(level, pos);
        GunLayer.Solver solver = SOLVERS.computeIfAbsent(GlobalPos.of(level.dimension(), pos), p -> layer.solver());
        GunLayer.Aim solved = solver.solve(level, point);
        if (solved != null) return solved.dir();
        SubLevel body = Sable.HELPER.getContaining(level, pos);
        Vec3 centre = Vec3.atCenterOf(pos);
        if (body != null) centre = body.logicalPose().transformPosition(centre);
        return point.subtract(centre).normalize();
    }

    private static Vec3 local(SubLevel hull, Vec3 world) {
        return world == null || hull == null ? world : hull.logicalPose().transformNormalInverse(world);
    }

    /** Azimuth from north (-Z) clockwise and elevation, degrees; NaN for none. */
    static float[] angles(Vec3 dir) {
        if (dir == null || dir.lengthSqr() < 1e-12) return new float[]{Float.NaN, Float.NaN};
        Vec3 d = dir.normalize();
        float az = d.horizontalDistanceSqr() < 1e-9 ? Float.NaN : (float) ((Math.toDegrees(Math.atan2(d.x, -d.z)) + 360) % 360);
        return new float[]{az, (float) Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, d.y))))};
    }

    private BinocularsHud() {}
}
