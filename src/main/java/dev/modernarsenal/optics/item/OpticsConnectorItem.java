package dev.modernarsenal.optics.item;

import com.simibubi.create.content.contraptions.AssemblyException;
import com.verr1.synaxis.content.blocks.motor.AbstractDynamicMotorBlockEntity;
import dev.modernarsenal.weapons.atgm.launcher.AtgmLauncherBlockEntity;
import dev.modernarsenal.mount.Mount;
import dev.modernarsenal.optics.OpticsRegistries;
import dev.modernarsenal.optics.block.LinkType;
import dev.modernarsenal.optics.laser.LaserReceiverBlockEntity;
import dev.modernarsenal.optics.loader.LoaderArm;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.optics.block.SightBlockEntity;
import dev.modernarsenal.weapons.block.GunHost;
import dev.modernarsenal.weapons.navy.MonitorBlockEntity;
import dev.modernarsenal.weapons.navy.Sensor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Four tools in one, sneak + right-click in the air changes them; a click only ever does the job of the one in use.
 * Optics: right-click a sight to pick it, then right-click what to link (type shown on the item).
 * Modules become stations of the sight; bearings and other parts go to the active station, which is
 * the module linked or right-clicked last. Right-click the same target again to unlink.
 * Shift + wheel changes the link type, Ctrl + wheel the active module,
 * right-click on the picked sight drops the choice, sneak + right-click on it clears all its links. The choice stays
 * while the connector is put away. A click on a mount means the channel on it, or the weapon with the mount as its drives.
 * ATGM: launchers are joined into one. Mount: a mount is picked, then a weapon or a channel is attached or taken off;
 * the mount again ends.
 * A monitor is picked as a sight is, and takes radars and sonars besides.
 * Radar: a monitor is picked, then stations and optics channels are linked to it; the monitor again ends. The channels'
 * bearings and weapons are linked in the optics mode, with the same monitor picked already.
 */
public class OpticsConnectorItem extends Item {

    private static final String TOOL = "tool";
    private static final String SIGHT = "sight";
    private static final String GROUP = "group";
    private static final String MONITOR = "monitor";
    private static final String MOUNT = "mount";
    private static final String MODE = "mode";
    private static final String MODULE = "module";

