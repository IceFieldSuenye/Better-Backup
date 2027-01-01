package com.backup.client;

import com.backup.backup.BackupNames;
import com.backup.backup.BackupRepository;
import com.backup.backup.BackupZipWriter;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.GenericWaitingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FileUtil;
import net.minecraft.util.Util;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * In-game backup state machine for /backup, /backup new, /backup latest.
 * The world is paused by the name screen or the original-style waiting screen;
 * only after the integrated server has paused do we force a save and write the
 * ZIP from a background thread.
 */
public final class InWorldBackupFlow {
    private static final Logger LOGGER = LoggerFactory.getLogger("backup");
    private static InWorldBackupFlow active;

    private enum Stage {
        PENDING_NAME,
        PENDING_WAITING,
        PENDING_LATEST_CONFIRM,
        NAME_UI,
        LATEST_CONFIRM_UI,
        WAITING_PAUSE,
        WAITING_SAVE,
        ZIPPING,
        DONE
    }

    private record CommitResult(Path target, String fileName, long size, boolean hadOldLatest,
                                BackupRepository.BackupEntry failedOldLatest) {
    }

    private final LocalBackupContext context;
    private final CommandSourceStack source;
    private final boolean latest;
    private String requestedBase;
    private Stage stage;
    private Screen nameScreen;
    private Screen confirmScreen;
    private Screen progressScreen;
    private volatile boolean finished;

    private InWorldBackupFlow(LocalBackupContext context, CommandSourceStack source, String requestedBase,
                              boolean latest, boolean nameDialog) {
        this.context = context;
        this.source = source;
        this.requestedBase = requestedBase;
        this.latest = latest;
        this.stage = nameDialog ? Stage.PENDING_NAME
                : (latest ? Stage.PENDING_LATEST_CONFIRM : Stage.PENDING_WAITING);
    }

    public static boolean beginDirect(CommandSourceStack source, String baseName, boolean latest) {
        if (baseName == null || baseName.isBlank()) {
            source.sendFailure(Component.translatable("backup.command.invalid_name"));
            return false;
        }
        LocalBackupContext context = LocalBackupContext.capture(source);
        if (context == null) {
            return false;
        }
        if (active != null || !BackupOperations.tryAcquire()) {
            source.sendFailure(Component.translatable("backup.command.busy"));
            return false;
        }
        active = new InWorldBackupFlow(context, source, baseName, latest, false);
        return true;
    }

    public static boolean beginNameDialog(CommandSourceStack source) {
        LocalBackupContext context = LocalBackupContext.capture(source);
        if (context == null) {
            return false;
        }
        if (active != null || !BackupOperations.tryAcquire()) {
            source.sendFailure(Component.translatable("backup.command.busy"));
            return false;
        }
        active = new InWorldBackupFlow(context, source, null, false, true);
        return true;
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        InWorldBackupFlow flow = active;
        if (flow != null) {
            flow.tick();
        }
    }

    private void tick() {
        if (this.finished) {
            return;
        }

        switch (this.stage) {
            case PENDING_NAME, PENDING_WAITING, PENDING_LATEST_CONFIRM -> {
                // Wait until the chat screen has closed; opening immediately from
                // the command callback would let ChatScreen keep/restore a draft.
                if (this.context.minecraft().gui.screen() instanceof ChatScreen) {
                    return;
                }
                if (!this.ensureContext()) {
                    return;
                }
                if (this.stage == Stage.PENDING_NAME) {
                    this.openNameScreen();
                } else if (this.stage == Stage.PENDING_LATEST_CONFIRM) {
                    this.openLatestConfirmScreen();
                } else {
                    this.openProgressScreen();
                }
            }
            case NAME_UI -> {
                if (this.context.minecraft().gui.screen() != this.nameScreen) {
                    this.abandonDialogScreen("name");
                }
            }
            case LATEST_CONFIRM_UI -> {
                if (this.context.minecraft().gui.screen() != this.confirmScreen) {
                    this.abandonDialogScreen("latest confirmation");
                }
            }
            case WAITING_PAUSE -> {
                if (!this.ensureContext()) {
                    return;
                }
                if (this.context.server().isPaused()) {
                    this.stage = Stage.WAITING_SAVE;
                    this.context.server().execute(this::saveOnServer);
                }
            }
            case WAITING_SAVE, ZIPPING, DONE -> {
            }
        }
    }

