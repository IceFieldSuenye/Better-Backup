package com.backup.client;

import com.backup.compat.v26_3.BackupNameOverrides;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.EditWorldScreen;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Flow attached to the edit-world backup button. The original EditWorldScreen
 * lambda already chains a callback onto the returned future; that chain must be
 * completed only after our custom-named backup has finished (and must stay
 * pending while the name screen is open).
 */
public final class BackupFlow {
    private static final Logger LOGGER = LoggerFactory.getLogger("backup");

    private BackupFlow() {
    }

    public static CompletableFuture<Boolean> openRenameScreen(LevelStorageSource.LevelStorageAccess access) {
        Minecraft minecraft = Minecraft.getInstance();
        Screen parent = minecraft.gui.screen();
        CompletableFuture<Boolean> pending = new CompletableFuture<>();
        minecraft.gui.setScreen(new RenameBackupScreen(parent, access, pending));
        return pending;
    }

    static void confirm(LevelStorageSource.LevelStorageAccess access, CompletableFuture<Boolean> pending, String baseName) {
        BackupNameOverrides.put(access, baseName);
        CompletableFuture<Boolean> backup;
        try {
            backup = EditWorldScreen.makeBackupAndShowToast(access);
        } catch (Throwable throwable) {
            BackupNameOverrides.remove(access);
            LOGGER.error("Failed to start the vanilla backup flow", throwable);
            if (!pending.isDone()) {
                pending.complete(false);
            }
            return;
        }

        backup.whenComplete((success, throwable) -> {
            BackupNameOverrides.remove(access);
            if (throwable != null) {
                LOGGER.error("Vanilla backup flow completed exceptionally", throwable);
                if (!pending.isDone()) {
                    pending.complete(false);
                }
                return;
            }
            if (!pending.isDone()) {
                pending.complete(Boolean.TRUE.equals(success));
            }
        });
    }
}
