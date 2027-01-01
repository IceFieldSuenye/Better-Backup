package com.backup.client;

import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Captures the local singleplayer world context for a command and provides a
 * guard for asynchronous callbacks.
 */
public record LocalBackupContext(
        Minecraft minecraft,
        IntegratedServer server,
        LocalPlayer player,
        Path worldDirectory,
        Path backupDirectory,
        String levelId
) {
    public static LocalBackupContext capture(CommandSourceStack source) {
        Minecraft minecraft = Minecraft.getInstance();
        IntegratedServer server = minecraft.getSingleplayerServer();
        if (server == null || minecraft.player == null) {
            source.sendFailure(Component.translatable("backup.command.only_singleplayer"));
            return null;
        }
        if (server.isPublished()) {
            source.sendFailure(Component.translatable("backup.command.lan_disabled"));
            return null;
        }

        try {
            // LevelResource.ROOT may end with a "." element; normalize so the
            // last path component is the actual save-folder / level id.
            Path worldDirectory = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
            Path folderName = worldDirectory.getFileName();
            if (folderName == null) {
                source.sendFailure(Component.translatable("backup.command.only_singleplayer"));
                return null;
            }
            Path backupDirectory = minecraft.getLevelSource().getBackupPath();
            return new LocalBackupContext(
                    minecraft,
                    server,
                    minecraft.player,
                    worldDirectory,
                    backupDirectory,
                    folderName.toString()
            );
        } catch (RuntimeException e) {
            source.sendFailure(Component.translatable("backup.command.failed", Component.literal(errorMessage(e))));
            return null;
        }
    }

    public boolean isStillCurrent() {
        Minecraft current = Minecraft.getInstance();
        if (current.getSingleplayerServer() != this.server || current.player != this.player || current.level == null) {
            return false;
        }
        try {
            Path currentWorld = this.server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
            Path currentName = currentWorld.getFileName();
            return currentName != null && currentName.toString().equals(this.levelId);
        } catch (RuntimeException e) {
            return false;
        }
    }

    public static String errorMessage(Throwable throwable) {
        String message = throwable.getMessage();
        return message == null || message.isBlank() ? throwable.getClass().getSimpleName() : message;
    }
}
