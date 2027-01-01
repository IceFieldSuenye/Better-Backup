package com.backup.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Opens the backup list from /backup list or /backup load. The command runs
 * inside ChatScreen, so the actual screen switch waits until the chat has
 * closed; opening a screen immediately would let ChatScreen restore its draft
 * over the list.
 */
public final class BackupListOpenFlow {
    private record Pending(LocalBackupContext context, CommandSourceStack source) {
    }

    private static Pending pending;

    private BackupListOpenFlow() {
    }

    public static boolean begin(CommandSourceStack source) {
        LocalBackupContext context = LocalBackupContext.capture(source);
        if (context == null) {
            return false;
        }
        if (BackupOperations.isBusy() || pending != null) {
            source.sendFailure(Component.translatable("backup.command.busy"));
            return false;
        }
        pending = new Pending(context, source);
        return true;
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Pending current = pending;
        if (current == null) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.gui.screen() instanceof ChatScreen) {
            return;
        }
        pending = null;

        if (!current.context().isStillCurrent()) {
            current.source().sendFailure(Component.translatable("backup.command.only_singleplayer"));
            return;
        }
        if (current.context().server().isPublished()) {
            current.source().sendFailure(Component.translatable("backup.command.lan_disabled"));
            return;
        }
        minecraft.gui.setScreen(new BackupListScreen(current.context()));
    }
}
