package com.backup.client.command;

import com.backup.backup.BackupNames;
import com.backup.client.BackupListOpenFlow;
import com.backup.client.BackupNameCache;
import com.backup.client.InWorldBackupFlow;
import com.backup.client.LoadBackupFlow;
import com.backup.client.RemoveBackupFlow;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

/**
 * Client-side command tree. It needs no permission level and is not sent to
 * the server; the root requires an integrated server so remote servers keep
 * their own /backup command.
 */
public final class BackupCommands {
    private BackupCommands() {
    }

    public static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();

        var root = Commands.literal("backup")
                .requires(source -> Minecraft.getInstance().getSingleplayerServer() != null)
                .executes(BackupCommands::openNameDialog);

        root.then(Commands.literal("new")
                .then(Commands.argument("name", StringArgumentType.greedyString())
                        .executes(context -> startNamedBackup(context, false))));
        root.then(Commands.literal("latest")
                .then(Commands.argument("name", StringArgumentType.greedyString())
                        .executes(context -> startNamedBackup(context, true))));
        root.then(Commands.literal("load")
                .executes(BackupCommands::openBackupList)
                .then(Commands.argument("name", StringArgumentType.greedyString())
                        .suggests(BackupCommands::suggestBackupNames)
                        .executes(BackupCommands::loadBackup)));
        root.then(Commands.literal("remove")
                .then(Commands.argument("name", StringArgumentType.greedyString())
                        .executes(BackupCommands::removeBackup)));
        root.then(Commands.literal("list")
                .executes(BackupCommands::openBackupList));

        dispatcher.register(root);
    }

    private static int openNameDialog(CommandContext<CommandSourceStack> context) {
        return InWorldBackupFlow.beginNameDialog(context.getSource()) ? 1 : 0;
    }

    private static int openBackupList(CommandContext<CommandSourceStack> context) {
        return BackupListOpenFlow.begin(context.getSource()) ? 1 : 0;
    }

    private static int startNamedBackup(CommandContext<CommandSourceStack> context, boolean latest) {
        CommandSourceStack source = context.getSource();
        String rawName = StringArgumentType.getString(context, "name");
        String baseName = BackupNames.trimAndStripZip(rawName);
        if (baseName.isEmpty()) {
            source.sendFailure(Component.translatable("backup.command.invalid_name"));
            return 0;
        }
        return InWorldBackupFlow.beginDirect(source, baseName, latest) ? 1 : 0;
    }

    private static CompletableFuture<Suggestions> suggestBackupNames(CommandContext<CommandSourceStack> context,
                                                                     SuggestionsBuilder builder) {
        return SharedSuggestionProvider.suggest(BackupNameCache.namesForCurrentWorld(), builder);
    }

    private static int loadBackup(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        String rawName = StringArgumentType.getString(context, "name");
        String requestedName = BackupNames.trimAndStripZip(rawName);
        if (requestedName.isEmpty()) {
            // "/backup load " with no name behaves like "/backup load".
            return openBackupList(context);
        }
        return LoadBackupFlow.begin(source, requestedName) ? 1 : 0;
    }

    private static int removeBackup(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        String rawName = StringArgumentType.getString(context, "name");
        String requestedName = BackupNames.trimAndStripZip(rawName);
        if (requestedName.isEmpty()) {
            source.sendFailure(Component.translatable("backup.command.invalid_name"));
            return 0;
        }
        return RemoveBackupFlow.begin(source, requestedName) ? 1 : 0;
    }
}
