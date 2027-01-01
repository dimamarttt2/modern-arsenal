package dev.modernarsenal.optics.binoculars;

import dev.modernarsenal.optics.OpticsRegistries;
import dev.modernarsenal.optics.WeaponInfo;
import dev.modernarsenal.optics.ballistics.Ballistics;
import dev.modernarsenal.optics.ballistics.Shot;
import dev.modernarsenal.optics.block.FireControl;
import dev.modernarsenal.optics.laser.Lasers;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.weapons.navy.MonitorBlockEntity;
import dev.modernarsenal.optics.item.BinocularsLinks;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.Optional;

/**
 * Binoculars on the server: what a linked block is (optics channel, Luacuit, computer), where it stands, and what
 * a lase or the menu's numbers do to it. A channel aims at the lased point; a Luacuit gets it in
 * {@code binoculars.target()}, a computer as the event {@code binoculars_target}.
 */
public final class Binoculars {

    public enum Kind { CHANNEL, LUACUIT, COMPUTER, MISSING, MONITOR }

    public enum Status { OK, FAR, NO_SIGHT }

    /** CC computers, when CC is there. */
    public interface Computers {
        boolean is(BlockEntity be);

        void queue(BlockEntity be, String event, Object... args);
    }

    private static final ResourceLocation LUACUIT = ResourceLocation.fromNamespaceAndPath("synaxis", "cimulink_luacuit");
    private static Computers computers;

    public static void registerComputers(Computers c) {
        computers = c;
    }

