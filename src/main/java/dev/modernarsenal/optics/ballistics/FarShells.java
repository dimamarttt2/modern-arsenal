package dev.modernarsenal.optics.ballistics;

import dev.modernarsenal.MAConfig;
import dev.modernarsenal.optics.ballistics.client.FarShellsClient;
import dev.modernarsenal.weapons.atgm.AtgmMissile;
import dev.modernarsenal.weapons.atgm.Torpedo;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

/**
 * Shells of every gun we fire for (CBC and its addons, Mianbao's) and our guided missiles, wherever they fly. The server only ticks an
 * entity inside loaded chunks, so the chunks a shell will cross in the next few ticks are loaded ahead of it
 * (without generating new ones) and it flies on as itself, hits and all. A client is sent entities only within its
 * view distance, so every tick the players around each moving shell are told where it is and what it is; clients
 * draw the ones they have no entity of with the shell's own renderer.
 */
public final class FarShells {

    /** Players this far (horizontally) from a shell see it. */
    static final double RANGE = 2048;

    private static final List<Entity> SHELLS = new ArrayList<>();
    private static BiConsumer<ServerLevel, ChunkPos> loader;

    public static void init(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(FarShells::tick);
        NeoForge.EVENT_BUS.addListener(GunTables::onReload);
        if (FMLEnvironment.dist.isClient()) FarShellsClient.init();
        modBus.addListener((RegisterPayloadHandlersEvent e) -> e.registrar("1")
                .playToClient(FarShellPacket.TYPE, FarShellPacket.CODEC, (p, ctx) -> FarShellsClient.accept(p)));
    }

    /** A shell just fired, to follow until it is gone. */
    public static void track(Entity shell) {
        SHELLS.add(shell);
    }

    /** How a chunk is kept loaded for a passing shell (Ritchie's Projectile Lib, which CBC loads its own with). */
    public static void setChunkLoader(BiConsumer<ServerLevel, ChunkPos> chunkLoader) {
        loader = chunkLoader;
    }

    private static void tick(ServerTickEvent.Post event) {
        SHELLS.removeIf(Entity::isRemoved);
        if (SHELLS.isEmpty()) return;
        int ahead = loader == null ? 0 : MAConfig.SHELL_LOAD_AHEAD_TICKS.get();
        for (ServerLevel level : event.getServer().getAllLevels()) {
            LongOpenHashSet chunks = new LongOpenHashSet();
            List<FarShellPacket.Shell> moving = new ArrayList<>();
            for (Entity shell : SHELLS) {
                if (shell.level() != level) continue;
                Vec3 pos = shell.position();
                Vec3 velocity = shell.getDeltaMovement();
                // a shell stopped at unloaded chunks still has its velocity: the chunks it is held at come first
                for (int t = 0; t <= ahead && ahead > 0; t++) {
                    Vec3 p = pos.add(velocity.scale(t));
                    chunks.add(ChunkPos.asLong(Mth.floor(p.x) >> 4, Mth.floor(p.z) >> 4));
                }
                // under water there is nothing to see from afar
                if (shell instanceof Torpedo) continue;
                if (pos.distanceToSqr(shell.xo, shell.yo, shell.zo) < 1e-6) continue;
                moving.add(new FarShellPacket.Shell(shell.getId(), BuiltInRegistries.ENTITY_TYPE.getId(shell.getType()),
                        shell instanceof AtgmMissile missile ? Item.getId(missile.getItem().getItem()) : 0,
                        pos, velocity));
            }
            chunks.forEach(c -> loader.accept(level, new ChunkPos(c)));
            if (moving.isEmpty()) continue;
            for (ServerPlayer player : level.players()) {
                List<FarShellPacket.Shell> near = new ArrayList<>();
                for (FarShellPacket.Shell s : moving) {
                    Vec3 d = s.pos().subtract(player.position());
                    if (d.x * d.x + d.z * d.z < RANGE * RANGE) near.add(s);
                }
                if (!near.isEmpty()) PacketDistributor.sendToPlayer(player, new FarShellPacket(near));
            }
        }
    }

    private FarShells() {}
}
