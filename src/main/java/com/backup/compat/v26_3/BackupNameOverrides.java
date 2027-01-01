package com.backup.compat.v26_3;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.level.storage.LevelStorageSource;

/**
 * Per-access custom base names for the edit-world rename screen. Kept outside
 * the mixin package so normal code may reference it.
 */
public final class BackupNameOverrides {
    private static final Map<LevelStorageSource.LevelStorageAccess, String> OVERRIDES = new ConcurrentHashMap<>();

    private BackupNameOverrides() {
    }

    public static void put(LevelStorageSource.LevelStorageAccess access, String baseName) {
        OVERRIDES.put(access, baseName);
    }

    public static String get(LevelStorageSource.LevelStorageAccess access) {
        return OVERRIDES.get(access);
    }

    public static void remove(LevelStorageSource.LevelStorageAccess access) {
        OVERRIDES.remove(access);
    }
}
