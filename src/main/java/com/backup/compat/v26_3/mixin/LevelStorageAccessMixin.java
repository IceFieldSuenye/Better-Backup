package com.backup.compat.v26_3.mixin;

import com.backup.compat.v26_3.BackupNameOverrides;
import java.io.IOException;
import java.nio.file.Path;
import net.minecraft.util.FileUtil;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Supplies the custom base name registered by the rename screen to the
 * unmodified vanilla ZIP backup routine.
 */
@Mixin(LevelStorageSource.LevelStorageAccess.class)
public abstract class LevelStorageAccessMixin {
    @Redirect(
            method = "makeWorldBackup",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/util/FileUtil;findAvailableName(Ljava/nio/file/Path;Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;"
            )
    )
    private String backup$useCustomName(Path directory, String baseName, String suffix) throws IOException {
        LevelStorageSource.LevelStorageAccess access = (LevelStorageSource.LevelStorageAccess) (Object) this;
        String override = BackupNameOverrides.get(access);
        return FileUtil.findAvailableName(directory, override != null ? override : baseName, suffix);
    }
}
