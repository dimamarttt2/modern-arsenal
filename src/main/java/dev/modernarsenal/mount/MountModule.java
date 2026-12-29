package dev.modernarsenal.mount;

import com.simibubi.create.api.registry.CreateRegistries;
import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPointType;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.core.module.MAModule;
import dev.modernarsenal.mount.client.MountClient;
import dev.modernarsenal.offset.OffsetBlockEntity;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.weapons.CoaxFire;
import dev.modernarsenal.weapons.atgm.launcher.AtgmLauncherBlockEntity;
import dev.modernarsenal.weapons.block.GunHost;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.joml.Vector3f;

import java.util.List;

/**
 * Mounts: a weapon and a channel turned together without a Sable body of their own. What is here knows nothing of the
 * block they stand on; that one is a qModeling workspace and is registered by its integration.
 */
public final class MountModule implements MAModule {

    /** Our own parts: they ask their carrier where they are. */
    private static final MountPart PARTS = new MountPart() {

        @Override
        public boolean is(BlockEntity be) {
            return be instanceof AtgmLauncherBlockEntity || be instanceof OpticsModuleBlockEntity || be instanceof OffsetBlockEntity && be instanceof GunHost;
        }

        @Override
        public Slot slot(BlockEntity be) {
            return be instanceof OpticsModuleBlockEntity && !(be instanceof GunHost) ? Slot.OPTICS : Slot.WEAPON;
        }

        @Override
        public List<BlockPos> members(BlockEntity be) {
            return be instanceof AtgmLauncherBlockEntity launcher ? launcher.groupPositions() : MountPart.super.members(be);
        }

        @Override
        public Vector3f axis(BlockEntity be) {
            OffsetBlockEntity part = (OffsetBlockEntity) be;
            return part.restTurn().transform(part.facing().step());
        }

        @Override
        public void carry(BlockEntity be, Seat seat) {
            ((OffsetBlockEntity) be).ride(seat);
        }

        @Override
        public void release(BlockEntity be) {
            ((OffsetBlockEntity) be).ride(null);
        }
    };

    @Override
    public String id() {
        return "mount";
    }

    @Override
    public void init(IEventBus modBus) {
        MountPart.KINDS.add(PARTS);
        CoaxFire.registerMount(be -> be instanceof MountHost host && host.mount().cannon() != null ? host.mount().cannon().entity() : null);
        DeferredRegister<ArmInteractionPointType> points = DeferredRegister.create(CreateRegistries.ARM_INTERACTION_POINT_TYPE, ModernArsenal.MOD_ID);
        points.register("mount", MountPoint.Type::new);
        points.register(modBus);
        modBus.addListener((RegisterPayloadHandlersEvent e) ->
                e.registrar("1").playToClient(MountAimPacket.TYPE, MountAimPacket.CODEC, MountAimPacket::handle));
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload e) -> {
            if (e.getLevel() instanceof Level level) {
                Seat.forget(level);
                Mount.forget(level);
            }
        });
    }

    @Override
    public void initClient(IEventBus modBus) {
        MountClient.init();
    }
}
