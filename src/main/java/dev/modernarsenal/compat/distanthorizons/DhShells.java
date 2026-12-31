package dev.modernarsenal.compat.distanthorizons;

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeGenericRenderSetupEvent;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiEventParam;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiRenderParam;
import com.seibel.distanthorizons.api.objects.math.DhApiMat4f;
import dev.modernarsenal.optics.ballistics.client.FarShellsClient;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;

/**
 * Shells past the loaded terrain drawn as their own models inside Distant Horizons' pass, over its terrain's depth
 * and under its fog: drawn by the world renderer they do not show there. Drawn before DH sets up its generic objects,
 * inside {@link DhPass}.
 */
final class DhShells {

    /** DH draws its generic objects twice a frame (with and without SSAO): the shells go into the first. */
    private static long drawnFrame = -1;

    static void init() {
        FarShellsClient.setFarPass(true);
        DhApi.events.bind(DhApiBeforeGenericRenderSetupEvent.class, new DhApiBeforeGenericRenderSetupEvent() {
            @Override
            public void beforeSetup(DhApiEventParam<DhApiRenderParam> event) {
                draw(event.value);
            }
        });
    }

    private static void draw(DhApiRenderParam param) {
        long frame = Minecraft.getInstance().getFrameTimeNs();
        if (frame == drawnFrame) return;
        drawnFrame = frame;
        DhPass.draw(() -> {
            // a perspective's -1 sits in its bottom row: there in DH's array order means row-major
            boolean rowMajor = Math.abs(param.dhProjectionMatrix.m32 + 1) < 1e-3;
            FarShellsClient.drawBeyond(matrix(param.dhProjectionMatrix, rowMajor), matrix(param.dhModelViewMatrix, rowMajor));
        });
    }

    private static Matrix4f matrix(DhApiMat4f m, boolean rowMajor) {
        Matrix4f matrix = new Matrix4f().set(m.getValuesAsArray());
        return rowMajor ? matrix.transpose() : matrix;
    }

    private DhShells() {}
}
