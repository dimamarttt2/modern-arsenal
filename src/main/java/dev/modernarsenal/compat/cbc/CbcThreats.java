package dev.modernarsenal.compat.cbc;

import dev.modernarsenal.core.era.Threat;
import dev.modernarsenal.core.era.ThreatNames;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What a CBC round is to reactive armour, read from its class name (CBC and its addons name rounds
 * {@code APFSDSShotProjectile}, {@code HEATShellProjectile}...; see {@link ThreatNames}). Power is the round's mass times its speed.
 */
public final class CbcThreats {

    private static final Map<Class<?>, Threat.Kind> KINDS = new ConcurrentHashMap<>();

    public static Threat of(AbstractCannonProjectile projectile) {
        Threat.Kind kind = KINDS.computeIfAbsent(projectile.getClass(), CbcThreats::kind);
        return new Threat(kind, projectile.getProjectileMass() * projectile.getDeltaMovement().length());
    }

    private static Threat.Kind kind(Class<?> type) {
        Threat.Kind kind = ThreatNames.kind(type.getSimpleName());
        return kind != null ? kind : Threat.Kind.FULL_BORE;
    }

    private CbcThreats() {}
}
