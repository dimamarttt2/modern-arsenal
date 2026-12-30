package dev.modernarsenal.mount.client;

import dev.modernarsenal.mount.Mount;
import dev.modernarsenal.mount.MountPart;
import dev.modernarsenal.optics.item.ConnectorTool;
import dev.modernarsenal.optics.item.OpticsConnectorItem;
import net.createmod.catnip.outliner.Outliner;
import net.createmod.ponder.api.level.PonderLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.Set;

public final class MountClient {

    private static final int MOUNT = 0xFFFFFF, OPTICS = 0x66CCFF;
    public static final int WEAPON = 0xFF6666, PIVOT = 0xFFDD55;
    /** Ticks between looks at a cannon's blocks. */
    private static final int SURVEY_INTERVAL = 10;

    private static BlockPos surveyed;
    private static long surveyedAt;
    private static Set<BlockPos> cannon = Set.of();

    public static int color(MountPart.Slot slot) {
        return slot == MountPart.Slot.WEAPON ? WEAPON : OPTICS;
    }

    public static void init() {
        Mount.staged = level -> level instanceof PonderLevel;
        NeoForge.EVENT_BUS.addListener(MountClient::onTick);
    }

    /** With the connector on a mount: what is attached to it. */
    private static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        ItemStack stack = OpticsConnectorItem.held(mc.player);
        BlockPos picked = stack.isEmpty() || OpticsConnectorItem.tool(stack) != ConnectorTool.MOUNT ? null : OpticsConnectorItem.pickedMount(stack);
        Mount mount = picked == null ? null : Mount.at(mc.level, picked).orElse(null);
        if (mount == null) return;
        outline(mc.level, picked, MOUNT);
        for (MountPart.Slot slot : MountPart.Slot.values()) {
            BlockPos at = mount.part(slot);
            var be = at == null ? null : mc.level.getBlockEntity(at);
            MountPart.of(be).ifPresent(kind -> kind.members(be).forEach(pos ->
                    outline(mc.level, pos, color(slot))));
        }
        // the cannon on the mount, or the one a click would put on it
        BlockPos weapon = mount.part(MountPart.Slot.WEAPON);
        BlockPos pivot = weapon != null ? weapon : mc.hitResult instanceof BlockHitResult hit ? hit.getBlockPos() : null;
        if (pivot != null && !mount.assembled()) cannon(mc.level, pivot);
    }

    /** The whole cannon, and in it the block it turns about. */
    private static void cannon(Level level, BlockPos pivot) {
        if (!pivot.equals(surveyed) || level.getGameTime() - surveyedAt >= SURVEY_INTERVAL || level.getGameTime() < surveyedAt) {
            surveyed = pivot;
            surveyedAt = level.getGameTime();
            cannon = Mount.cannonAt(level, pivot);
        }
        if (cannon.isEmpty()) return;
        AABB box = cannon.stream().map(AABB::new).reduce(AABB::minmax).orElseThrow();
        Outliner.getInstance().showAABB("mount_cannon", box).colored(WEAPON).lineWidth(1 / 16F);
        Outliner.getInstance().showAABB("mount_pivot", new AABB(pivot).inflate(1 / 32.0)).colored(PIVOT).lineWidth(1 / 16F);
    }

    private static void outline(Level level, BlockPos pos, int color) {
        VoxelShape shape = level.getBlockState(pos).getShape(level, pos);
        AABB box = shape.isEmpty() ? new AABB(pos) : shape.bounds().move(pos);
        Outliner.getInstance().showAABB("mount" + pos.asLong(), box).colored(color).lineWidth(1 / 32F);
    }

    private MountClient() {}
}
