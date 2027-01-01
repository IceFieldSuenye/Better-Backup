package com.backup.backup;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Enumeration;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import net.minecraft.util.FileUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Extracts a world backup into a temporary folder and swaps it into the save
 * directory. All destructive steps are performed only after a complete,
 * validated extraction.
 */
public final class BackupRestore {
    private static final Logger LOGGER = LoggerFactory.getLogger("backup");

    private BackupRestore() {
    }

    public static Path extractToTemp(Path backupFile, String levelId, Path worldDirectory) throws IOException {
        if (!BackupRepository.isBackupOfWorld(backupFile, levelId)) {
            throw new IOException("The selected ZIP does not contain the current world");
        }

        Path savesDirectory = worldDirectory.getParent();
        if (savesDirectory == null) {
            throw new IOException("The world directory has no parent");
        }

        Path tempDirectory = Files.createTempDirectory(savesDirectory, ".backup-restore-");
        boolean success = false;
        String prefix = levelId + "/";
        try {
            try (ZipFile zip = new ZipFile(backupFile.toFile())) {
                Enumeration<? extends ZipEntry> entries = zip.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry entry = entries.nextElement();
                    if (entry.isDirectory()) {
                        continue;
                    }

                    String entryName = entry.getName().replace('\\', '/');
                    if (!entryName.startsWith(prefix)) {
                        continue;
                    }
                    String relative = entryName.substring(prefix.length());
                    if (relative.isEmpty()) {
                        continue;
                    }

                    Path target = tempDirectory.resolve(relative).normalize();
                    if (!target.startsWith(tempDirectory)) {
                        throw new IOException("Backup entry escapes the restore directory: " + entry.getName());
                    }
                    if (target.getFileName().toString().equals("session.lock")) {
                        continue;
                    }

                    Path parent = target.getParent();
                    if (parent != null) {
                        Files.createDirectories(parent);
                    }
                    try (InputStream input = zip.getInputStream(entry)) {
                        Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING);
                    }
                }
            }

            if (!Files.isRegularFile(tempDirectory.resolve("level.dat"))) {
                throw new IOException("The backup does not contain level.dat");
            }
            success = true;
            return tempDirectory;
        } finally {
            if (!success) {
                deleteRecursively(tempDirectory);
            }
        }
    }

    public static void replaceWorldDirectory(Path extractedDirectory, Path worldDirectory) throws IOException {
        Path savesDirectory = worldDirectory.getParent();
        if (savesDirectory == null) {
            throw new IOException("The world directory has no parent");
        }

        Path oldDirectory = savesDirectory.resolve(".backup-old-" + UUID.randomUUID());
        boolean oldMoved = false;
        boolean newMoved = false;
        try {
            if (Files.exists(worldDirectory)) {
                moveDirectory(worldDirectory, oldDirectory);
                oldMoved = true;
            }
            moveDirectory(extractedDirectory, worldDirectory);
            newMoved = true;
        } catch (IOException | RuntimeException e) {
            if (oldMoved && !Files.exists(worldDirectory)) {
                try {
                    moveDirectory(oldDirectory, worldDirectory);
                } catch (IOException | RuntimeException restoreError) {
                    e.addSuppressed(restoreError);
                }
            }
            throw e;
        } finally {
            if (oldMoved && newMoved) {
                deleteRecursively(oldDirectory);
            }
        }
    }

    public static Path createSafetyBackup(Path worldDirectory, String levelId, Path backupDirectory) throws IOException {
        FileUtil.createDirectoriesSafe(backupDirectory);
        Path tempFile = Files.createTempFile(backupDirectory, ".backup-", ".part");
        boolean success = false;
        try {
            BackupZipWriter.writeWorldZip(worldDirectory, levelId, tempFile);
            if (!BackupRepository.isBackupOfWorld(tempFile, levelId)) {
                throw new IOException("The created safety backup does not contain the current world root");
            }

            String fileName = FileUtil.findAvailableName(
                    backupDirectory, BackupNames.defaultBase(levelId), ".zip");
            Path target = backupDirectory.resolve(fileName);
            moveNew(tempFile, target);
            success = true;
            return target;
        } finally {
            if (!success) {
                try {
                    Files.deleteIfExists(tempFile);
                } catch (IOException e) {
                    LOGGER.warn("Could not delete temporary safety backup {}", tempFile, e);
                }
            }
        }
    }

    private static void moveDirectory(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(source, target);
        }
    }

    private static void moveNew(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(source, target);
        }
    }

    public static void deleteRecursively(Path directory) {
        if (directory == null || !Files.exists(directory)) {
            return;
        }
        try {
            Files.walkFileTree(directory, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                    Files.deleteIfExists(file);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path dir, IOException failure) throws IOException {
                    if (failure != null) {
                        throw failure;
                    }
                    Files.deleteIfExists(dir);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            LOGGER.warn("Could not delete temporary world directory {}", directory, e);
        }
    }
}
