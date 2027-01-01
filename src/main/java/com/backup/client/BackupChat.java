package com.backup.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Builds clickable backup-file names for chat and handles the client-side click
 * action. A local custom click event is used so this does not send anything to
 * the server and does not depend on command permissions.
 */
public final class BackupChat {
    private static final Logger LOGGER = LoggerFactory.getLogger("backup");
    public static final Identifier OPEN_BACKUP_ID = Identifier.fromNamespaceAndPath("backup", "open_backup_file");

    private BackupChat() {
    }

    public static Component fileLink(Path filePath) {
        return fileLink(filePath.getFileName().toString(), filePath);
    }

    public static Component fileLink(String fileName, Path filePath) {
        Style style = Style.EMPTY
                .withBold(false)
                .withUnderlined(true)
                .withClickEvent(new ClickEvent.Custom(
                        OPEN_BACKUP_ID,
                        Optional.of(StringTag.valueOf(filePath.toAbsolutePath().normalize().toString()))
                ));
        return Component.literal(fileName).withStyle(style);
    }

    public static boolean isOpenBackupClick(ClickEvent.Custom custom) {
        return OPEN_BACKUP_ID.equals(custom.id());
    }

    public static void handleOpen(ClickEvent.Custom custom) {
        Minecraft minecraft = Minecraft.getInstance();
        Path backupDirectory = minecraft.getLevelSource().getBackupPath().toAbsolutePath().normalize();

        Optional<Tag> payload = custom.payload();
        String rawPath = payload.isPresent() && payload.get() instanceof StringTag stringTag
                ? stringTag.asString().orElse(null)
                : null;
        if (rawPath == null || rawPath.isBlank()) {
            showMessage(minecraft, Component.translatable("backup.chat.open_invalid"));
            return;
        }

        Path file;
        try {
            file = Paths.get(rawPath).toAbsolutePath().normalize();
        } catch (InvalidPathException e) {
            LOGGER.warn("Invalid backup path in chat link: {}", rawPath, e);
            showMessage(minecraft, Component.translatable("backup.chat.open_invalid"));
            return;
        }

        String fileName = file.getFileName() == null ? "" : file.getFileName().toString();
        if (!fileName.toLowerCase(Locale.ROOT).endsWith(".zip")
                || file.getParent() == null
                || !file.getParent().equals(backupDirectory)) {
            LOGGER.warn("Rejected clickable backup path outside the backup directory: {}", file);
            showMessage(minecraft, Component.translatable("backup.chat.open_invalid"));
            return;
        }
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            showMessage(minecraft, Component.translatable("backup.chat.open_missing"));
            return;
        }

        try {
            BackupFileExplorer.openAndSelect(file);
        } catch (IOException e) {
            LOGGER.warn("Could not open backup folder for {}", file, e);
            showMessage(minecraft, Component.translatable(
                    "backup.chat.open_failed", Component.literal(LocalBackupContext.errorMessage(e))));
        }
    }

    private static void showMessage(Minecraft minecraft, Component message) {
        if (minecraft.player != null) {
            minecraft.player.sendSystemMessage(message);
        }
    }
}
