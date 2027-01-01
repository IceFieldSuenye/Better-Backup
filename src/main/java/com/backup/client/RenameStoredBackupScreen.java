package com.backup.client;

import com.backup.backup.BackupNames;
import com.backup.backup.BackupRepository;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FileUtil;
import net.minecraft.util.Util;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Name screen used by the backup list to rename an existing backup ZIP. The
 * file itself is moved on the background executor; the completion callback is
 * invoked on the client thread and only while this screen is still the active
 * one. The current name is pre-filled so it can be edited.
 */
public final class RenameStoredBackupScreen extends BackupNameScreen {
    private static final Logger LOGGER = LoggerFactory.getLogger("backup");

    /**
     * {@code renamed == false} with a {@code null} error means the name did not
     * change and nothing needs to be reported.
     */
    public record Result(boolean renamed, String fileName, Component error) {
        public static Result unchanged(String fileName) {
            return new Result(false, fileName, null);
        }

        public static Result renamed(String fileName) {
            return new Result(true, fileName, null);
        }

        public static Result failed(Component error) {
            return new Result(false, null, error);
        }
    }

    private final BackupRepository.BackupEntry entry;
    private final Path backupDirectory;
    private final Consumer<Result> onFinished;
    private final Runnable onCancel;
    private boolean submitted;

    public RenameStoredBackupScreen(BackupRepository.BackupEntry entry,
                                    Consumer<Result> onFinished, Runnable onCancel) {
        super(
                Component.translatable("backup.rename.title"),
                entry.baseName(),
                Component.translatable("backup.rename.entry.help"),
                entry.baseName(),
                Component.translatable("backup.rename.confirm")
        );
        this.entry = entry;
        this.backupDirectory = entry.path().getParent();
        this.onFinished = onFinished;
        this.onCancel = onCancel;
    }

    @Override
    protected void onConfirm(String baseName) {
        if (this.submitted) {
            return;
        }
        this.submitted = true;

        String normalized = BackupNames.normalizeBase(baseName);
        if (normalized.equalsIgnoreCase(this.entry.baseName())) {
            this.onFinished.accept(Result.unchanged(this.entry.fileName()));
            return;
        }

        Util.backgroundExecutor().execute(() -> {
            Result result;
            try {
                result = this.renameOnDisk(baseName);
            } catch (Throwable throwable) {
                LOGGER.error("Could not rename backup {}", this.entry.path(), throwable);
                result = Result.failed(Component.literal(LocalBackupContext.errorMessage(throwable)));
            }
            Result finalResult = result;
            this.minecraft.execute(() -> {
                if (this.minecraft.gui.screen() == this) {
                    this.onFinished.accept(finalResult);
                }
            });
        });
    }

    private Result renameOnDisk(String baseName) throws IOException {
        if (this.backupDirectory == null || !Files.isRegularFile(this.entry.path())) {
            return Result.failed(Component.translatable("backup.backup_list.rename_missing"));
        }

        // findAvailableName sanitizes the name and appends a counter when the
        // target already exists, matching the naming rules used for new backups.
        String availableName = FileUtil.findAvailableName(this.backupDirectory, baseName, ".zip");
        Path target = this.backupDirectory.resolve(availableName).normalize();
        if (!this.backupDirectory.equals(target.getParent())) {
            throw new IOException("Rename target is outside the backup directory");
        }
        if (target.equals(this.entry.path())) {
            return Result.unchanged(this.entry.fileName());
        }
        if (Files.exists(target)) {
            throw new IOException("Rename target already exists: " + target.getFileName());
        }

        try {
            Files.move(this.entry.path(), target, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(this.entry.path(), target);
        }
        return Result.renamed(target.getFileName().toString());
    }

    @Override
    protected void onCancel() {
        if (!this.submitted) {
            this.onCancel.run();
        }
    }
}
