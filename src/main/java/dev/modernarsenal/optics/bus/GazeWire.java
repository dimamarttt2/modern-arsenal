package dev.modernarsenal.optics.bus;

import com.verr1.synaxis.foundation.controllerwire.ControllerWireChannels;
import com.verr1.synaxis.foundation.controllerwire.ControllerWireNetworkManager;
import com.verr1.synaxis.foundation.input.ControlChairButton;
import com.verr1.synaxis.foundation.network.SynaxisPackets;
import dev.modernarsenal.optics.block.SightBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.Optional;

/**
 * The operator's controls on Synaxis controller wires: the aim signal {@code x+ x- y+ y-} (0..15, held until the
 * barrel reaches the gaze), then the control chair's {@code roll± thrust±}, {@code occupied}, {@code accepting_input}
 * and buttons {@code b0..b31}.
 */
public final class GazeWire {

    /** Channels of the gaze axes (aim x, aim y, roll, thrust), positive then negative. */
    private static final String[][] AXES = {
            {"x+", "x-"},
            {"y+", "y-"},
            {ControllerWireChannels.ROLL_POSITIVE, ControllerWireChannels.ROLL_NEGATIVE},
            {ControllerWireChannels.THRUST_POSITIVE, ControllerWireChannels.THRUST_NEGATIVE}};

    public static final List<String> CHANNELS = channels();

    private static List<String> channels() {
        List<String> all = new java.util.ArrayList<>();
        for (String[] axis : AXES) all.addAll(List.of(axis));
        all.add(ControllerWireChannels.OCCUPIED);
        all.add(ControllerWireChannels.ACCEPTING_INPUT);
        for (ControlChairButton button : ControlChairButton.values()) all.add(ControllerWireChannels.button(button));
        return List.copyOf(all);
    }

    public static void publish(Level level, BlockPos source, Optional<SightBlockEntity.Gaze> gaze) {
        float[] axes = gaze.map(SightBlockEntity.Gaze::axes).orElse(new float[AXES.length]);
        for (int i = 0; i < AXES.length; i++) {
            double v = axes[i];
            ControllerWireNetworkManager.setSignal(level, source, AXES[i][0], analog(v));
            ControllerWireNetworkManager.setSignal(level, source, AXES[i][1], analog(-v));
        }
        int used = gaze.isPresent() ? 15 : 0;
        ControllerWireNetworkManager.setSignal(level, source, ControllerWireChannels.OCCUPIED, used);
        ControllerWireNetworkManager.setSignal(level, source, ControllerWireChannels.ACCEPTING_INPUT, used);
        long buttons = gaze.map(SightBlockEntity.Gaze::buttons).orElse(0L);
        for (ControlChairButton button : ControlChairButton.values()) {
            ControllerWireNetworkManager.setSignal(level, source, ControllerWireChannels.button(button),
                    (buttons >>> button.ordinal() & 1L) != 0 ? 15 : 0);
        }
    }

    public static void clear(Level level, BlockPos source) {
        if (level != null && !level.isClientSide) ControllerWireNetworkManager.clearSignals(level, source);
    }

    /** The block is gone for good: its wires go too. */
    public static void remove(Level level, BlockPos source) {
        if (level instanceof ServerLevel server && ControllerWireNetworkManager.removeAllFromSource(level, source)) {
            SynaxisPackets.syncControllerWireInDimension(server);
        }
    }

    private static int analog(double v) {
        return Mth.clamp((int) Math.round(Mth.clamp(v, 0, 1) * 15), 0, 15);
    }

    private GazeWire() {}
}
