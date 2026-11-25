package dev.modernarsenal;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;

public final class MAConfig {

    // STARTUP: loaded as soon as it is registered, so the constructor can already read it.
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> DISABLED_INTEGRATIONS;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        DISABLED_INTEGRATIONS = builder
                .comment("Integrations to skip even when their mod is installed, by mod id (e.g. \"synaxis\").")
                .defineListAllowEmpty("disabledIntegrations", List.of(), () -> "", o -> o instanceof String);
        SPEC = builder.build();
    }

    private MAConfig() {}
}
