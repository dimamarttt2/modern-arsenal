package dev.modernarsenal.weapons.atgm.client;

import dev.modernarsenal.weapons.WeaponsRegistries;
import dev.modernarsenal.weapons.atgm.AtgmMissile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import java.util.HashMap;
import java.util.Map;

/** What a missile leaves in the air while its engine burns: the smoke trail and the roar following it. */
final class AtgmEffects {

    /** Blocks between puffs of the trail, boosting and sustaining, and the most puffs a tick. */
    private static final double BOOST_STEP = 0.6, SUSTAIN_STEP = 1.4;
    private static final int MAX_PUFFS = 20;
    /** Blocks sound travels in a tick. */
    private static final double SOUND_SPEED = 17;

    /** Missiles in flight and where their nozzle was last tick. */
    private static final Map<AtgmMissile, Vec3> FLYING = new HashMap<>();

    static void init() {
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (e.getLevel().isClientSide && e.getEntity() instanceof AtgmMissile missile) {
                FLYING.put(missile, nozzle(missile));
                Minecraft.getInstance().getSoundManager().queueTickingSound(new Roar(missile));
            }
        });
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> tick());
    }

    private static Vec3 nozzle(AtgmMissile missile) {
        return missile.position().subtract(missile.heading().scale(AtgmMissileRenderer.NOZZLE));
    }

    private static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (FLYING.isEmpty() || mc.isPaused()) return;
        FLYING.keySet().removeIf(m -> m.isRemoved() || m.level() != mc.level);
        FLYING.replaceAll((missile, last) -> {
            Vec3 now = nozzle(missile);
            if (missile.motor() != AtgmMissile.COASTING) trail(mc.level, last, now, missile.motor() == AtgmMissile.BOOST);
            return now;
        });
    }

    private static void trail(ClientLevel level, Vec3 from, Vec3 to, boolean boost) {
        RandomSource random = level.random;
        int puffs = Mth.clamp((int) Math.ceil(from.distanceTo(to) / (boost ? BOOST_STEP : SUSTAIN_STEP)), 1, MAX_PUFFS);
        for (int i = 0; i < puffs; i++) {
            Vec3 at = from.lerp(to, (i + random.nextDouble()) / puffs);
            puff(level, boost || i % 2 == 0 ? ParticleTypes.CLOUD : ParticleTypes.SMOKE, at, 0.02);
            if (boost && i % 2 == 0) puff(level, ParticleTypes.SMALL_FLAME, at, 0.05);
        }
    }

    private static void puff(ClientLevel level, ParticleOptions kind, Vec3 at, double spread) {
        RandomSource random = level.random;
        level.addAlwaysVisibleParticle(kind, true, at.x, at.y, at.z, (random.nextDouble() - 0.5) * spread,
                (random.nextDouble() - 0.5) * spread, (random.nextDouble() - 0.5) * spread);
    }

    /** The engine heard from the missile, its pitch bent by how fast it comes or goes. */
    private static final class Roar extends AbstractTickableSoundInstance {
        private final AtgmMissile missile;
        private double distance = -1;

        Roar(AtgmMissile missile) {
            super(WeaponsRegistries.ATGM_MOTOR.get(), SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
            this.missile = missile;
            looping = true;
            volume = 1;
            follow();
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }

        @Override
        public void tick() {
            if (missile.isRemoved()) {
                stop();
                return;
            }
            follow();
            float want = switch (missile.motor()) {
                case AtgmMissile.BOOST -> 1;
                case AtgmMissile.SUSTAIN -> 0.7f;
                default -> 0;
            };
            volume += Mth.clamp(want - volume, -0.08f, 0.08f);
        }

        private void follow() {
            x = missile.getX();
            y = missile.getY();
            z = missile.getZ();
            double now = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceTo(missile.position());
            if (distance >= 0) pitch = (float) Mth.clamp(1 - (now - distance) / SOUND_SPEED, 0.6, 1.5);
            distance = now;
        }
    }

    private AtgmEffects() {}
}
