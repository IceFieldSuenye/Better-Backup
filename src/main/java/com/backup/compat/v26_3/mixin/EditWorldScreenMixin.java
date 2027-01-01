package com.backup.compat.v26_3.mixin;

import com.backup.client.BackupFlow;
import com.backup.client.BackupListScreen;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.EditWorldScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Intercepts the backup button on the edit-world screen. The original lambda
 * still attaches its completion callback to the future returned here; we keep it
 * pending while our name screen is open and complete it after the custom-named
 * vanilla backup has finished.
 */
@Mixin(EditWorldScreen.class)
public abstract class EditWorldScreenMixin {
    @Shadow
    private LevelStorageSource.LevelStorageAccess levelAccess;

    @Redirect(
            method = "<init>",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/components/Button;builder(Lnet/minecraft/network/chat/Component;Lnet/minecraft/client/gui/components/Button$OnPress;)Lnet/minecraft/client/gui/components/Button$Builder;",
                    ordinal = 5
            )
    )
    private Button.Builder backup$replaceBackupFolderButton(Component originalLabel, Button.OnPress originalAction) {
        return Button.builder(Component.translatable("backup.backup_list.title"),
                button -> Minecraft.getInstance().gui.setScreen(
                        new BackupListScreen(this.levelAccess, (Screen) (Object) this)));
    }

    @Redirect(
            method = "lambda$new$7(Lnet/minecraft/world/level/storage/LevelStorageSource$LevelStorageAccess;Lnet/minecraft/client/Minecraft;Lnet/minecraft/client/gui/components/Button;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/screens/worldselection/EditWorldScreen;makeBackupAndShowToast(Lnet/minecraft/world/level/storage/LevelStorageSource$LevelStorageAccess;)Ljava/util/concurrent/CompletableFuture;"
            )
    )
    private CompletableFuture<Boolean> backup$openRenameScreen(LevelStorageSource.LevelStorageAccess access) {
        return BackupFlow.openRenameScreen(access);
    }
}
