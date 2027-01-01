package com.backup.client;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * Modal confirmation screen for destructive backup operations. Cancel is the
 * initial focus so an accidental Enter does not confirm a destructive action.
 * Load confirmations also expose an opt-in "back up current save" checkbox.
 */
public final class BackupConfirmScreen extends Screen {
    private static final int BUTTON_HEIGHT = 20;
    private final Component message;
    private final Component confirmLabel;
    private final Consumer<Boolean> onConfirm;
    private final Runnable onCancel;
    private final boolean showBackupOption;
    private boolean backupOptionSelected;
    private Button confirmButton;
    private Button cancelButton;
    private Checkbox backupCheckbox;
    private List<FormattedCharSequence> messageLines = List.of();
    private int messageY;
    private int buttonsY;
    private boolean handled;

    private BackupConfirmScreen(Component title, Component message, Component confirmLabel,
                                boolean showBackupOption, boolean backupOptionDefault,
                                Consumer<Boolean> onConfirm, Runnable onCancel) {
        super(title);
        this.message = message;
        this.confirmLabel = confirmLabel;
        this.onConfirm = onConfirm;
        this.onCancel = onCancel;
        this.showBackupOption = showBackupOption;
        this.backupOptionSelected = showBackupOption && backupOptionDefault;
    }

    public static BackupConfirmScreen latestConfirmation(String requestedName,
                                                         Consumer<Boolean> onConfirm, Runnable onCancel) {
        return new BackupConfirmScreen(
                Component.translatable("backup.confirm.latest.title"),
                Component.translatable("backup.confirm.latest.message", Component.literal(requestedName + ".zip")),
                Component.translatable("backup.confirm.latest.confirm"),
                false, false, onConfirm, onCancel
        );
    }

    public static BackupConfirmScreen removeConfirmation(String fileName,
                                                         Consumer<Boolean> onConfirm, Runnable onCancel) {
        return new BackupConfirmScreen(
                Component.translatable("backup.confirm.remove.title"),
                Component.translatable("backup.confirm.remove.message", Component.literal(fileName)),
                Component.translatable("backup.confirm.remove.confirm"),
                false, false, onConfirm, onCancel
        );
    }

    public static BackupConfirmScreen loadConfirmation(String fileName,
                                                       Consumer<Boolean> onConfirm, Runnable onCancel) {
        return new BackupConfirmScreen(
                Component.translatable("backup.confirm.load.title"),
                Component.translatable("backup.confirm.load.message", Component.literal(fileName)),
                Component.translatable("backup.confirm.load.confirm"),
                true, false, onConfirm, onCancel
        );
    }

    @Override
    protected void init() {
        if (this.showBackupOption) {
            this.backupCheckbox = Checkbox.builder(
                            Component.translatable("backup.confirm.load.backup_current"), this.font)
                    .selected(this.backupOptionSelected)
                    .onValueChange((checkbox, selected) -> this.backupOptionSelected = selected)
                    .maxWidth(this.contentWidth())
                    .build();
            this.addRenderableWidget(this.backupCheckbox);
        }

        this.confirmButton = Button.builder(this.confirmLabel, button -> this.confirm())
                .bounds(0, 0, 100, BUTTON_HEIGHT).build();
        this.cancelButton = Button.builder(CommonComponents.GUI_CANCEL, button -> this.cancel())
                .bounds(0, 0, 100, BUTTON_HEIGHT).build();
        this.addRenderableWidget(this.confirmButton);
        this.addRenderableWidget(this.cancelButton);
        this.applyLayout();
    }

    @Override
    protected void repositionElements() {
        if (this.confirmButton != null && this.cancelButton != null) {
            this.applyLayout();
        }
    }

    private int contentWidth() {
        return Math.min(420, Math.max(160, this.width - 40));
    }

    private void applyLayout() {
        int maxWidth = this.contentWidth();
        this.messageLines = this.font.split(this.message, maxWidth);
        int lineHeight = this.font.lineHeight + 1;
        int messageHeight = this.messageLines.size() * lineHeight;
        int checkboxHeight = this.backupCheckbox != null ? this.backupCheckbox.getHeight() + 8 : 0;
        int contentHeight = messageHeight + checkboxHeight + 16 + BUTTON_HEIGHT;
        int top = Math.max(35, (this.height - contentHeight) / 2);

        this.messageY = top;
        int y = top + messageHeight + 8;
        if (this.backupCheckbox != null) {
            this.backupCheckbox.setX((this.width - this.backupCheckbox.getWidth()) / 2);
            this.backupCheckbox.setY(y);
            y += this.backupCheckbox.getHeight() + 8;
        }
        this.buttonsY = y + 6;

        int buttonWidth = Math.min(150, Math.max(60, (maxWidth - 6) / 2));
        int totalWidth = buttonWidth * 2 + 6;
        int left = (this.width - totalWidth) / 2;
        this.confirmButton.setX(left);
        this.confirmButton.setY(this.buttonsY);
        this.confirmButton.setWidth(buttonWidth);
        this.confirmButton.setHeight(BUTTON_HEIGHT);
        this.cancelButton.setX(left + buttonWidth + 6);
        this.cancelButton.setY(this.buttonsY);
        this.cancelButton.setWidth(buttonWidth);
        this.cancelButton.setHeight(BUTTON_HEIGHT);
    }

    @Override
    protected void setInitialFocus() {
        if (this.cancelButton != null) {
            this.setInitialFocus(this.cancelButton);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);
        graphics.centeredText(this.font, this.title, this.width / 2, 15, -1);
        int lineHeight = this.font.lineHeight + 1;
        for (int i = 0; i < this.messageLines.size(); i++) {
            graphics.centeredText(this.font, this.messageLines.get(i),
                    this.width / 2, this.messageY + i * lineHeight, -1);
        }
    }

    private void confirm() {
        if (this.handled) {
            return;
        }
        this.handled = true;
        boolean backupCurrent = this.backupCheckbox != null
                ? this.backupCheckbox.selected()
                : this.backupOptionSelected;
        this.setControlsActive(false);
        this.onConfirm.accept(backupCurrent);
    }

    private void cancel() {
        if (this.handled) {
            return;
        }
        this.handled = true;
        this.onCancel.run();
    }

    private void setControlsActive(boolean active) {
        if (this.confirmButton != null) {
            this.confirmButton.active = active;
        }
        if (this.cancelButton != null) {
            this.cancelButton.active = active;
        }
        if (this.backupCheckbox != null) {
            this.backupCheckbox.active = active;
        }
    }

    @Override
    public void onClose() {
        this.cancel();
    }
}