    private boolean ensureContext() {
        if (!this.context.isStillCurrent()) {
            this.finishFailure(Component.translatable("backup.command.only_singleplayer"));
            return false;
        }
        if (this.context.server().isPublished()) {
            this.finishFailure(Component.translatable("backup.command.lan_disabled"));
            return false;
        }
        return true;
    }

    private void openNameScreen() {
        this.nameScreen = new CreateBackupScreen(this, BackupNames.defaultBase(this.context.levelId()));
        this.context.minecraft().gui.setScreen(this.nameScreen);
        this.stage = Stage.NAME_UI;
    }

    private void openLatestConfirmScreen() {
        this.confirmScreen = BackupConfirmScreen.latestConfirmation(
                this.requestedBase, ignored -> this.confirmLatest(), this::cancelLatestConfirm);
        this.context.minecraft().gui.setScreen(this.confirmScreen);
        this.stage = Stage.LATEST_CONFIRM_UI;
    }

    private void confirmLatest() {
        if (this.finished) {
            return;
        }
        if (!this.ensureContext()) {
            return;
        }
        this.confirmScreen = null;
        this.openProgressScreen();
    }

    private void cancelLatestConfirm() {
        this.finishCancelled("backup.command.latest_cancelled");
    }

    private void openProgressScreen() {
        this.progressScreen = GenericWaitingScreen.createWaitingWithoutButton(
                Component.translatable("backup.progress.title"),
                Component.translatable("backup.progress.message")
        );
        this.context.minecraft().gui.setScreen(this.progressScreen);
        this.stage = Stage.WAITING_PAUSE;
    }

    public void confirmNameScreen(String baseName) {
        if (this.finished) {
            return;
        }
        if (baseName == null || baseName.isBlank()) {
            this.finishFailure(Component.translatable("backup.command.invalid_name"));
            return;
        }
        if (!this.ensureContext()) {
            return;
        }
        this.requestedBase = baseName;
        this.openProgressScreen();
    }

    public void cancelNameScreen() {
        this.finishCancelled("backup.command.cancelled");
    }

    private void finishCancelled(String messageKey) {
        if (this.finished) {
            return;
        }
        this.finished = true;
        this.stage = Stage.DONE;
        this.releaseState();
        this.closeOwnedScreen();
        if (this.context.isStillCurrent()) {
            this.source.sendSuccess(() -> Component.translatable(messageKey), false);
        }
    }

    private void abandonDialogScreen(String kind) {
        if (this.finished) {
            return;
        }
        LOGGER.warn("The {} dialog disappeared outside the normal confirm/cancel flow", kind);
        this.finished = true;
        this.stage = Stage.DONE;
        this.releaseState();
        this.nameScreen = null;
        this.confirmScreen = null;
    }

    private void releaseState() {
        if (active == this) {
            active = null;
        }
        BackupOperations.release();
    }

    private void closeOwnedScreen() {
        Screen current = this.context.minecraft().gui.screen();
        if (current != null && (current == this.nameScreen
                || current == this.confirmScreen || current == this.progressScreen)) {
            this.context.minecraft().gui.setScreen(null);
        }
        this.nameScreen = null;
        this.confirmScreen = null;
        this.progressScreen = null;
    }

    private void saveOnServer() {
        try {
            boolean saved = this.context.server().saveEverything(false, true, true);
            if (!saved) {
                this.failLater(new IOException("saveEverything returned false"));
                return;
            }
            if (!this.context.server().isPaused()) {
                this.failLater(new IOException("The world resumed while the backup was being prepared"));
                return;
            }
            Util.backgroundExecutor().execute(this::writeAndCommit);
        } catch (Throwable throwable) {
            this.failLater(throwable);
        }
    }

    private void writeAndCommit() {
        Path tempFile = null;
        try {
            LOGGER.info("Creating backup for world '{}' in {}", this.context.levelId(), this.context.backupDirectory());
            FileUtil.createDirectoriesSafe(this.context.backupDirectory());

            BackupRepository.BackupEntry oldLatestBefore = this.latest
                    ? latestEntry(this.context.backupDirectory(), this.context.levelId())
                    : null;

            tempFile = Files.createTempFile(this.context.backupDirectory(), ".backup-", ".part");
            long size = BackupZipWriter.writeWorldZip(
                    this.context.worldDirectory(),
                    this.context.levelId(),
                    tempFile
            );
            if (!BackupRepository.isBackupOfWorld(tempFile, this.context.levelId())) {
                throw new IOException("The created backup ZIP does not contain the current world root");
            }

            if (this.latest) {
                BackupRepository.BackupEntry oldLatestAfter = latestEntry(
                        this.context.backupDirectory(), this.context.levelId());
                if (!Objects.equals(oldLatestBefore, oldLatestAfter)) {
                    throw new IOException("The latest backup changed while the backup was being written");
                }
            }

            CommitResult result = this.commit(tempFile, oldLatestBefore, size);
            tempFile = null;
            this.context.minecraft().execute(() -> this.finishSuccess(result));
        } catch (Throwable throwable) {
            this.deleteQuietly(tempFile);
            this.failLater(throwable);
        }
    }

