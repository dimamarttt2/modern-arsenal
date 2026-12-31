package dev.modernarsenal.compat.cbc;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.verr1.synaxis.foundation.ui.OptionSet;
import dev.modernarsenal.offset.ContraptionParts;
import dev.modernarsenal.settings.SettingsPacket;
import dev.modernarsenal.weapons.CoaxFire;
import dev.modernarsenal.weapons.MachineGunProfile;
import dev.modernarsenal.weapons.block.Gun;
import dev.modernarsenal.weapons.block.MachineGunBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import com.verr1.synaxis.foundation.blockentity.NetworkBlockEntityAccess;
import com.verr1.synaxis.foundation.blockentity.NetworkBlockEntitySupport;
import com.verr1.synaxis.foundation.command.CommandKey;
import com.verr1.synaxis.foundation.command.CommandRegistry;
import com.verr1.synaxis.foundation.state.StateKey;
import com.verr1.synaxis.foundation.state.StateSchema;
import com.verr1.synaxis.foundation.state.SyncTarget;
import com.verr1.synaxis.foundation.ui.SynaxisUiText;
import com.verr1.synaxis.foundation.ui.UiSchema;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.compat.cbc.mixin.CannonMountAssembler;
import dev.modernarsenal.compat.cbc.mixin.FixedCannonMountAssembler;
import dev.modernarsenal.optics.bus.PortRegistration;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import com.verr1.synaxis.foundation.ui.Unit;
import net.minecraft.world.level.block.entity.BlockEntity;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.fixed_cannon_mount.FixedCannonMountBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.fixed_cannon_mount.FixedCannonMountBlockEntity.FixedCannonMountScrollValueBehaviour;

/**
 * The Synaxis face of a CBC cannon mount: settings screen, device name and its own bus port.
 * Lives in the mount's block entity through {@code CbcMountNetworkMixin}.
 */
public final class MountNetwork implements NetworkBlockEntitySupport.Hooks {

    private static final StateKey<String> NAME = StateKey.string(ModernArsenal.id("cannon_mount/device_name"), "Cannon");
    private static final CommandKey<String> SET_NAME = CommandKey.fromState(ModernArsenal.id("cannon_mount/set_device_name"), NAME);
    private static final CommandKey<Unit> TOGGLE_ASSEMBLY =
            CommandKey.of(ModernArsenal.id("cannon_mount/toggle_assembly"), StreamCodec.unit(Unit.INSTANCE));
    private static final StateKey<Double> PITCH = StateKey.doubleKey(ModernArsenal.id("cannon_mount/pitch_adjust"), 0.0);
    private static final CommandKey<Double> SET_PITCH = CommandKey.fromState(ModernArsenal.id("cannon_mount/set_pitch_adjust"), PITCH);
    private static final StateKey<Double> YAW = StateKey.doubleKey(ModernArsenal.id("cannon_mount/yaw_adjust"), 0.0);
    private static final CommandKey<Double> SET_YAW = CommandKey.fromState(ModernArsenal.id("cannon_mount/set_yaw_adjust"), YAW);
    private static final int MAX_COAX = 4;
    private static final List<StateKey<Integer>> COAX_VARIANT = IntStream.range(0, MAX_COAX)
            .mapToObj(i -> StateKey.integer(ModernArsenal.id("cannon_mount/coax_variant_" + i), 0)).toList();
    private static final List<CommandKey<Integer>> SET_COAX_VARIANT = IntStream.range(0, MAX_COAX)
            .mapToObj(i -> CommandKey.fromState(ModernArsenal.id("cannon_mount/set_coax_variant_" + i), COAX_VARIANT.get(i))).toList();
    private static final List<CommandKey<Unit>> TAKE_COAX_BELT = IntStream.range(0, MAX_COAX)
            .mapToObj(i -> CommandKey.of(ModernArsenal.id("cannon_mount/take_coax_belt_" + i), StreamCodec.unit(Unit.INSTANCE))).toList();
    private static final List<CommandKey<Unit>> TAKE_COAX = IntStream.range(0, MAX_COAX)
            .mapToObj(i -> CommandKey.of(ModernArsenal.id("cannon_mount/take_coax_" + i), StreamCodec.unit(Unit.INSTANCE))).toList();
    /** CBC's own limit for the fixed mount's angle knobs. */
    public static final int MAX_ADJUST = 45;

    private final BlockEntity mount;
    private final NetworkBlockEntitySupport support;
    private String name = NAME.fallback();
    private PortRegistration registration;
    private CannonMountPort port;
    private final int[] coaxVariant = new int[MAX_COAX];

    public MountNetwork(BlockEntity mount, NetworkBlockEntityAccess access) {
        this.mount = mount;
        this.support = new NetworkBlockEntitySupport(access, this);
    }

    public NetworkBlockEntitySupport support() {
        return support;
    }

    private boolean fixed() {
        return mount instanceof FixedCannonMountBlockEntity;
    }

