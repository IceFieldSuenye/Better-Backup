package com.backup.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Reads the world icon embedded in a backup ZIP. Backup entries are rooted at
 * the world folder name, so the icon is {@code <levelId>/icon.png}, exactly as
 * vanilla's makeWorldBackup writes it. Reading is done off the client thread;
 * only the resulting image is handed back for texture upload.
 */
public final class BackupIcons {
    private static final Logger LOGGER = LoggerFactory.getLogger("backup");
    private static final int ICON_SIZE = 64;
    private static final int MAX_ICON_BYTES = 1024 * 1024;

    private BackupIcons() {
    }

    /**
     * @return a 64x64 image, or {@code null} when the backup has no usable icon
     */
    public static NativeImage read(Path backupZip, String levelId) {
        String wanted = levelId + "/icon.png";
        try (ZipFile zip = new ZipFile(backupZip.toFile())) {
            ZipEntry iconEntry = null;
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry candidate = entries.nextElement();
                if (candidate.isDirectory()) {
                    continue;
                }
                if (wanted.equals(normalizeEntryName(candidate.getName()))) {
                    iconEntry = candidate;
                    break;
                }
            }
            if (iconEntry == null) {
                return null;
            }
            if (iconEntry.getSize() > MAX_ICON_BYTES) {
                return null;
            }

            byte[] bytes;
            try (InputStream stream = zip.getInputStream(iconEntry)) {
                bytes = readLimited(stream, MAX_ICON_BYTES);
            }
            if (bytes == null) {
                return null;
            }

            NativeImage image = NativeImage.read(bytes);
            if (image.getWidth() != ICON_SIZE || image.getHeight() != ICON_SIZE) {
                image.close();
                return null;
            }
            return image;
        } catch (IOException | RuntimeException exception) {
            LOGGER.debug("Could not read the world icon from backup {}", backupZip, exception);
            return null;
        }
    }

    private static String normalizeEntryName(String name) {
        if (name == null) {
            return "";
        }
        String normalized = name.replace('\\', '/');
        while (normalized.startsWith("./")) {
            normalized = normalized.substring(2);
        }
        while (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }
        return normalized;
    }

    private static byte[] readLimited(InputStream stream, int limit) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int total = 0;
        int read;
        while ((read = stream.read(buffer)) != -1) {
            total += read;
            if (total > limit) {
                return null;
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }
}
