package dev.modernarsenal.armor.era;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.core.era.Threat;
import dev.modernarsenal.core.era.ThreatNames;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * Reactive armour against every round, whatever mod fires it. CBC rounds have their own hook (their mass is their
 * penetration); every other projectile entity, the missiles other mods build as contraptions, and rounds that are
 * not entities at all (through {@link #strike}) meet the modules here, before they move. What a round is comes from
 * the entity type tags {@code modernarsenal:era_threat/<kind>}, else from its names ({@link ThreatNames}); a
 * projectile none of them names is let through.
 * <p>
 * Other mods' rounds carry no penetration this mod can lower, so a hit tells on what they have: a shaped charge
 * broken up by the module is spent on it, a kinetic round leaves slower by the share it lost, a bullet or fragment
 * stops in the cover, a high-explosive round goes on and bursts on the armour.
 */
public final class EraShots {

    /** A round's mass as CBC counts it, by kind, for rounds that do not say: power is this times the speed. */
    private static final Map<Threat.Kind, Double> MASS = Map.of(Threat.Kind.ROD, 7.0, Threat.Kind.FULL_BORE, 3.0,
            Threat.Kind.HE, 8.0, Threat.Kind.HEAT, 8.0, Threat.Kind.HEAT_TANDEM, 8.0, Threat.Kind.BULLET, 0.5);
    /** A shaped charge that keeps less than this of its jet is spent on the module. */
    private static final double JET_SPENT = 0.5;
    /** Slower than this (blocks per tick) a projectile is lying or falling, not flying. */
    private static final double MIN_SPEED = 0.3;
    /** The kinds, the most dangerous first. */
    private static final List<Threat.Kind> TAGGED = List.of(Threat.Kind.HEAT_TANDEM, Threat.Kind.HEAT, Threat.Kind.ROD,
            Threat.Kind.FULL_BORE, Threat.Kind.HE, Threat.Kind.BULLET);
    private static final Map<Threat.Kind, TagKey<EntityType<?>>> TAGS = new ConcurrentHashMap<>();

    /** Projectile classes another hook handles. */
    private static final Set<Class<?>> OWN_HOOK = new CopyOnWriteArraySet<>();
    private static final Map<EntityType<?>, Optional<Threat.Kind>> KINDS = new ConcurrentHashMap<>();
    private static final Map<Entity, Optional<Threat.Kind>> CONTRAPTIONS = new WeakHashMap<>();

    /** What happens to a round after the modules on its way. */
    public enum Outcome { NONE, STOPPED, SLOWED }

    /** The result for a round: the outcome and, when slowed, the share of its speed left. */
    public record Result(Outcome outcome, double keep) {
        static final Result NONE = new Result(Outcome.NONE, 1);
    }

    public static void init() {
        for (Threat.Kind kind : TAGGED) {
            TAGS.put(kind, TagKey.create(Registries.ENTITY_TYPE,
                    ModernArsenal.id("era_threat/" + kind.name().toLowerCase(Locale.ROOT))));
        }
        NeoForge.EVENT_BUS.addListener(EraShots::onTick);
    }

    /** Projectiles of this class (and its subclasses) meet the modules through a hook of their own. */
    public static void ownHook(Class<?> type) {
        OWN_HOOK.add(type);
    }

    private static void onTick(EntityTickEvent.Pre event) {
        Entity entity = event.getEntity();
        if (!(entity instanceof Projectile || entity instanceof AbstractContraptionEntity)
                || !(entity.level() instanceof ServerLevel level) || !EraNodeBlockEntity.any(level)) return;
        Vec3 velocity = entity.getDeltaMovement();
        if (velocity.lengthSqr() < MIN_SPEED * MIN_SPEED || hooked(entity.getClass())) return;
        Threat.Kind kind = kind(entity);
        if (kind == null) return;
        Vec3 from = entity.position();
        Result result = strike(level, from, from.add(velocity), kind, velocity.length());
        switch (result.outcome()) {
            case STOPPED -> entity.discard();
            case SLOWED -> {
                entity.setDeltaMovement(velocity.scale(result.keep()));
                entity.hurtMarked = true;
            }
            case NONE -> {}
        }
    }

    /**
     * A round of {@code kind} flies {@code from → to} at {@code speed} blocks per tick this tick: the modules on its
     * way act on it, and the result says what is left of it.
     */
    public static Result strike(ServerLevel level, Vec3 from, Vec3 to, Threat.Kind kind, double speed) {
        if (!EraNodeBlockEntity.any(level)) return Result.NONE;
        double left = EraHits.strike(level, from, to, new Threat(kind, MASS.get(kind) * speed));
        if (left >= 1) return Result.NONE;
        return switch (kind) {
            case HEAT, HEAT_TANDEM -> left < JET_SPENT ? new Result(Outcome.STOPPED, 0) : Result.NONE;
            case ROD, FULL_BORE -> left <= 0 ? new Result(Outcome.STOPPED, 0) : new Result(Outcome.SLOWED, left);
            case BULLET -> new Result(Outcome.STOPPED, 0);
            case HE -> Result.NONE;
        };
    }

    private static boolean hooked(Class<?> type) {
        for (Class<?> own : OWN_HOOK) if (own.isAssignableFrom(type)) return true;
        return false;
    }

    private static Threat.Kind kind(Entity entity) {
        if (entity instanceof AbstractContraptionEntity contraption) {
            synchronized (CONTRAPTIONS) {
                return CONTRAPTIONS.computeIfAbsent(entity, e -> Optional.ofNullable(warhead(contraption))).orElse(null);
            }
        }
        return KINDS.computeIfAbsent(entity.getType(), type -> Optional.ofNullable(kind(type, entity.getClass()))).orElse(null);
    }

    private static Threat.Kind kind(EntityType<?> type, Class<?> cls) {
        for (Threat.Kind kind : TAGGED) {
            if (type.is(TAGS.get(kind))) return kind;
        }
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        return ThreatNames.kind(id.getPath(), cls.getSimpleName());
    }

    /**
     * A missile built as a contraption (CBC Modern Warfare's munitions contraption) is what its warhead is: the most
     * dangerous of its shell blocks; any other contraption is no round.
     */
    private static Threat.Kind warhead(AbstractContraptionEntity entity) {
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        if (!id.getPath().contains("munition") || entity.getContraption() == null) return null;
        int best = TAGGED.indexOf(Threat.Kind.HE);
        for (StructureTemplate.StructureBlockInfo info : entity.getContraption().getBlocks().values()) {
            String block = BuiltInRegistries.BLOCK.getKey(info.state().getBlock()).getPath();
            if (!block.contains("shell") && !block.contains("shot") && !block.contains("warhead")) continue;
            Threat.Kind kind = ThreatNames.kind(block);
            if (kind != null) best = Math.min(best, TAGGED.indexOf(kind));
        }
        return TAGGED.get(best);
    }

    private EraShots() {}
}