    @Override
    public void defineState(StateSchema.Builder builder) {
        builder.field(NAME).persistent().editable().sync(SyncTarget.UI).validate(v -> v != null && !v.isBlank())
                .bind(() -> name, v -> name = v.trim());
        for (int i = 0; i < MAX_COAX; i++) {
            int at = i;
            builder.field(COAX_VARIANT.get(i)).runtime().editable().sync(SyncTarget.UI).validate(v -> v != null && v >= 0)
                    .bind(() -> coaxVariant(at), v -> setCoaxVariant(at, v));
        }
        if (!fixed()) return;
        builder.field(PITCH).runtime().editable().sync(SyncTarget.UI).validate(MountNetwork::validAdjust)
                .bind(() -> (double) adjust(true), v -> setAdjust(true, v));
        builder.field(YAW).runtime().editable().sync(SyncTarget.UI).validate(MountNetwork::validAdjust)
                .bind(() -> (double) adjust(false), v -> setAdjust(false, v));
    }

    @Override
    public void defineCommands(CommandRegistry commands) {
        commands.registerSetField(SET_NAME, NAME);
        for (int i = 0; i < MAX_COAX; i++) {
            int at = i;
            commands.registerSetField(SET_COAX_VARIANT.get(i), COAX_VARIANT.get(i));
            commands.register(TAKE_COAX_BELT.get(i), (context, unit) -> editCoax(at, gun -> {
                ItemStack box = gun.takeMagazine();
                if (!box.isEmpty() && !context.player().getInventory().add(box)) context.player().drop(box, false);
            }));
            commands.register(TAKE_COAX.get(i), (context, unit) -> {
                AbstractContraptionEntity cannon = CoaxFire.contraptionOf(mount);
                List<BlockPos> guns = CoaxFire.carried(cannon);
                if (at < guns.size()) ContraptionParts.take(mount.getLevel(), cannon, guns.get(at)).forEach(s -> ContraptionParts.give(context.player(), s));
                SettingsPacket.open(context.player(), mount.getBlockPos());
            });
        }
        commands.register(TOGGLE_ASSEMBLY, (context, unit) -> {
            try {
                toggleAssembly(mount);
            } catch (AssemblyException e) {
                context.player().displayClientMessage(e.component, true);
            }
        });
        if (!fixed()) return;
        commands.registerSetField(SET_PITCH, PITCH);
        commands.registerSetField(SET_YAW, YAW);
    }

    @Override
    public void defineUi(UiSchema.Builder ui) {
        ui.page("settings", SynaxisUiText.text("common.page.settings"))
                .group("identity", SynaxisUiText.text("common.group.identity"));
        ui.text(NAME).id("device_name").label(SynaxisUiText.text("common.field.name"))
                .labelTooltipKey("common.field.device_name.label_tooltip")
                .valueTooltipKey("common.field.device_name.value_tooltip").command(SET_NAME);
        ui.group("assembly", Component.translatable("cbc.modernarsenal.ui.assembly"));
        ui.action("toggle_assembly").label(Component.translatable("cbc.modernarsenal.ui.toggle_assembly"))
                .valueTooltip(Component.translatable("cbc.modernarsenal.ui.toggle_assembly.tooltip")).command(TOGGLE_ASSEMBLY);
        if (fixed()) anglesUi(ui);
        coaxUi(ui);
    }

    /** Built anew for each screen: the guns on the cannon change with every assembly. */
    public UiSchema ui() {
        UiSchema.Builder ui = UiSchema.builder();
        defineUi(ui);
        return ui.build();
    }

    private void coaxUi(UiSchema.Builder ui) {
        AbstractContraptionEntity cannon = CoaxFire.contraptionOf(mount);
        List<BlockPos> guns = CoaxFire.carried(cannon);
        if (guns.isEmpty()) return;
        ui.page("coax", Component.translatable("cbc.modernarsenal.ui.coax_page"));
        for (int i = 0; i < Math.min(guns.size(), MAX_COAX); i++) {
            ui.group("coax_" + i, Component.translatable("cbc.modernarsenal.ui.coax", i + 1));
            ui.action("take_coax_belt_" + i).label(Component.translatable("weapons.modernarsenal.ui.take_belt"))
                    .valueTooltip(Component.translatable("weapons.modernarsenal.ui.take_belt.tooltip")).command(TAKE_COAX_BELT.get(i));
            ui.action("take_coax_" + i).label(Component.translatable("cbc.modernarsenal.ui.take_coax"))
                    .valueTooltip(Component.translatable("cbc.modernarsenal.ui.take_coax.tooltip")).command(TAKE_COAX.get(i));
            List<ResourceLocation> all = variants(cannon, guns.get(i));
            if (all.size() < 2) continue;
            ui.option(COAX_VARIANT.get(i), OptionSet.of(Integer.class, IntStream.range(0, all.size()).boxed().toList(),
                            v -> MachineGunProfile.name(all.get(v))))
                    .id("coax_variant_" + i).label(Component.translatable("weapons.modernarsenal.ui.variant"))
                    .valueTooltip(Component.translatable("weapons.modernarsenal.ui.variant.tooltip")).command(SET_COAX_VARIANT.get(i));
        }
    }

