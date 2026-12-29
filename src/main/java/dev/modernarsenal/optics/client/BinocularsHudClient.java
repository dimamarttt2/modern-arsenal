package dev.modernarsenal.optics.client;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.binoculars.BinocularsHudPacket;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.optics.loader.LoadedRound;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

import java.util.List;
import java.util.Locale;

/**
 * While binoculars are held: every ticked channel's weapons, their barrel now and where it has to point, in the world
 * and in the hull's frame, coloured by how far off they are.
 */
public final class BinocularsHudClient {

    private static final ResourceLocation LAYER = ModernArsenal.id("binoculars_hud");
    private static final long STALE_MS = 1000;

    private static List<BinocularsHudPacket.Channel> channels = List.of();
    private static long received;

    static void init(IEventBus modBus) {
        modBus.addListener((RegisterGuiLayersEvent e) -> e.registerAbove(VanillaGuiLayers.CROSSHAIR, LAYER, BinocularsHudClient::render));
    }

    public static void accept(BinocularsHudPacket packet) {
        channels = packet.channels();
        received = System.currentTimeMillis();
    }

    /** Green when laid (as the sight's «ГОТ», 0.15°), through yellow and orange, red from 10°; grey without a target. */
    private static int colour(float error) {
        if (Float.isNaN(error)) return 0xA0A0A0;
        if (error <= 0.15F) return 0x55FF55;
        if (error <= 1F) return 0xC8FF55;
        if (error <= 3F) return 0xFFFF55;
        if (error <= 10F) return 0xFFAA33;
        return 0xFF5555;
    }

    private static String pair(float[] a) {
        String az = Float.isNaN(a[0]) ? "—" : String.format(Locale.ROOT, "%.1f", a[0]);
        String el = Float.isNaN(a[1]) ? "—" : String.format(Locale.ROOT, "%+.1f", a[1]);
        return az + "° " + el + "°";
    }

    /** What the weapon is loaded with, a launcher with its loaded tubes; empty when nothing is known. */
    private static String loaded(OpticsModuleBlockEntity module, int weapon) {
        LoadedRound round = module.loader().loaded(weapon);
        String text = module.launcherRounds(weapon) < 0 ? "" : "  " + module.launcherRounds(weapon) + "/" + module.launcherTubes(weapon);
        if (round == null) return text;
        return text + "  [" + ChatFormatting.stripFormatting(round.name().getString()) + (round.item().getCount() > 1 ? " ×" + round.item().getCount() : "") + "]";
    }

    private static void render(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (channels.isEmpty() || mc.options.hideGui || mc.screen != null
                || System.currentTimeMillis() - received > STALE_MS) return;
        Font font = mc.font;
        int x = 6;
        int y = 6;
        for (BinocularsHudPacket.Channel c : channels) {
            graphics.drawString(font, Component.translatable(c.aiming() ? "item.modernarsenal.binoculars.hud_channel"
                    : "item.modernarsenal.binoculars.hud_idle", c.number()), x, y, 0xFFFFFF);
            y += 10;
            OpticsModuleBlockEntity module = BinocularsClient.module(c.number() - 1);
            for (int i = 0; i < c.weapons().size(); i++) {
                BinocularsHudPacket.Weapon w = c.weapons().get(i);
                MutableComponent line = Component.literal(w.selected() ? "▶ " : "  ")
                        .append(w.name().isEmpty() ? Component.translatable(w.block()) : Component.literal(w.name()))
                        .append("  ").append(Component.translatable("item.modernarsenal.binoculars.hud_world",
                                pair(w.world()), pair(w.worldNeed())))
                        .append("  ").append(Component.translatable("item.modernarsenal.binoculars.hud_local",
                                pair(w.local()), pair(w.localNeed())));
                if (!Float.isNaN(w.error())) line.append(String.format(Locale.ROOT, "  Δ%.2f°", w.error()));
                if (module != null) line.append(loaded(module, i));
                graphics.drawString(font, line, x, y, colour(w.error()));
                y += 10;
            }
            y += 3;
        }
    }

    private BinocularsHudClient() {}
}
