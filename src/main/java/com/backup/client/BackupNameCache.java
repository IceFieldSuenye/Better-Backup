package com.backup.client;

import com.backup.backup.BackupRepository;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.util.Util;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Keeps the current world's backup names ready for command Tab completion.
 * Scanning opens every ZIP in the backup directory, so it always runs on the
 * background executor and never blocks the command suggestion callback.
 * Overlapping requests are coalesced instead of starting parallel scans.
 */
public final class BackupNameCache {
    private static final Logger LOGGER = LoggerFactory.getLogger("backup");

    private record Request(String levelId, Path backupDirectory, long sequence) {
    }

    private record Snapshot(String levelId, List<String> names) {
    }

    private static final Snapshot EMPTY = new Snapshot(null, List.of());
    private static final Object LOCK = new Object();

    private static boolean scanning;
    private static long sequence;
    private static Request pending;
    private static volatile Snapshot published = EMPTY;

    private static String observedLevelId;
    private static boolean chatWasOpen;

    private BackupNameCache() {
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        IntegratedServer server = minecraft.getSingleplayerServer();
        if (server == null || minecraft.player == null) {
            observedLevelId = null;
            chatWasOpen = false;
            return;
        }
        String levelId = currentLevelId(server);
        if (levelId == null) {
            observedLevelId = null;
            chatWasOpen = false;
            return;
        }

        boolean chatOpen = minecraft.gui.screen() instanceof ChatScreen;
        // Refresh on entering another world and every time the chat opens, so
        // backups added or removed outside this mod are picked up as well.
        boolean refresh = !levelId.equals(observedLevelId) || (chatOpen && !chatWasOpen);
        observedLevelId = levelId;
        chatWasOpen = chatOpen;
        if (refresh) {
            requestRefresh(minecraft, levelId);
        }
    }

    /**
     * Called on the client thread. Returns the last completed scan for the
     * current world; a missing snapshot returns an empty list and starts one.
     */
    public static List<String> namesForCurrentWorld() {
        Minecraft minecraft = Minecraft.getInstance();
        IntegratedServer server = minecraft.getSingleplayerServer();
        if (server == null || minecraft.player == null) {
            return List.of();
        }
        String levelId = currentLevelId(server);
        if (levelId == null) {
            return List.of();
        }
        Snapshot snapshot = published;
        if (!levelId.equals(snapshot.levelId())) {
            requestRefresh(minecraft, levelId);
            return List.of();
        }
        return snapshot.names();
    }

    /** Starts a fresh scan right away (called after a backup file changed). */
    public static void refreshNow() {
        Minecraft minecraft = Minecraft.getInstance();
        IntegratedServer server = minecraft.getSingleplayerServer();
        if (server == null || minecraft.player == null) {
            return;
        }
        String levelId = currentLevelId(server);
        if (levelId != null) {
            requestRefresh(minecraft, levelId);
        }
    }

    private static void requestRefresh(Minecraft minecraft, String levelId) {
        Path backupDirectory = minecraft.getLevelSource().getBackupPath().toAbsolutePath().normalize();
        synchronized (LOCK) {
            pending = new Request(levelId, backupDirectory, ++sequence);
            if (scanning) {
                return;
            }
            scanning = true;
        }
        Util.backgroundExecutor().execute(BackupNameCache::runPending);
    }

    private static void runPending() {
        while (true) {
            Request request;
            synchronized (LOCK) {
                if (pending == null) {
                    scanning = false;
                    return;
                }
                request = pending;
                pending = null;
            }

            List<String> names;
            try {
                names = BackupRepository.listCurrentWorld(request.backupDirectory(), request.levelId())
                        .stream()
                        .map(BackupRepository.BackupEntry::baseName)
                        .toList();
            } catch (Throwable throwable) {
                LOGGER.error("Could not scan backup names for command completion", throwable);
                names = List.of();
            }

            synchronized (LOCK) {
                if (request.sequence() == sequence) {
                    published = new Snapshot(request.levelId(), List.copyOf(names));
                }
            }
        }
    }

    private static String currentLevelId(IntegratedServer server) {
        try {
            Path root = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
            Path folder = root.getFileName();
            return folder == null ? null : folder.toString();
        } catch (RuntimeException exception) {
            return null;
        }
    }
}
