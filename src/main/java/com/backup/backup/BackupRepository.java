package com.backup.backup;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Finds backups belonging to the current world. Ownership is determined from
 * the first path segment inside the ZIP, matching vanilla's backup layout.
 */
public final class BackupRepository {
    private static final Logger LOGGER = LoggerFactory.getLogger("backup");

    public record BackupEntry(Path path, String fileName, String baseName, long size, long modifiedMillis) {
    }

    public record Lookup(BackupEntry entry, boolean ambiguous) {
    }

    private BackupRepository() {
    }

    /**
     * Resolves a user-supplied base name (without .zip). An exact match wins;
     * otherwise a unique case-insensitive match is accepted.
     */
    public static Lookup findByName(List<BackupEntry> entries, String requestedName) {
        for (BackupEntry entry : entries) {
            if (entry.baseName().equals(requestedName)) {
                return new Lookup(entry, false);
            }
        }

        List<BackupEntry> caseInsensitive = new ArrayList<>();
        for (BackupEntry entry : entries) {
            if (entry.baseName().equalsIgnoreCase(requestedName)) {
                caseInsensitive.add(entry);
            }
        }
        if (caseInsensitive.size() == 1) {
            return new Lookup(caseInsensitive.get(0), false);
        }
        return new Lookup(null, caseInsensitive.size() > 1);
    }

    public static List<BackupEntry> listCurrentWorld(Path backupDirectory, String levelId) throws IOException {
        if (!Files.isDirectory(backupDirectory)) {
            return List.of();
        }

        List<BackupEntry> entries = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(backupDirectory)) {
            for (Path file : stream) {
                String fileName = file.getFileName().toString();
                if (fileName.length() <= ".zip".length()
                        || !fileName.regionMatches(true, fileName.length() - ".zip".length(), ".zip", 0, ".zip".length())) {
                    continue;
                }
                if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }
                if (!isBackupOfWorld(file, levelId)) {
                    continue;
                }
                try {
                    entries.add(new BackupEntry(
                            file,
                            fileName,
                            fileName.substring(0, fileName.length() - ".zip".length()),
                            Files.size(file),
                            Files.getLastModifiedTime(file).toMillis()
                    ));
                } catch (IOException e) {
                    LOGGER.warn("Could not inspect backup {}: {}", file, e.toString());
                }
            }
        }

        entries.sort(Comparator.comparingLong(BackupEntry::modifiedMillis).reversed()
                .thenComparing(BackupEntry::fileName));
        return entries;
    }

    public static boolean isBackupOfWorld(Path zipFile, String levelId) {
        try (ZipFile zip = new ZipFile(zipFile.toFile())) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                String name = entries.nextElement().getName();
                if (name == null) {
                    continue;
                }
                name = name.replace('\\', '/');
                while (name.startsWith("/")) {
                    name = name.substring(1);
                }
                if (name.isEmpty()) {
                    continue;
                }
                int slash = name.indexOf('/');
                String root = slash < 0 ? name : name.substring(0, slash);
                if (root.equals(levelId)) {
                    return true;
                }
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.debug("Cannot inspect backup {}: {}", zipFile, e.toString());
        }
        return false;
    }
}
