package dev.modernarsenal.optics.client;

import dev.modernarsenal.optics.SightReticle;
import dev.modernarsenal.optics.sight.Look;
import org.jetbrains.annotations.Nullable;

/** The looks behind the keys of {@link dev.modernarsenal.optics.SightKeys}, from the sight files this client has. */
public final class SightLooks {

    /** The look of the key's sight file; null while a linked one is not read. */
    @Nullable
    public static Look of(String key, boolean thermal) {
        String[] parts = key.split(";", 3);
        if (parts.length < 3) return Look.NONE;
        SightReticle reticle = SightReticle.valueOf(parts[0]);
        if (!reticle.linked()) return SightStyles.get(reticle).look();
        CustomSights.Loaded custom = CustomSights.get(parts[2], thermal);
        return custom == null ? null : custom.style().look();
    }

    private SightLooks() {}
}
