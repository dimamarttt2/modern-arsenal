package dev.modernarsenal.compat.tweakedcontrollers;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.compat.CompatModule;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;

/** Create: Tweaked Controllers: binoculars work beside its controller, as beside Create's own. */
public final class TweakedControllersCompat implements CompatModule {

    @Override
    public void init(IEventBus modBus) {
        if (FMLEnvironment.dist.isClient()) TweakedControllersClient.init();
        ModernArsenal.LOGGER.info("Create: Tweaked Controllers integration on");
    }
}