    public OpticsConnectorItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!player.isShiftKeyDown()) return InteractionResultHolder.pass(stack);
        if (!level.isClientSide) {
            ConnectorTool next = tool(stack).next();
            edit(stack, tag -> {
                tag.putString(TOOL, next.name());
                tag.remove(GROUP);
                tag.remove(MOUNT);
                tag.remove(MONITOR);
            });
            message(player, "optics.modernarsenal.connector.tool", Component.translatable(next.translationKey()));
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    /** Ahead of the block: a monitor and a station would open their displays. */
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        BlockEntity clicked = level.getBlockEntity(context.getClickedPos());
        boolean monitor = clicked instanceof MonitorBlockEntity, station = clicked instanceof Sensor;
        if (player == null) return InteractionResult.PASS;
        if (tool(stack) == ConnectorTool.OPTICS && station && sight(level, pickedSight(stack)) instanceof MonitorBlockEntity picked) {
            if (!level.isClientSide) station(player, picked, clicked);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        BlockPos pos = pickedMonitor(stack);
        if (tool(stack) != ConnectorTool.RADAR || !monitor && !station && pos == null) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        MonitorBlockEntity picked = sight(level, pos) instanceof MonitorBlockEntity m ? m : null;
        if (monitor) pickMonitor(stack, player, picked, ((MonitorBlockEntity) clicked).main());
        else if (picked == null) {
            edit(stack, tag -> tag.remove(MONITOR));
            message(player, "block.modernarsenal.monitor.first");
        } else if (station) station(player, picked, clicked);
        else {
            BlockPos on = Mount.at(level, context.getClickedPos()).map(Mount::channel).orElse(context.getClickedPos());
            if (level.getBlockEntity(on) instanceof OpticsModuleBlockEntity channel) channel(stack, player, picked, channel);
            else message(player, "block.modernarsenal.monitor.what");
        }
        return InteractionResult.CONSUME;
    }

    private static void station(Player player, MonitorBlockEntity monitor, BlockEntity station) {
        boolean linked = monitor.toggleSensor(station.getBlockPos());
        message(player, "block.modernarsenal.monitor." + (linked ? "linked" : "unlinked"), station.getBlockState().getBlock().getName());
    }

    /** A channel without a sight gets the monitor for one; that of another sight only follows the target. */
    private static void channel(ItemStack stack, Player player, MonitorBlockEntity monitor, OpticsModuleBlockEntity channel) {
        BlockPos pos = channel.getBlockPos();
        Component name = channel.getBlockState().getBlock().getName();
        if (monitor.station(pos).isEmpty() && (channel.hasSight() || monitor.guns().contains(pos))) {
            message(player, "block.modernarsenal.monitor." + (monitor.toggleGun(pos) ? "gun" : "gun_off"), name);
            return;
        }
        switch (monitor.toggleModule(pos)) {
            case LINKED -> {
                pickModule(stack, pos);
                message(player, "block.modernarsenal.monitor.channel", name);
            }
            case UNLINKED -> message(player, "block.modernarsenal.monitor.unlinked", name);
            case FULL -> message(player, "optics.modernarsenal.connector.full", SightBlockEntity.MAX_STATIONS);
        }
    }

    /** The sight there; of a monitor the block that keeps the links of the whole screen. */
    public static SightBlockEntity sight(Level level, BlockPos pos) {
        if (pos == null || !level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof SightBlockEntity sight)) return null;
        return sight instanceof MonitorBlockEntity monitor ? monitor.main() : sight;
    }

    private static void pickMonitor(ItemStack stack, Player player, MonitorBlockEntity picked, MonitorBlockEntity clicked) {
        if (picked == clicked && player.isShiftKeyDown()) {
            clicked.clear();
            message(player, "block.modernarsenal.monitor.cleared");
            return;
        }
        edit(stack, tag -> {
            tag.remove(MONITOR);
            if (picked == clicked) return;
            tag.putLong(MONITOR, clicked.getBlockPos().asLong());
            // the optics mode goes on with it
            tag.putLong(SIGHT, clicked.getBlockPos().asLong());
            tag.remove(MODULE);
        });
        message(player, "block.modernarsenal.monitor." + (picked == clicked ? "done" : "picked"));
    }

    /** The monitor stations and channels are being linked to, null when none. */
    public static BlockPos pickedMonitor(ItemStack stack) {
        CompoundTag tag = data(stack);
        return tag.contains(MONITOR) ? BlockPos.of(tag.getLong(MONITOR)) : null;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (player == null) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;

        ItemStack stack = context.getItemInHand();
        BlockPos clicked = context.getClickedPos();

        switch (tool(stack)) {
            case MOUNT -> {
                seat(stack, player, level, clicked);
                return InteractionResult.CONSUME;
            }
            case ATGM -> {
                if (level.getBlockEntity(clicked) instanceof AtgmLauncherBlockEntity launcher) group(stack, player, level, launcher);
                else message(player, "optics.modernarsenal.connector.not_launcher");
                return InteractionResult.CONSUME;
            }
            case RADAR -> {
                message(player, "block.modernarsenal.monitor.first");
                return InteractionResult.CONSUME;
            }
            case OPTICS -> {}
        }

        SightBlockEntity onto = sight(level, clicked);
        if (onto != null) {
            boolean same = onto == sight(level, pickedSight(stack));
            if (player.isShiftKeyDown() && same) {
                onto.clear();
                message(player, "optics.modernarsenal.connector.cleared");
            } else if (same) {
                edit(stack, tag -> {
                    tag.remove(SIGHT);
                    tag.remove(MODULE);
                });
                message(player, "optics.modernarsenal.connector.unpicked");
            } else {
                edit(stack, tag -> {
                    tag.putLong(SIGHT, onto.getBlockPos().asLong());
                    tag.remove(MODULE);
                });
                message(player, "optics.modernarsenal.connector.picked");
            }
            return InteractionResult.CONSUME;
        }

        BlockPos picked = pickedSight(stack);
        if (picked == null) {
            message(player, "optics.modernarsenal.connector.no_sight");
            return InteractionResult.FAIL;
        }
        SightBlockEntity sight = sight(level, picked);
        if (sight == null) {
            edit(stack, tag -> tag.remove(SIGHT));
            message(player, "optics.modernarsenal.connector.sight_gone");
            return InteractionResult.FAIL;
        }

        LinkType type = mode(stack);
        Mount mount = Mount.at(level, clicked).orElse(null);
        BlockPos target = mount != null && type == LinkType.MODULE ? mount.channel() : clicked;
        if (target == null) {
            message(player, "mount.modernarsenal.connector.no_channel");
            return InteractionResult.FAIL;
        }
        Optional<SightBlockEntity.Station> clickedStation = sight.station(target);
        if (selects(level, type, target, clickedStation.isPresent())) {
            pickModule(stack, target);
            message(player, "optics.modernarsenal.connector.station", number(sight, clickedStation.get()));
            return InteractionResult.CONSUME;
        }
        if (!accepts(level, type, target)) {
            message(player, type == LinkType.MODULE ? "optics.modernarsenal.connector.not_module"
                    : "optics.modernarsenal.connector.not_bearing");
            return InteractionResult.FAIL;
        }
        if (type == LinkType.MODULE) {
            if (sight instanceof MonitorBlockEntity monitor) {
                channel(stack, player, monitor, (OpticsModuleBlockEntity) level.getBlockEntity(target));
                return InteractionResult.CONSUME;
            }
            switch (sight.toggleModule(target)) {
                case LINKED -> {
                    pickModule(stack, target);
                    message(player, "optics.modernarsenal.connector.linked_station",
                            number(sight, sight.station(target).orElseThrow()));
                }
                case UNLINKED -> message(player, "optics.modernarsenal.connector.unlinked",
                        Component.translatable(type.translationKey()));
                case FULL -> message(player, "optics.modernarsenal.connector.full", SightBlockEntity.MAX_STATIONS);
            }
            return InteractionResult.CONSUME;
        }
        Optional<SightBlockEntity.Station> station = activeStation(sight, stack);
        if (station.isEmpty()) {
            message(player, "optics.modernarsenal.connector.no_station");
            return InteractionResult.FAIL;
        }
        if (mount != null && ownMount(level, station.get(), clicked)) {
            message(player, "mount.modernarsenal.connector.own");
            return InteractionResult.CONSUME;
        }
        boolean linked = mount != null ? sight.toggleMount(station.get(), mount, weaponLink(level, type, mount)) : sight.togglePart(station.get(), type, target);
        message(player, linked ? "optics.modernarsenal.connector.linked_to" : "optics.modernarsenal.connector.unlinked",
                mount != null ? level.getBlockState(clicked).getBlock().getName() : Component.translatable(type.translationKey()), number(sight, station.get()));
        return InteractionResult.CONSUME;
    }

    private static void pickModule(ItemStack stack, BlockPos module) {
        edit(stack, tag -> tag.putLong(MODULE, module.asLong()));
    }

    /** The weapon on a mount is the station's main one, unless a machine gun is asked for. */
    private static LinkType weaponLink(Level level, LinkType type, Mount mount) {
        BlockPos weapon = mount.weapon();
        return type == LinkType.MACHINE_GUN && weapon != null && level.getBlockEntity(weapon) instanceof GunHost ? LinkType.MACHINE_GUN : LinkType.CANNON;
    }

    /** Whether the station's channel rides this mount: its axes and weapon are linked by that alone. */
    public static boolean ownMount(Level level, SightBlockEntity.Station station, BlockPos mount) {
        return Mount.carrying(level, station.module()).filter(m -> m.pos().equals(mount)).isPresent();
    }

    public static ConnectorTool tool(ItemStack stack) {
        return ConnectorTool.byName(data(stack).getString(TOOL));
    }

    /** The launcher others are being joined to, null when none. */
    public static BlockPos pickedLauncher(ItemStack stack) {
        CompoundTag tag = data(stack);
        return tag.contains(GROUP) ? BlockPos.of(tag.getLong(GROUP)) : null;
    }

    /** The mount parts are being attached to, null when none. */
    public static BlockPos pickedMount(ItemStack stack) {
        CompoundTag tag = data(stack);
        return tag.contains(MOUNT) ? BlockPos.of(tag.getLong(MOUNT)) : null;
    }

    private static void seat(ItemStack stack, Player player, Level level, BlockPos clicked) {
        BlockPos picked = pickedMount(stack);
        if (Mount.at(level, clicked).isPresent()) {
            boolean done = clicked.equals(picked);
            edit(stack, tag -> {
                tag.remove(MOUNT);
                if (!done) tag.putLong(MOUNT, clicked.asLong());
            });
            message(player, done ? "mount.modernarsenal.connector.done" : "mount.modernarsenal.connector.picked");
            return;
        }
        Mount mount = picked == null ? null : Mount.at(level, picked).orElse(null);
        if (mount == null) {
            edit(stack, tag -> tag.remove(MOUNT));
            message(player, "mount.modernarsenal.connector.no_mount");
            return;
        }
        Component part = level.getBlockState(clicked).getBlock().getName();
        try {
            message(player, "mount.modernarsenal.connector." + mount.attach(clicked).name().toLowerCase(Locale.ROOT), part);
        } catch (AssemblyException e) {
            player.displayClientMessage(e.component, true);
        }
    }

    /**
     * Clicks on ATGM mounts: the first one picks a group, each next one joins or leaves it, the first one
     * again ends.
     */
    private static void group(ItemStack stack, Player player, Level level, AtgmLauncherBlockEntity mount) {
        CompoundTag tag = data(stack);
        BlockPos pos = mount.getBlockPos();
        if (tag.contains(GROUP) && level.getBlockEntity(BlockPos.of(tag.getLong(GROUP))) instanceof AtgmLauncherBlockEntity first) {
            if (first == mount) {
                edit(stack, t -> t.remove(GROUP));
                message(player, "optics.modernarsenal.connector.group_done");
                return;
            }
            boolean joined = first.toggleGroup(mount);
            message(player, joined ? "optics.modernarsenal.connector.joined" : "optics.modernarsenal.connector.left",
                    first.tubes());
            return;
        }
        edit(stack, t -> t.putLong(GROUP, pos.asLong()));
        message(player, "optics.modernarsenal.connector.group_first");
    }

    /** Mouse wheel with the connector in hand: the link type, or the active module of the picked sight. */
    public static void scroll(ServerPlayer player, boolean module, boolean forward) {
        ItemStack stack = held(player);
        if (stack.isEmpty() || tool(stack) != ConnectorTool.OPTICS) return;
        if (!module) {
            LinkType mode = forward ? mode(stack).next() : mode(stack).previous();
            edit(stack, tag -> tag.putString(MODE, mode.name()));
            return;
        }
        BlockPos picked = pickedSight(stack);
        SightBlockEntity sight = sight(player.level(), picked);
        if (sight == null) return;
        List<SightBlockEntity.Station> stations = sight.stations();
        if (stations.isEmpty()) return;
        int index = activeStation(sight, stack).map(stations::indexOf).orElse(0);
        BlockPos next = stations.get(Math.floorMod(index + (forward ? 1 : -1), stations.size())).module();
        edit(stack, tag -> tag.putLong(MODULE, next.asLong()));
    }

    /** The connector in the main hand, else in the off hand, else empty. */
    public static ItemStack held(Player player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (stack.is(OpticsRegistries.OPTICS_CONNECTOR.get())) return stack;
        }
        return ItemStack.EMPTY;
    }

    /** The station new parts go to: the module picked last, or the first one. */
    public static Optional<SightBlockEntity.Station> activeStation(SightBlockEntity sight, ItemStack stack) {
        CompoundTag tag = data(stack);
        Optional<SightBlockEntity.Station> picked = tag.contains(MODULE)
                ? sight.station(BlockPos.of(tag.getLong(MODULE))) : Optional.empty();
        return picked.isPresent() ? picked : sight.station(0);
    }

    /** 1-based station number, as the settings screen shows it. */
    public static int number(SightBlockEntity sight, SightBlockEntity.Station station) {
        return sight.stations().indexOf(station) + 1;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("optics.modernarsenal.connector.tool", Component.translatable(tool(stack).translationKey())));
        if (tool(stack) == ConnectorTool.OPTICS) {
            tooltip.add(Component.translatable("optics.modernarsenal.connector.mode", Component.translatable(mode(stack).translationKey())));
        }
    }

    /**
     * A click on one of the sight's modules makes it the active one, except in machine gun mode on a module that is a
     * gun itself (a weapon station): that links it as another post's gun.
     */
    public static boolean selects(Level level, LinkType type, BlockPos pos, boolean isStation) {
        return isStation && type != LinkType.MODULE && !(type == LinkType.MACHINE_GUN && accepts(level, type, pos));
    }

    /** Whether a link of this type may point at the block. */
    public static boolean accepts(Level level, LinkType type, BlockPos pos) {
        return switch (type) {
            case MODULE -> level.getBlockEntity(pos) instanceof OpticsModuleBlockEntity;
            case TURRET_BEARING, GUN_BEARING -> level.getBlockEntity(pos) instanceof AbstractDynamicMotorBlockEntity
                    || Mount.at(level, pos).isPresent();
            case MACHINE_GUN -> level.getBlockEntity(pos) instanceof GunHost || Mount.at(level, pos)
                    .map(Mount::weapon).filter(weapon -> level.getBlockEntity(weapon) instanceof GunHost).isPresent();
            case LOADER -> level.getBlockEntity(pos) instanceof LoaderArm;
            case LASER_RECEIVER -> level.getBlockEntity(pos) instanceof LaserReceiverBlockEntity;
            default -> !level.getBlockState(pos).isAir();
        };
    }

    public static LinkType mode(ItemStack stack) {
        return LinkType.byName(data(stack).getString(MODE));
    }

    public static BlockPos pickedSight(ItemStack stack) {
        CompoundTag tag = data(stack);
        return tag.contains(SIGHT) ? BlockPos.of(tag.getLong(SIGHT)) : null;
    }

    private static CompoundTag data(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
    }

    private static void edit(ItemStack stack, java.util.function.Consumer<CompoundTag> change) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, change);
    }

    private static void message(Player player, String key, Object... args) {
        player.displayClientMessage(Component.translatable(key, args), true);
    }
}
