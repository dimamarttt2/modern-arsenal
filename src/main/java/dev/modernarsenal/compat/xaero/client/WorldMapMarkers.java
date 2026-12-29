package dev.modernarsenal.compat.xaero.client;

import xaero.common.IXaeroMinimap;
import xaero.map.WorldMap;
import xaero.map.mods.minimap.element.MinimapElementRendererWrapper;

/** The shell dots on the world map: a minimap element renderer wrapped the way the world map wraps the radar. */
final class WorldMapMarkers {

    static boolean register(ShellMarkers markers, IXaeroMinimap hud) {
        if (WorldMap.mapElementRenderHandler == null) return false;
        WorldMap.mapElementRenderHandler.add(MinimapElementRendererWrapper.Builder.begin(markers).setModMain(hud)
                .setShouldRenderSupplier(() -> true).setOrder(110).build());
        return true;
    }

    private WorldMapMarkers() {}
}
