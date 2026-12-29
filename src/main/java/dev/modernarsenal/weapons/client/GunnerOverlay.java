package dev.modernarsenal.weapons.client;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.client.SightOverlay;
import dev.modernarsenal.optics.client.SightStyles;
import dev.modernarsenal.weapons.MachineGunProfile;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Behind a machine gun: its sight or a cross where the barrel points, a square where the gun is turning to, belt and heat. */
public final class GunnerOverlay {

    public static final ResourceLocation ID = ModernArsenal.id("gunner_overlay");

    private static final int COLOR = 0xE0D8D8D8;
    private static final int HOT = 0xE0E04030;
    private static final int BAR_WIDTH = 80;

    public static void render(GuiGraphics graphics, DeltaTracker delta) {
        if (!GunnerSession.active()) return;
        GunnerSession.entity().ifPresent(gun -> {
            Minecraft mc = Minecraft.getInstance();
            float pt = delta.getGameTimeDeltaPartialTick(true);
            int w = graphics.guiWidth();
            int h = graphics.guiHeight();
            int cx = w / 2;
            int cy = h / 2;

            var sight = gun.profile().flatMap(MachineGunProfile::reticle).flatMap(SightStyles::get);
            if (sight.isPresent()) {
                SightOverlay.drawSight(graphics, sight.get(), w, h);
            } else {
                graphics.fill(cx - 6, cy, cx + 7, cy + 1, COLOR);
                graphics.fill(cx, cy - 6, cx + 1, cy + 7, COLOR);
            }

            // where the gun is still turning to, projected from the barrel by the vertical FOV
            double pxPerTan = (h / 2.0) / Math.tan(Math.toRadians(mc.options.fov().get()) / 2);
            double dx = Math.tan(Math.toRadians(Mth.wrapDegrees(gun.targetYaw() - gun.yaw(pt)))) * pxPerTan;
            double dy = -Math.tan(Math.toRadians(gun.targetPitch() - gun.pitch(pt))) * pxPerTan;
            if (Math.hypot(dx, dy) > 2) {
                int tx = cx + (int) Mth.clamp(dx, -w / 2.0 + 8, w / 2.0 - 8);
                int ty = cy + (int) Mth.clamp(dy, -h / 2.0 + 8, h / 2.0 - 8);
                graphics.renderOutline(tx - 4, ty - 4, 9, 9, COLOR);
            }

            Font font = mc.font;
            int y = h - 46;
            Component belt = gun.creativeMagazine()
                    ? Component.translatable("weapons.modernarsenal.hud.belt_creative")
                    : Component.translatable("weapons.modernarsenal.hud.belt", gun.rounds());
            graphics.drawCenteredString(font, belt, cx, y, COLOR);
            float heat = Math.min(1, gun.heat() / MachineGunProfile.HEAT_LIMIT);
            int x0 = cx - BAR_WIDTH / 2;
            graphics.fill(x0 - 1, y + 11, x0 + BAR_WIDTH + 1, y + 15, 0x80000000);
            graphics.fill(x0, y + 12, x0 + Math.round(BAR_WIDTH * heat), y + 14, gun.overheated() ? HOT : COLOR);
            if (gun.overheated()) graphics.drawCenteredString(font, Component.translatable("weapons.modernarsenal.hud.overheated"), cx, y + 18, HOT);
            graphics.drawCenteredString(font, Component.translatable("weapons.modernarsenal.hud.hint"), cx, h - 14, 0xA0A0A0A0);
        });
    }

    private GunnerOverlay() {}
}
