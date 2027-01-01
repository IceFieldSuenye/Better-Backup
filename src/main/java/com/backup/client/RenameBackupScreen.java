package com.backup.client;

import com.backup.backup.BackupNames;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelStorageSource;

/**
 * Name screen for the vanilla "edit world" backup button (v0.1 flow).
 */
public final class RenameBackupScreen extends BackupNameScreen {
    private final Screen parent;
    private final LevelStorageSource.LevelStorageAccess access;
    private final CompletableFuture<Boolean> pending;

    public RenameBackupScreen(Screen parent, LevelStorageSource.LevelStorageAccess access,
                              CompletableFuture<Boolean> pending) {
        super(
                Component.translatable("backup.rename.title"),
                BackupNames.defaultBase(access.getLevelId()),
                Component.translatable("backup.rename.help")
        );
        this.parent = parent;
        this.access = access;
        this.pending = pending;
    }

    @Override
    protected void onConfirm(String baseName) {
        BackupFlow.confirm(this.access, this.pending, baseName);
    }

    @Override
    protected void onCancel() {
        Minecraft.getInstance().gui.setScreen(this.parent);
    }
}
