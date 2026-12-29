package dev.modernarsenal.compat.tracks;

import dev.modernarsenal.compat.offroad.OffroadClient;
import dev.qwxon.tracks.content.blocks.wheel_mount.AdjustableWheelMountRenderer;

final class TracksClient {

    static void init() {
        OffroadClient.renderer(AdjustableWheelMountRenderer::new);
    }

    private TracksClient() {}
}