    /** What can be linked at {@code pos}, MISSING for anything else. */
    public static Kind kind(Level level, BlockPos pos) {
        BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof OpticsModuleBlockEntity) return Kind.CHANNEL;
        if (be instanceof MonitorBlockEntity) return Kind.MONITOR;
        if (LUACUIT.equals(BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()))) return Kind.LUACUIT;
        if (be != null && computers != null && computers.is(be)) return Kind.COMPUTER;
        return Kind.MISSING;
    }

    /** The binoculars in a hand, the main one first. */
    public static Optional<ItemStack> held(Player player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (stack.is(OpticsRegistries.BINOCULARS.get())) return Optional.of(stack);
        }
        return Optional.empty();
    }

    public static BinocularsLinks links(ItemStack stack) {
        return stack.getOrDefault(OpticsRegistries.BINOCULARS_LINKS.get(), BinocularsLinks.EMPTY);
    }

    /** The loaded level a link is in, empty when it is in another dimension or unloaded. */
    private static Optional<ServerLevel> reach(ServerPlayer player, GlobalPos link) {
        ServerLevel level = player.serverLevel();
        return link.dimension().equals(level.dimension()) && level.hasChunkAt(link.pos()) ? Optional.of(level) : Optional.empty();
    }

    /** What the player looks at through the binoculars goes onto the map of every ticked monitor. */
    private static void scout(ServerPlayer player, BinocularsLinks links, Vec3 look) {
        for (BinocularsLinks.Link link : links.ticked()) {
            reach(player, link.pos()).ifPresent(level -> {
                if (level.getBlockEntity(link.pos().pos()) instanceof MonitorBlockEntity monitor) monitor.main().scout(player, look);
            });
        }
    }

    // --- lasing ---

    /** Lases along {@code look} for every ticked link, or clears what was lased; the answer goes to the action bar. */
    public static void lase(ServerPlayer player, Vec3 look, boolean clear) {
        lase(player, player.getEyePosition(), look, clear);
    }

    private static void lase(ServerPlayer player, Vec3 eye, Vec3 look, boolean clear) {
        List<BinocularsLinks.Link> ticked = held(player).map(s -> links(s).ticked()).orElse(List.of());
        if (ticked.isEmpty()) {
            say(player, "unlinked", ChatFormatting.RED);
            return;
        }
        FireControl.takeReading();
        CompletableFuture<?> far = null;
        Vec3 scriptPoint = null;
        boolean scriptCast = false;
        Vec3 shown = null;
        int reached = 0;
        List<MonitorBlockEntity> monitors = new ArrayList<>();
        List<BinocularsRangePacket.Gun> guns = new ArrayList<>();
        for (BinocularsLinks.Link link : ticked) {
            ServerLevel level = reach(player, link.pos()).orElse(null);
            if (level == null) continue;
            BlockPos pos = link.pos().pos();
            switch (kind(level, pos)) {
                case CHANNEL -> {
                    OpticsModuleBlockEntity module = (OpticsModuleBlockEntity) level.getBlockEntity(pos);
                    if (!module.hasSight()) continue;
                    reached++;
                    if (clear) module.clearDesignation();
                    else {
                        Vec3 point = module.designate(level, eye, look, player.getUUID()).orElse(null);
                        if (far == null) far = FireControl.takeReading();
                        if (point == null) continue;
                        shown = point;
                        int channel = links(held(player).orElseThrow()).indexOf(link.pos()) + 1;
                        module.selectedCannon().ifPresent(gun -> guns.add(new BinocularsRangePacket.Gun(
                                channel, module.weapon() + 1, Math.round(world(level, gun).distanceTo(point)))));
                    }
                }
                case LUACUIT, COMPUTER -> {
                    reached++;
                    if (!clear && !scriptCast) {
                        scriptCast = true;
                        scriptPoint = scriptHit(level, player, eye, look);
                        if (far == null) far = FireControl.takeReading();
                    }
                    // the script is told once the point is known
                    if (!clear && scriptPoint == null && far != null) continue;
                    target(level, pos, clear ? null : scriptPoint, eye, player);
                    if (scriptPoint != null && shown == null) shown = scriptPoint;
                }
                case MONITOR -> {
                    reached++;
                    if (level.getBlockEntity(pos) instanceof MonitorBlockEntity monitor) monitors.add(monitor.main());
                    if (!clear && shown == null) shown = scriptHit(level, player, eye, look);
                    if (far == null) far = FireControl.takeReading();
                }
                default -> {
                }
            }
        }
        // whichever link ranged it, the monitors lay their guns on the point
        if (far == null) for (MonitorBlockEntity monitor : monitors) if (clear || shown != null) monitor.mark(clear ? null : shown);
        if (far != null) {
            far.thenRunAsync(() -> {
                if (!player.hasDisconnected()) lase(player, eye, look, false);
            }, player.server);
        } else if (reached == 0) say(player, "out_of_reach", ChatFormatting.RED);
        else if (clear) say(player, "cleared", ChatFormatting.GRAY);
        else if (shown == null) say(player, "no_range", ChatFormatting.YELLOW);
        else PacketDistributor.sendToPlayer(player, new BinocularsRangePacket(Math.round(eye.distanceTo(shown)), guns));
    }

    /** What the player looks at, their own vehicle left out. */
    private static Vec3 scriptHit(ServerLevel level, ServerPlayer player, Vec3 eye, Vec3 look) {
        SubLevel own = Sable.HELPER.getContaining(level, player.position());
        FireControl.Hit hit = Lasers.cast(level, eye, look, own == null ? List.of() : List.of(own),
                Lasers.Kind.RANGEFINDER);
        return hit == null ? null : hit.at(level);
    }

    private static void target(ServerLevel level, BlockPos pos, Vec3 point, Vec3 eye, ServerPlayer player) {
        GlobalPos at = GlobalPos.of(level.dimension(), pos);
        double range = point == null ? -1 : eye.distanceTo(point);
        String name = player.getGameProfile().getName();
        BinocularsInbox.target(at, point, range, name);
        BlockEntity be = level.getBlockEntity(pos);
        if (computers == null || be == null || !computers.is(be)) return;
        if (point == null) computers.queue(be, "binoculars_clear", name);
        else computers.queue(be, "binoculars_target", point.x, point.y, point.z, range, name);
    }

    /** The menu's numbers to every ticked Luacuit and computer. */
    public static void sendData(ServerPlayer player, List<Double> data) {
        String name = player.getGameProfile().getName();
        int sent = 0;
        for (BinocularsLinks.Link link : held(player).map(s -> links(s).ticked()).orElse(List.of())) {
            ServerLevel level = reach(player, link.pos()).orElse(null);
            if (level == null) continue;
            BlockPos pos = link.pos().pos();
            Kind kind = kind(level, pos);
            if (kind != Kind.LUACUIT && kind != Kind.COMPUTER) continue;
            BinocularsInbox.data(link.pos(), data, name);
            if (kind == Kind.COMPUTER) {
                Map<Integer, Double> table = new HashMap<>();
                for (int i = 0; i < data.size(); i++) table.put(i + 1, data.get(i));
                computers.queue(level.getBlockEntity(pos), "binoculars_data", table, name);
            }
            sent++;
        }
        player.displayClientMessage(Component.translatable("item.modernarsenal.binoculars.data_sent", sent)
                .withStyle(sent > 0 ? ChatFormatting.GREEN : ChatFormatting.YELLOW), true);
    }

    static void say(ServerPlayer player, String key, ChatFormatting style) {
        player.displayClientMessage(Component.translatable("item.modernarsenal.binoculars." + key).withStyle(style), true);
    }

    // --- menu ---

    /** Sends the player the menu of the binoculars in hand: opens it, or refreshes it when open. */
    public static void showMenu(ServerPlayer player) {
        held(player).ifPresent(stack -> {
            BinocularsLinks links = links(stack);
            List<BinocularsMenuPacket.Row> rows = new ArrayList<>();
            for (BinocularsLinks.Link link : links.links()) rows.add(row(player, link));
            PacketDistributor.sendToPlayer(player, new BinocularsMenuPacket(rows, links.data(), links.toggle()));
        });
    }

    private static BinocularsMenuPacket.Row row(ServerPlayer player, BinocularsLinks.Link link) {
        BlockPos pos = link.pos().pos();
        ServerLevel level = reach(player, link.pos()).orElse(null);
        if (level == null) return new BinocularsMenuPacket.Row(pos, link.on(), Kind.MISSING, Status.FAR, "", List.of(), 0);
        SubLevel body = Sable.HELPER.getContaining(level, pos);
        String where = body == null ? "" : body.getName() != null && !body.getName().isBlank() ? body.getName()
                : body.getUniqueId().toString().substring(0, 8);
        Kind kind = kind(level, pos);
        if (kind != Kind.CHANNEL) return new BinocularsMenuPacket.Row(pos, link.on(), kind, Status.OK, where, List.of(), 0);
        OpticsModuleBlockEntity module = (OpticsModuleBlockEntity) level.getBlockEntity(pos);
        List<BlockPos> weapons = module.weapons();
        List<BinocularsMenuPacket.Weapon> list = new ArrayList<>();
        for (int i = 0; i < weapons.size(); i++) {
            String bearing = module.bearingOf(weapons.get(i)).map(BlockPos::toShortString).orElse("");
            list.add(weapon(level, player, weapons.get(i), module.weaponName(i), bearing));
        }
        return new BinocularsMenuPacket.Row(pos, link.on(), kind, module.hasSight() ? Status.OK : Status.NO_SIGHT,
                where, list, module.weapon());
    }

    private static BinocularsMenuPacket.Weapon weapon(ServerLevel level, ServerPlayer player, BlockPos pos, String name, String bearing) {
        WeaponInfo info = WeaponInfo.of(level, pos);
        float[] aim = BinocularsHud.angles(Ballistics.axis(level, pos));
        Shot shot = Ballistics.loaded(level, pos);
        boolean held = info != null && !info.ammo().isEmpty();
        String round = held ? info.ammo().getDescriptionId() : shot == null || shot.type() == null ? ""
                : BuiltInRegistries.ENTITY_TYPE.getOptional(shot.type()).map(t -> t.getDescriptionId()).orElse("");
        return new BinocularsMenuPacket.Weapon(name, level.getBlockState(pos).getBlock().getDescriptionId(),
                info == null ? "" : info.type(), info == null || info.material() == null ? "" : info.material().getPath(),
                round, held ? info.ammo().getCount() : 0, player.getEyePosition().distanceTo(world(level, pos)),
                aim[0], aim[1], bearing);
    }

    /** The block's centre in the world, on its Sable body as the body stands now. */
    private static Vec3 world(ServerLevel level, BlockPos pos) {
        SubLevel body = Sable.HELPER.getContaining(level, pos);
        Vec3 centre = Vec3.atCenterOf(pos);
        return body == null ? centre : body.logicalPose().transformPosition(centre);
    }

    /** A bound key: the channel's next weapon or the chosen one, said over the hotbar. */
    private static void keyWeapon(ServerPlayer player, BinocularsLinks links, BinocularsEditPacket edit) {
        if (edit.index() < 0 || edit.index() >= links.links().size()) return;
        GlobalPos link = links.links().get(edit.index()).pos();
        reach(player, link).ifPresent(level -> {
            if (!(level.getBlockEntity(link.pos()) instanceof OpticsModuleBlockEntity module)) return;
            if (edit.op() == BinocularsEditPacket.Op.CYCLE) module.cycleWeapon();
            else module.setWeapon(edit.value());
            List<BlockPos> weapons = module.weapons();
            if (weapons.isEmpty()) return;
            int i = module.weapon();
            String name = module.weaponName(i);
            player.displayClientMessage(Component.translatable("item.modernarsenal.binoculars.weapon_picked", edit.index() + 1,
                    i + 1, name.isEmpty() ? Component.translatable(level.getBlockState(weapons.get(i)).getBlock().getDescriptionId())
                            : Component.literal(name)), true);
        });
    }

    /** A change made in the menu, then the menu again. */
    public static void edit(ServerPlayer player, BinocularsEditPacket edit) {
        ItemStack stack = held(player).orElse(null);
        if (stack == null) return;
        BinocularsLinks links = links(stack);
        switch (edit.op()) {
            case TOGGLE -> stack.set(OpticsRegistries.BINOCULARS_LINKS.get(), links.toggled(edit.index()));
            case REMOVE -> stack.set(OpticsRegistries.BINOCULARS_LINKS.get(), links.without(edit.index()));
            case WEAPON -> {
                if (edit.index() < 0 || edit.index() >= links.links().size()) return;
                GlobalPos link = links.links().get(edit.index()).pos();
                reach(player, link).ifPresent(level -> {
                    if (level.getBlockEntity(link.pos()) instanceof OpticsModuleBlockEntity module) module.setWeapon(edit.value());
                });
            }
            case DATA -> {
                BinocularsLinks next = links.withData(edit.data());
                stack.set(OpticsRegistries.BINOCULARS_LINKS.get(), next);
                sendData(player, next.data());
            }
            case LOOK -> {
                if (edit.data().size() == 3) scout(player, links, new Vec3(edit.data().get(0), edit.data().get(1), edit.data().get(2)));
                return;
            }
            case MODE -> stack.set(OpticsRegistries.BINOCULARS_LINKS.get(), links.withToggle(!links.toggle()));
            case BIND -> {
                int key = edit.data().isEmpty() ? BinocularsLinks.NO_KEY : (int) Math.round(edit.data().getFirst());
                if (key < BinocularsLinks.NO_KEY || key > 512) return;
                stack.set(OpticsRegistries.BINOCULARS_LINKS.get(), links.withKey(edit.index(), edit.value(), key));
                player.containerMenu.broadcastChanges();
            }
            case CYCLE, SELECT -> {
                keyWeapon(player, links, edit);
                return;
            }
            case LOAD -> {
                if (edit.index() < 0 || edit.index() >= links.links().size() || !links.links().get(edit.index()).on()) return;
                GlobalPos link = links.links().get(edit.index()).pos();
                reach(player, link).ifPresent(level -> {
                    if (level.getBlockEntity(link.pos()) instanceof OpticsModuleBlockEntity module) module.askRound(edit.value());
                });
                return;
            }
            case REFRESH -> {
            }
        }
        showMenu(player);
    }

    private Binoculars() {}
}
