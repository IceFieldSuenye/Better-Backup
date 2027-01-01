package com.backup.client;

import com.backup.client.command.BackupCommands;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Client-only setup. Must only be referenced from BackupMod when the physical
 * side is CLIENT.
 */
public final class ClientInit {
    private ClientInit() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(BackupCommands::onRegisterClientCommands);
        NeoForge.EVENT_BUS.addListener(InWorldBackupFlow::onClientTick);
        NeoForge.EVENT_BUS.addListener(RemoveBackupFlow::onClientTick);
        NeoForge.EVENT_BUS.addListener(LoadBackupFlow::onClientTick);
        NeoForge.EVENT_BUS.addListener(BackupListOpenFlow::onClientTick);
        NeoForge.EVENT_BUS.addListener(BackupNameCache::onClientTick);
    }
}
