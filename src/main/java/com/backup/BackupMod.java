package com.backup;

import com.backup.client.ClientInit;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;

@Mod(BackupMod.MOD_ID)
public final class BackupMod {
    public static final String MOD_ID = "backup";

    public BackupMod(IEventBus modBus, ModContainer container) {
        if (FMLEnvironment.getDist() == Dist.CLIENT) {
            ClientInit.init();
        }
    }
}
