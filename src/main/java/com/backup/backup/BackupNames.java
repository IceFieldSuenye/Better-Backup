package com.backup.backup;

import java.time.ZonedDateTime;
import net.minecraft.util.FileUtil;
import net.minecraft.world.level.storage.FileNameDateFormatter;

public final class BackupNames {
    private static final int EXTENSION_LENGTH = ".zip".length();
    private static final int MAX_FILE_NAME = 255;

    private BackupNames() {
    }

    /**
     * The exact prefix used by vanilla's LevelStorageAccess.makeWorldBackup.
     */
    public static String defaultBase(String levelId) {
        return FileNameDateFormatter.FORMATTER.format(ZonedDateTime.now()) + "_" + levelId;
    }

    /**
     * Trims a user supplied name and removes one trailing .zip (case-insensitive).
     */
    public static String trimAndStripZip(String input) {
        if (input == null) {
            return "";
        }
        String result = input.trim();
        if (result.length() >= EXTENSION_LENGTH
                && result.regionMatches(true, result.length() - EXTENSION_LENGTH, ".zip", 0, EXTENSION_LENGTH)) {
            result = result.substring(0, result.length() - EXTENSION_LENGTH).trim();
        }
        return result;
    }

    /**
     * Resolves the name field of the naming screen: blank means the default base.
     */
    public static String resolveName(String input, String defaultBase) {
        String base = trimAndStripZip(input);
        return base.isEmpty() ? defaultBase : base;
    }

    /**
     * Mirrors the pre-processing done by FileUtil.findAvailableName, without the
     * collision suffix handling. Used only to decide whether a requested name is
     * the current latest backup and can therefore be replaced in place.
     */
    public static String normalizeBase(String input) {
        String result = FileUtil.sanitizeName(trimAndStripZip(input));
        if (!FileUtil.isPathPartPortable(result)) {
            result = "_" + result + "_";
        }
        int maxBaseLength = MAX_FILE_NAME - EXTENSION_LENGTH;
        if (result.length() > maxBaseLength) {
            result = result.substring(0, maxBaseLength);
        }
        return result;
    }
}