    private void anglesUi(UiSchema.Builder ui) {
        ui.group("angles", Component.translatable("cbc.modernarsenal.ui.angles"));
        ui.number(PITCH).id("pitch_adjust").label(Component.translatable("cbc.modernarsenal.ui.pitch_adjust"))
                .valueTooltip(Component.translatable("cbc.modernarsenal.ui.adjust.tooltip"))
                .range(-MAX_ADJUST, MAX_ADJUST).format("%.0f").unit("°").command(SET_PITCH);
        ui.number(YAW).id("yaw_adjust").label(Component.translatable("cbc.modernarsenal.ui.yaw_adjust"))
                .valueTooltip(Component.translatable("cbc.modernarsenal.ui.adjust.tooltip"))
                .range(-MAX_ADJUST, MAX_ADJUST).format("%.0f").unit("°").command(SET_YAW);
    }

    public void serverTick(ServerLevel level) {
        if (port == null || !port.deviceName().equals(name)) {
            if (registration != null) registration.remove(level);
            registration = new PortRegistration();
            port = new CannonMountPort(mount, registration.endpoint(), name);
        }
        registration.tick(level, port);
    }

    public void remove() {
        support.clearRuntimeLinksAndSessions();
        if (registration != null) registration.remove(mount.getLevel());
        registration = null;
        port = null;
    }

    private int coaxVariant(int i) {
        if (mount.getLevel() instanceof ServerLevel level) {
            AbstractContraptionEntity cannon = CoaxFire.contraptionOf(mount);
            List<BlockPos> guns = CoaxFire.carried(cannon);
            if (i < guns.size()) coaxVariant[i] = CoaxFire.read(level, cannon, guns.get(i),
                    gun -> Math.max(0, gun.variants().indexOf(gun.variant())), 0);
        }
        return coaxVariant[i];
    }

    private void setCoaxVariant(int i, int v) {
        coaxVariant[i] = v;
        editCoax(i, gun -> {
            List<ResourceLocation> all = gun.variants();
            if (v < all.size()) gun.setVariant(all.get(v));
        });
    }

    private void editCoax(int i, Consumer<Gun> change) {
        if (!(mount.getLevel() instanceof ServerLevel level)) return;
        AbstractContraptionEntity cannon = CoaxFire.contraptionOf(mount);
        List<BlockPos> guns = CoaxFire.carried(cannon);
        if (i < guns.size()) CoaxFire.edit(level, cannon, guns.get(i), change);
    }

    private List<ResourceLocation> variants(AbstractContraptionEntity cannon, BlockPos local) {
        StructureTemplate.StructureBlockInfo info = cannon.getContraption().getBlocks().get(local);
        return mount.getLevel() != null && info != null && info.state().getBlock() instanceof MachineGunBlock block
                ? block.variants(mount.getLevel().registryAccess()) : List.of();
    }

    private int adjust(boolean pitch) {
        ScrollValueBehaviour knob = knob(pitch);
        return knob == null ? 0 : knob.getValue();
    }

    private void setAdjust(boolean pitch, double value) {
        ScrollValueBehaviour knob = knob(pitch);
        if (knob != null) knob.setValue((int) Math.round(value));
    }

    private ScrollValueBehaviour knob(boolean pitch) {
        return mount instanceof FixedCannonMountBlockEntity f ? f.getBehaviour(pitch
                ? FixedCannonMountScrollValueBehaviour.PITCH_TYPE : FixedCannonMountScrollValueBehaviour.YAW_TYPE) : null;
    }

    private static boolean validAdjust(Double v) {
        return v != null && Math.abs(v) <= MAX_ADJUST;
    }

    /** Assembles the cannon if the mount holds none. */
    static void assemble(BlockEntity mount) throws AssemblyException {
        if (mount instanceof FixedCannonMountBlockEntity f && f.getContraption() == null) {
            ((FixedCannonMountAssembler) f).modernarsenal$assemble();
        } else if (mount instanceof CannonMountBlockEntity c && c.getContraption() == null) {
            ((CannonMountAssembler) c).modernarsenal$assemble();
        }
    }

    /** Disassembles the cannon if the mount holds one; true if it did. */
    static boolean disassemble(BlockEntity mount) {
        if (mount instanceof FixedCannonMountBlockEntity f && f.getContraption() != null) f.disassemble();
        else if (mount instanceof CannonMountBlockEntity c && c.getContraption() != null) c.disassemble();
        else return false;
        return true;
    }

    static void toggleAssembly(BlockEntity mount) throws AssemblyException {
        if (!disassemble(mount)) assemble(mount);
    }
}
