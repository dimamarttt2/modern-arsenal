package dev.modernarsenal.weapons.block;

import net.minecraft.server.level.ServerLevel;
import dev.modernarsenal.optics.bus.PortRegistration;
import com.verr1.synaxis.foundation.command.CommandRegistry;
import com.verr1.synaxis.foundation.state.StateSchema;
import com.verr1.synaxis.foundation.ui.SynaxisUiText;
import com.verr1.synaxis.foundation.ui.UiSchema;
import dev.modernarsenal.offset.OffsetBlockEntity;
import dev.modernarsenal.weapons.WeaponsRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.resources.ResourceLocation;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/** A machine gun block: the {@link Gun} and its settings, nothing else. */
public class MachineGunBlockEntity extends OffsetBlockEntity implements GunHost {

    private final Gun gun = new Gun(this, this::markStateDirty, this::sendData);
    private final PortRegistration port = new PortRegistration();
    /** Put on a cannon, which takes it along when assembled. */
    private boolean settled;

    public MachineGunBlockEntity(BlockPos pos, BlockState state) {
        super(WeaponsRegistries.MACHINE_GUN_BE.get(), pos, state);
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        ResourceLocation chosen = input.get(WeaponsRegistries.VARIANT.get());
        if (chosen != null) gun.setVariant(chosen);
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        components.set(WeaponsRegistries.VARIANT.get(), gun.variant());
    }

    @Override
    public Gun gun() {
        return gun;
    }

    public boolean settled() {
        return settled;
    }

    public void settle() {
        settled = true;
        setChanged();
    }

    /** Built anew for each screen: the variant list needs the level's profiles. */
    @Override
    public UiSchema uiSchema() {
        networkSupport().ensureDefined();
        UiSchema.Builder ui = UiSchema.builder();
        defineUi(ui);
        return ui.build();
    }

    @Override
    protected void defineBodyState(StateSchema.Builder builder) {
        super.defineBodyState(builder);
        gun.defineState(builder);
    }

    @Override
    protected void defineBodyCommands(CommandRegistry commands) {
        gun.defineCommands(commands);
    }

    @Override
    protected void defineUi(UiSchema.Builder ui) {
        addDeviceNameUi(ui.page("settings", SynaxisUiText.text("common.page.settings"))
                .group("identity", SynaxisUiText.text("common.group.identity")));
        gun.beltUi(ui);
        gun.mountUi(ui);
    }

    @Override
    public void tick() {
        super.tick();
        gun.tick();
        if (level instanceof ServerLevel server) port.tick(server, new MachineGunPort(this, port.endpoint()));
    }

    @Override
    public void remove() {
        port.remove(level);
        super.remove();
    }

    @Override
    public void invalidate() {
        port.remove(level);
        super.invalidate();
    }

    @Override
    public List<ItemStack> contents() {
        return gun.contents();
    }

    @Override
    protected String defaultDeviceName() {
        return "MachineGun";
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        gun.write(tag, registries);
        if (settled) tag.putBoolean("settled", true);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        gun.read(tag, registries, clientPacket);
        settled = tag.getBoolean("settled");
    }
}
