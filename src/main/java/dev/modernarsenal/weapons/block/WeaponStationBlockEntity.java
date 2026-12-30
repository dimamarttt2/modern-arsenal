package dev.modernarsenal.weapons.block;

import com.verr1.synaxis.foundation.command.CommandRegistry;
import com.verr1.synaxis.foundation.state.StateSchema;
import com.verr1.synaxis.foundation.ui.UiSchema;
import dev.modernarsenal.optics.block.LinkType;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.weapons.WeaponsRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.resources.ResourceLocation;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;
import java.util.Optional;

/**
 * A remote weapon station: a machine gun and its sight in one block. As a gun it is linked to any sight's post and
 * laid from there; as an optics module of the station crew (day and thermal) it is a post's sight itself, its camera
 * on the cradle, so the view turns with the gun and the gun follows the gaze at its own drives.
 */
public class WeaponStationBlockEntity extends OpticsModuleBlockEntity implements GunHost {

    private final Gun gun = new Gun(this, this::markStateDirty, this::sendData);

    public WeaponStationBlockEntity(BlockPos pos, BlockState state) {
        super(WeaponsRegistries.WEAPON_STATION_BE.get(), pos, state);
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

    @Override
    public Optional<Gun> ownGun() {
        return Optional.of(gun);
    }

    @Override
    public Crew crew() {
        return Crew.STATION;
    }

    @Override
    public boolean dual() {
        return true;
    }

    @Override
    public boolean thermalOnly() {
        return false;
    }

    @Override
    protected boolean turnsHead() {
        return false;
    }

    @Override
    public Quaternionf view(float partialTick) {
        return gun.aim(gun.yaw(partialTick), gun.pitch(partialTick), partialTick);
    }

    /** The camera on the cradle, at the profile's sight point. */
    @Override
    public Vec3 eyeLocal(float partialTick) {
        return gun.profile().map(p -> gun.local(p, gun.mountYaw(partialTick), gun.yaw(partialTick),
                        gun.pitch(partialTick), p.sight(), partialTick))
                .orElseGet(() -> centerLocal(partialTick));
    }

    @Override
    public void tick() {
        super.tick();
        gun.useRates((float) rate(LinkType.TURRET_BEARING), (float) rate(LinkType.GUN_BEARING));
        if (level != null && level.isClientSide) steerFromLocalGaze();
        if (level != null && (level.isClientSide ? localGaze.apply(this) != null : gaze().isPresent())) {
            float[] hold = stabilization(gun.yaw(1), gun.pitch(1));
            gun.stabilize(hold[0], hold[1]);
        }
        gun.tick();
    }

    /** Its own player looking through it turns the gun at once, without waiting for the server's echo. */
    private void steerFromLocalGaze() {
        Vector3f gaze = localGaze.apply(this);
        gun.steerHere(gaze != null);
        if (gaze == null) return;
        float[] angles = headAngles(gaze);
        gun.setTarget(angles[0], angles[1]);
    }

    @Override
    protected void defineBodyState(StateSchema.Builder builder) {
        super.defineBodyState(builder);
        gun.defineState(builder);
    }

    @Override
    protected void defineBodyCommands(CommandRegistry commands) {
        super.defineBodyCommands(commands);
        gun.defineCommands(commands);
    }

    /**
     * One aim page for the whole station: the aim rates are the gun's drive rates, which turn the view too; the gun
     * still follows other sights it is linked to, and the post's bearings, if any, still turn.
     */
    @Override
    protected void aimUi(UiSchema.Builder ui) {
        super.aimUi(ui);
        gun.followSightUi(ui);
    }

    /** The belt, the variant and the fittings on the main page. */
    @Override
    protected void mainUi(UiSchema.Builder ui) {
        gun.beltUi(ui);
        gun.fittingsUi(ui);
    }

    @Override
    public List<ItemStack> contents() {
        return gun.contents();
    }

    @Override
    protected String defaultDeviceName() {
        return "WeaponStation";
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        CompoundTag gunTag = new CompoundTag();
        gun.write(gunTag, registries);
        tag.put("gun", gunTag);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        gun.read(tag.getCompound("gun"), registries, clientPacket);
    }
}
