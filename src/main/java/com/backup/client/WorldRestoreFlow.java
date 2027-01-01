package com.backup.client;

import com.backup.backup.BackupRestore;
import java.io.IOException;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.GenericWaitingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Replaces a world save with a selected backup and re-opens the world.
 *
 * The current world is closed before anything is written. Extraction goes to
 * a temporary directory and is only swapped in after it has been validated.
 * On failure the save directory is left untouched whenever possible, the title
 * screen is restored, and the error is shown as a system toast.
 */
public final class WorldRestoreFlow {
    private static final Logger LOGGER = LoggerFactory.getLogger("backup");
    private static boolean active;

    private WorldRestoreFlow() {
    }

    public static boolean startFromGame(LocalBackupContext context, Path backupFile, boolean backupCurrent) {
        if (active) {
            return false;
        }
        Minecraft minecraft = context.minecraft();
        if (minecraft.level == null || minecraft.getSingleplayerServer() == null) {
            return false;
        }

        String levelId = context.levelId();
        Path worldDirectory = context.worldDirectory();
        Path backupDirectory = context.backupDirectory();
        active = true;
        try {
            minecraft.disconnectWithSavingScreen();
        } catch (Throwable throwable) {
            active = false;
            LOGGER.error("Could not close the current world before restoring {}", backupFile, throwable);
            if (minecraft.level != null) {
                showErrorToast(minecraft, backupFile, throwable);
                minecraft.gui.setScreen(null);
            } else {
                failRestore(minecraft, backupFile, throwable);
            }
            return false;
        }

        beginAfterWorldClosed(minecraft, backupFile, levelId, worldDirectory, backupDirectory, backupCurrent);
        return true;
    }

    public static boolean startFromMenu(LevelStorageSource.LevelStorageAccess access,
                                        Path backupFile, boolean backupCurrent) {
        if (active) {
            return false;
        }

        Minecraft minecraft = Minecraft.getInstance();
        String levelId = access.getLevelId();
        Path worldDirectory = minecraft.getLevelSource().getLevelPath(levelId)
                .toAbsolutePath().normalize();
        Path backupDirectory = minecraft.getLevelSource().getBackupPath();
        active = true;
        try {
            access.close();
        } catch (IOException e) {
            active = false;
            LOGGER.error("Could not close the edit-world access before restoring {}", backupFile, e);
            return false;
        }

        beginAfterWorldClosed(minecraft, backupFile, levelId, worldDirectory, backupDirectory, backupCurrent);
        return true;
    }

    private static void beginAfterWorldClosed(Minecraft minecraft, Path backupFile, String levelId,
                                              Path worldDirectory, Path backupDirectory, boolean backupCurrent) {
        String backupName = backupFile.getFileName().toString();
        minecraft.gui.setScreen(GenericWaitingScreen.createWaitingWithoutButton(
                Component.translatable("backup.restore.progress.title"),
                Component.translatable("backup.restore.progress.message", Component.literal(backupName))
        ));

        Path normalizedWorldDirectory = worldDirectory.toAbsolutePath().normalize();
        Path normalizedBackupDirectory = backupDirectory.toAbsolutePath().normalize();
        Util.backgroundExecutor().execute(() -> {
            Path extractedDirectory = null;
            try {
                LOGGER.info("Restoring backup '{}' into world '{}'", backupFile, levelId);
                extractedDirectory = BackupRestore.extractToTemp(
                        backupFile, levelId, normalizedWorldDirectory);
                if (backupCurrent) {
                    Path safetyBackup = BackupRestore.createSafetyBackup(
                            normalizedWorldDirectory, levelId, normalizedBackupDirectory);
                    LOGGER.info("Created pre-restore safety backup '{}' for world '{}'", safetyBackup, levelId);
                }

                BackupRestore.replaceWorldDirectory(extractedDirectory, normalizedWorldDirectory);
                extractedDirectory = null;
                minecraft.execute(() -> openRestoredWorld(minecraft, levelId, backupFile));
            } catch (Throwable throwable) {
                BackupRestore.deleteRecursively(extractedDirectory);
                LOGGER.error("Could not restore backup {} into world {}", backupFile, levelId, throwable);
                minecraft.execute(() -> failRestore(minecraft, backupFile, throwable));
            }
        });
    }

    private static void openRestoredWorld(Minecraft minecraft, String levelId, Path backupFile) {
        try {
            if (!minecraft.getLevelSource().levelExists(levelId)) {
                throw new IOException("The restored world folder is missing");
            }
            minecraft.createWorldOpenFlows().openWorld(levelId, () -> minecraft.execute(() -> {
                active = false;
                showOpenFailureToast(minecraft);
                if (minecraft.level == null) {
                    minecraft.gui.setScreen(new TitleScreen());
                }
            }));
            active = false;
        } catch (Throwable throwable) {
            active = false;
            failRestore(minecraft, backupFile, throwable);
        }
    }

    private static void failRestore(Minecraft minecraft, Path backupFile, Throwable throwable) {
        active = false;
        LOGGER.error("Backup restore failed for {}", backupFile, throwable);
        minecraft.gui.setScreen(new TitleScreen());
        SystemToast.add(
                minecraft.gui.toastManager(),
                SystemToast.SystemToastId.WORLD_BACKUP,
                Component.translatable("backup.restore.failed.title"),
                Component.translatable(
                        "backup.restore.failed.message",
                        Component.literal(backupFile.getFileName().toString()),
                        Component.literal(LocalBackupContext.errorMessage(throwable))
                )
        );
    }

    private static void showErrorToast(Minecraft minecraft, Path backupFile, Throwable throwable) {
        SystemToast.add(
                minecraft.gui.toastManager(),
                SystemToast.SystemToastId.WORLD_BACKUP,
                Component.translatable("backup.restore.failed.title"),
                Component.translatable(
                        "backup.restore.failed.message",
                        Component.literal(backupFile.getFileName().toString()),
                        Component.literal(LocalBackupContext.errorMessage(throwable))
                )
        );
    }

    private static void showOpenFailureToast(Minecraft minecraft) {
        SystemToast.add(
                minecraft.gui.toastManager(),
                SystemToast.SystemToastId.WORLD_BACKUP,
                Component.translatable("backup.restore.failed.title"),
                Component.translatable("backup.restore.open_failed")
        );
    }
}