    private CommitResult commit(Path tempFile, BackupRepository.BackupEntry oldLatest, long size) throws IOException {
        Path backupDirectory = this.context.backupDirectory();
        Path target;
        boolean replaceExisting = false;

        if (this.latest && oldLatest != null) {
            String normalized = BackupNames.normalizeBase(this.requestedBase);
            if (oldLatest.baseName().equalsIgnoreCase(normalized)) {
                target = oldLatest.path();
                replaceExisting = true;
            } else {
                target = backupDirectory.resolve(
                        FileUtil.findAvailableName(backupDirectory, this.requestedBase, ".zip"));
            }
        } else {
            target = backupDirectory.resolve(
                    FileUtil.findAvailableName(backupDirectory, this.requestedBase, ".zip"));
        }

        if (this.latest && oldLatest != null && target.equals(oldLatest.path())) {
            replaceExisting = true;
        }

        if (replaceExisting) {
            moveReplacing(tempFile, target);
            return new CommitResult(target, target.getFileName().toString(), size, true, null);
        }

        moveNew(tempFile, target);

        BackupRepository.BackupEntry failedOldLatest = null;
        if (this.latest && oldLatest != null) {
            try {
                Files.deleteIfExists(oldLatest.path());
            } catch (IOException e) {
                failedOldLatest = oldLatest;
                LOGGER.warn("Failed to delete the old latest backup {}", oldLatest.path(), e);
            }
        }
        return new CommitResult(target, target.getFileName().toString(), size,
                this.latest && oldLatest != null, failedOldLatest);
    }

    private void finishSuccess(CommitResult result) {
        if (this.finished) {
            return;
        }
        this.finished = true;
        this.stage = Stage.DONE;
        this.releaseState();
        this.closeOwnedScreen();

        if (!this.context.isStillCurrent()) {
            return;
        }

        LOGGER.info("Created backup '{}' ({} bytes) for world '{}'", result.fileName(), result.size(), this.context.levelId());
        BackupNameCache.refreshNow();
        String sizeText = String.format(Locale.ROOT, "%.1f", result.size() / 1048576.0);
        String key;
        if (this.latest) {
            key = result.hadOldLatest()
                    ? "backup.command.created_latest"
                    : "backup.command.created_no_previous";
        } else {
            key = "backup.command.created";
        }
        this.source.sendSuccess(() -> Component.translatable(
                key, BackupChat.fileLink(result.target()), sizeText), false);

        if (result.failedOldLatest() != null) {
            this.source.sendFailure(Component.translatable(
                    "backup.command.old_latest_delete_failed",
                    BackupChat.fileLink(result.failedOldLatest().path())));
        }
    }

    private void finishFailure(Component message) {
        if (this.finished) {
            return;
        }
        this.finished = true;
        this.stage = Stage.DONE;
        this.releaseState();
        this.closeOwnedScreen();
        if (this.context.isStillCurrent()) {
            this.source.sendFailure(message);
        }
    }

    private void failLater(Throwable throwable) {
        LOGGER.error("In-world backup failed", throwable);
        Component message = Component.translatable("backup.command.failed",
                Component.literal(LocalBackupContext.errorMessage(throwable)));
        this.context.minecraft().execute(() -> this.finishFailure(message));
    }

    private void deleteQuietly(Path path) {
        if (path == null) {
            return;
        }
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            LOGGER.warn("Could not delete temporary backup file {}", path, e);
        }
    }

    private static BackupRepository.BackupEntry latestEntry(Path backupDirectory, String levelId) throws IOException {
        List<BackupRepository.BackupEntry> entries = BackupRepository.listCurrentWorld(backupDirectory, levelId);
        return entries.isEmpty() ? null : entries.get(0);
    }

    private static void moveNew(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(source, target);
        }
    }

    private static void moveReplacing(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException | FileAlreadyExistsException e) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
