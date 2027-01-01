package com.backup.client;

import com.backup.backup.BackupNames;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * Shared full-screen name input screen. The edit-world flow uses it with the
 * "重命名备份" title, while the in-game /backup command uses "创建备份".
 */
public abstract class BackupNameScreen extends Screen {
    private static final int INPUT_MAX_WIDTH = 300;
    private static final int INPUT_HEIGHT = 20;
    private static final int BUTTON_HEIGHT = 20;
    private static final int LABEL_COLOR = -1;
    private static final int HELP_COLOR = 0xFF909090;
    private static final int HINT_COLOR = -2039584;

    private final String defaultBase;
    private final Component help;
    private final Component hintText;
    private final String initialName;
    private final Component confirmLabel;

    private boolean initialNameApplied;
    private EditBox nameEdit;
    private Button confirmButton;
    private Button cancelButton;
    private List<FormattedCharSequence> helpLines = List.of();
    private int inputX;
    private int inputY;
    private int inputWidth;
    private int labelY;
    private int helpY;
    private int buttonsY;
    private int buttonWidth;
    private boolean closed;

    protected BackupNameScreen(Component title, String defaultBase, Component help) {
        this(title, defaultBase, help, "", Component.translatable("backup.name.confirm"));
    }

    /**
     * @param initialName    text placed in the name field when it is first built
     * @param confirmLabel   label of the confirm button; the backup list rename
     *                       screen uses "Rename" instead of "Create Backup"
     */
    protected BackupNameScreen(Component title, String defaultBase, Component help,
                               String initialName, Component confirmLabel) {
        super(title);
        this.defaultBase = defaultBase;
        this.help = help;
        this.hintText = Component.literal(defaultBase + ".zip").withStyle(EditBox.DEFAULT_HINT_STYLE);
        this.initialName = initialName == null ? "" : initialName;
        this.confirmLabel = confirmLabel;
    }

    @Override
    protected void init() {
        this.nameEdit = new EditBox(this.font, 0, 0, 200, INPUT_HEIGHT, Component.translatable("backup.name.label"));
        this.nameEdit.setMaxLength(255);
        this.nameEdit.setHint(this.hintText);
        if (!this.initialNameApplied) {
            this.initialNameApplied = true;
            if (!this.initialName.isEmpty()) {
                this.nameEdit.setValue(this.initialName);
                this.nameEdit.setCursorPosition(this.initialName.length());
                this.nameEdit.setHighlightPos(this.initialName.length());
            }
        }
        this.addRenderableWidget(this.nameEdit);

        this.confirmButton = Button.builder(this.confirmLabel, button -> this.submit())
                .bounds(0, 0, 100, BUTTON_HEIGHT).build();
        this.cancelButton = Button.builder(CommonComponents.GUI_CANCEL, button -> this.onClose())
                .bounds(0, 0, 100, BUTTON_HEIGHT).build();
        this.addRenderableWidget(this.confirmButton);
        this.addRenderableWidget(this.cancelButton);

        this.refreshLayout();
    }

    @Override
    protected void repositionElements() {
        if (this.nameEdit != null && this.confirmButton != null && this.cancelButton != null) {
            this.refreshLayout();
        }
    }

    private void refreshLayout() {
        int available = Math.max(120, this.width - 40);
        this.inputWidth = Math.min(INPUT_MAX_WIDTH, available);
        this.inputX = (this.width - this.inputWidth) / 2;
        this.helpLines = this.font.split(this.help, this.inputWidth);

        int lineHeight = this.font.lineHeight;
        int helpLineHeight = lineHeight + 1;
        int helpHeight = this.helpLines.size() * helpLineHeight;
        int contentHeight = lineHeight + 4 + INPUT_HEIGHT + 4 + helpHeight + 10 + BUTTON_HEIGHT;
        int top = Math.max(30, (this.height - contentHeight) / 2);

        this.labelY = top;
        this.inputY = this.labelY + lineHeight + 4;
        this.helpY = this.inputY + INPUT_HEIGHT + 4;
        this.buttonsY = this.helpY + helpHeight + 10;
        this.buttonWidth = (this.inputWidth - 4) / 2;

        this.nameEdit.setX(this.inputX);
        this.nameEdit.setY(this.inputY);
        this.nameEdit.setWidth(this.inputWidth);
        this.nameEdit.setHeight(INPUT_HEIGHT);
        this.confirmButton.setX(this.inputX);
        this.confirmButton.setY(this.buttonsY);
        this.confirmButton.setWidth(this.buttonWidth);
        this.confirmButton.setHeight(BUTTON_HEIGHT);
        this.cancelButton.setX(this.inputX + this.inputWidth - this.buttonWidth);
        this.cancelButton.setY(this.buttonsY);
        this.cancelButton.setWidth(this.buttonWidth);
        this.cancelButton.setHeight(BUTTON_HEIGHT);
    }

    @Override
    protected void setInitialFocus() {
        if (this.nameEdit != null) {
            this.setInitialFocus(this.nameEdit);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);
        graphics.centeredText(this.font, this.title, this.width / 2, 15, LABEL_COLOR);
        graphics.text(this.font, Component.translatable("backup.name.label"), this.inputX, this.labelY, LABEL_COLOR);

        int lineHeight = this.font.lineHeight + 1;
        for (int i = 0; i < this.helpLines.size(); i++) {
            graphics.text(this.font, this.helpLines.get(i), this.inputX, this.helpY + i * lineHeight, HELP_COLOR);
        }

        // EditBox only renders its hint while unfocused. Since we focus the input
        // immediately, draw the same ghost text ourselves in that state.
        if (this.nameEdit != null && this.nameEdit.isFocused() && this.nameEdit.getValue().isEmpty()) {
            int x = this.nameEdit.getX() + 4;
            int y = this.nameEdit.getY() + (this.nameEdit.getHeight() - 8) / 2;
            graphics.text(this.font, this.hintText, x, y, HINT_COLOR);
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (this.nameEdit != null && this.nameEdit.isFocused() && event.isConfirmation()) {
            this.submit();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        if (this.closed) {
            return;
        }
        this.closed = true;
        this.onCancel();
    }

    private void submit() {
        if (this.closed) {
            return;
        }
        this.closed = true;
        String baseName = BackupNames.resolveName(this.nameEdit.getValue(), this.defaultBase);
        this.onConfirm(baseName);
    }

    protected abstract void onConfirm(String baseName);

    protected abstract void onCancel();
}
