package com.backup.client;

import com.backup.backup.BackupRepository;
import java.util.List;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * /backup load flow: resolves the selected backup, asks for confirmation
 * (optionally backing up the current save), then hands off to WorldRestoreFlow.
 */
public final class LoadBackupFlow {
    private static final Logger LOGGER = LoggerFactory.getLogger("backup");
    private static LoadBackupFlow active;

    private enum Stage {
        WAITING_CHAT,
        SCANNING,
        CONFIRMING,
        DONE
    }

    private final LocalBackupContext context;
    private final CommandSourceStack source;
    private final String requestedName;
    private Stage stage = Stage.WAITING_CHAT;
    private volatile boolean finished;
    private BackupRepository.BackupEntry target;
    private BackupConfirmScreen confirmScreen;

    private LoadBackupFlow(LocalBackupContext context, CommandSourceStack source, String requestedName) {
        this.context = context;
        this.source = source;
        this.requestedName = requestedName;
    }

    public static boolean begin(CommandSourceStack source, String requestedName) {
        if (requestedName == null || requestedName.isBlank()) {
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
        active = new LoadBackupFlow(context, source, requestedName);
        return true;
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        LoadBackupFlow flow = active;
        if (flow != null) {
            flow.tick();
        }
    }

    private void tick() {
        if (this.finished) {
            return;
        }
        if (this.stage == Stage.WAITING_CHAT) {
            if (this.context.minecraft().gui.screen() instanceof ChatScreen) {
                return;
            }
            if (!this.ensureContext()) {
                return;
            }
            this.stage = Stage.SCANNING;
            this.scan();
        } else if (this.stage == Stage.CONFIRMING) {
            if (this.context.minecraft().gui.screen() != this.confirmScreen) {
                this.abandon();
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

    private void scan() {
        Util.backgroundExecutor().execute(() -> {
            try {
                List<BackupRepository.BackupEntry> entries = BackupRepository.listCurrentWorld(
                        this.context.backupDirectory(), this.context.levelId());
                BackupRepository.Lookup lookup = BackupRepository.findByName(entries, this.requestedName);
                this.context.minecraft().execute(() -> this.handleLookup(lookup));
            } catch (Throwable throwable) {
                LOGGER.error("Could not inspect backups for loading", throwable);
                this.context.minecraft().execute(() -> this.finishFailure(Component.translatable(
                        "backup.command.failed",
                        Component.literal(LocalBackupContext.errorMessage(throwable)))));
            }
        });
    }

    private void handleLookup(BackupRepository.Lookup lookup) {
        if (this.finished) {
            return;
        }
        if (!this.ensureContext()) {
            return;
        }
        if (lookup.ambiguous()) {
            this.finishFailure(Component.translatable(
                    "backup.command.load.ambiguous", Component.literal(this.requestedName)));
            return;
        }
        if (lookup.entry() == null) {
            this.finishFailure(Component.translatable(
                    "backup.command.load.not_found", Component.literal(this.requestedName)));
            return;
        }

        this.target = lookup.entry();
        this.confirmScreen = BackupConfirmScreen.loadConfirmation(
                this.target.fileName(), this::confirmLoad, this::cancelConfirm);
        this.context.minecraft().gui.setScreen(this.confirmScreen);
        this.stage = Stage.CONFIRMING;
    }

    private void confirmLoad(boolean backupCurrent) {
        if (this.finished || this.stage != Stage.CONFIRMING) {
            return;
        }
        if (!this.ensureContext()) {
            return;
        }

        this.finished = true;
        this.stage = Stage.DONE;
        this.releaseState();
        boolean started = WorldRestoreFlow.startFromGame(this.context, this.target.path(), backupCurrent);
        if (!started) {
            Screen current = this.context.minecraft().gui.screen();
            if (current != null && current == this.confirmScreen) {
                this.context.minecraft().gui.setScreen(null);
            }
            if (this.context.isStillCurrent()) {
                this.source.sendFailure(Component.translatable("backup.command.load.start_failed"));
            }
        }
        this.confirmScreen = null;
    }

    private void cancelConfirm() {
        if (this.finished) {
            return;
        }
        this.finished = true;
        this.stage = Stage.DONE;
        this.releaseState();
        this.closeConfirmIfCurrent();
        if (this.context.isStillCurrent()) {
            this.source.sendSuccess(() -> Component.translatable("backup.command.load.cancelled"), false);
        }
    }

    private void finishFailure(Component message) {
        if (this.finished) {
            return;
        }
        this.finished = true;
        this.stage = Stage.DONE;
        this.releaseState();
        this.closeConfirmIfCurrent();
        if (this.context.isStillCurrent()) {
            this.source.sendFailure(message);
        }
    }

    private void abandon() {
        if (this.finished) {
            return;
        }
        LOGGER.warn("The load confirmation screen disappeared outside the normal confirm/cancel flow");
        this.finished = true;
        this.stage = Stage.DONE;
        this.releaseState();
        this.confirmScreen = null;
    }

    private void releaseState() {
        if (active == this) {
            active = null;
            BackupOperations.release();
        }
    }

    private void closeConfirmIfCurrent() {
        Screen current = this.context.minecraft().gui.screen();
        if (current != null && current == this.confirmScreen) {
            this.context.minecraft().gui.setScreen(null);
        }
        this.confirmScreen = null;
    }
}
