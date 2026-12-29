package dev.modernarsenal.compat.qmodeling.mixin;

import dev.modernarsenal.compat.qmodeling.MountFolders;
import net.minecraft.client.resources.language.I18n;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** A mount's own folders are shown under their translated names. */
@Mixin(targets = "qwxon.qmodeling.client.screen.WorkspaceScreen$FolderEntry", remap = false)
public abstract class FolderEntryMixin {

    @ModifyArg(method = "render", at = @At(value = "INVOKE",
            target = "Lqwxon/qmodeling/client/screen/WorkspaceScreen;trimWithEllipsis(Ljava/lang/String;I)Ljava/lang/String;"), index = 0)
    private String modernarsenal$name(String text) {
        int end = text.indexOf(' ');
        String folder = end < 0 ? text : text.substring(0, end);
        return MountFolders.fixed(folder) ? I18n.get("mount.modernarsenal.folder." + folder) + text.substring(end) : text;
    }
}
