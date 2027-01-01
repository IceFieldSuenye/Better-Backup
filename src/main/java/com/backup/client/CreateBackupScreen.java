package com.backup.client;

import net.minecraft.network.chat.Component;

/**
 * Name screen opened by the no-argument /backup command. The world is paused
 * by this screen; confirming hands control to InWorldBackupFlow.
 */
public final class CreateBackupScreen extends BackupNameScreen {
    private final InWorldBackupFlow flow;

    public CreateBackupScreen(InWorldBackupFlow flow, String defaultBase) {
        super(
                Component.translatable("backup.create.title"),
                defaultBase,
                Component.translatable("backup.create.help")
        );
        this.flow = flow;
    }

    @Override
    protected void onConfirm(String baseName) {
        this.flow.confirmNameScreen(baseName);
    }

    @Override
    protected void onCancel() {
        this.flow.cancelNameScreen();
    }
}
