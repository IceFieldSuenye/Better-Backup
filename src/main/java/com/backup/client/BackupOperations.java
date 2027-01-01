package com.backup.client;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Client-side single-flight guard for backup operations and list/remove tasks.
 */
public final class BackupOperations {
    private static final AtomicBoolean BUSY = new AtomicBoolean(false);

    private BackupOperations() {
    }

    public static boolean tryAcquire() {
        return BUSY.compareAndSet(false, true);
    }

    public static void release() {
        BUSY.set(false);
    }

    public static boolean isBusy() {
        return BUSY.get();
    }
}
