package com.backup.compat.v26_3.mixin;

import com.backup.client.BackupChat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.ClickEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Handles the mod's local custom click action before vanilla forwards it to the
 * server as a custom click packet.
 */
@Mixin(Screen.class)
public abstract class ScreenMixin {
    @Inject(
            method = "defaultHandleGameClickEvent(Lnet/minecraft/network/chat/ClickEvent;Lnet/minecraft/client/Minecraft;Lnet/minecraft/client/gui/screens/Screen;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void backup$handleCustomClick(ClickEvent event, Minecraft minecraft, Screen activeScreen,
                                                 CallbackInfo callbackInfo) {
        if (event instanceof ClickEvent.Custom custom && BackupChat.isOpenBackupClick(custom)) {
            BackupChat.handleOpen(custom);
            callbackInfo.cancel();
        }
    }
}
