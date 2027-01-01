package com.backup.client;

import com.backup.backup.BackupRepository;
import com.mojang.blaze3d.Blaze3D;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.FaviconTexture;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FileUtil;
import net.minecraft.util.Util;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Per-world backup management screen. It is reached both from the edit-world
 * screen (in the title screen) and from the in-game /backup list and
 * /backup load commands. It supports loading a backup (which replaces the
 * current save and re-enters the world), deleting one, and renaming one.
 * Destructive actions require confirmation.
 */
public final class BackupListScreen extends Screen {
    private static final Logger LOGGER = LoggerFactory.getLogger("backup");
    private static final int ROW_HEIGHT = 38;
    private static final int ICON_SIZE = 32;
    private static final int ICON_GAP = 6;
    private static final int FOOTER_BUTTON_HEIGHT = 20;
    private static final int GAP = 6;
    private static final int MIN_ACTION_BUTTON_WIDTH = 40;
    private static final int MAX_ACTION_BUTTON_WIDTH = 56;
    private static final DateTimeFormatter LIST_TIME_FORMATTER = DateTimeFormatter
            .ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT)
            .withZone(ZoneId.systemDefault());
    private static final Identifier MISSING_ICON =
            Identifier.withDefaultNamespace("textures/misc/unknown_server.png");

    private enum State {
        LOADING,
        LOADED,
        ERROR
    }

    /** Non-null only when entered from the edit-world screen. */
    private final LevelStorageSource.LevelStorageAccess access;
    /** Non-null only when entered from an in-game command. */
    private final LocalBackupContext gameContext;
    private final Screen parent;
    private final String levelId;
    private final Path backupDirectory;

    private State state = State.LOADING;
    private boolean loadStarted;
    private boolean disposed;
    private List<BackupRepository.BackupEntry> entries = List.of();
    private String errorMessage;
    private int page;
    private int rowsPerPage;
    private int rowStartY;
    private int pageIndicatorY;
    private int footerButtonY;
    private int contentLeft;
    private int contentWidth;
    private int actionButtonWidth;
    private Button previousButton;
    private Button nextButton;
    private Button openFolderButton;
    private Button backButton;

    private final Map<Path, FaviconTexture> icons = new HashMap<>();
    private final Set<Path> iconRequests = new HashSet<>();
    private final Set<Path> iconFailures = new HashSet<>();

    public BackupListScreen(LevelStorageSource.LevelStorageAccess access, Screen parent) {
        this(access, parent, 0);
    }

    public BackupListScreen(LevelStorageSource.LevelStorageAccess access, Screen parent, int initialPage) {
        super(Component.translatable("backup.backup_list.title"));
        this.access = access;
        this.gameContext = null;
        this.parent = parent;
        this.levelId = access.getLevelId();
        this.backupDirectory = Minecraft.getInstance().getLevelSource().getBackupPath()
                .toAbsolutePath().normalize();
        this.page = Math.max(0, initialPage);
    }

    public BackupListScreen(LocalBackupContext context) {
        this(context, 0);
    }

    public BackupListScreen(LocalBackupContext context, int initialPage) {
        super(Component.translatable("backup.backup_list.title"));
        this.access = null;
        this.gameContext = context;
        this.parent = null;
        this.levelId = context.levelId();
        this.backupDirectory = context.backupDirectory().toAbsolutePath().normalize();
        this.page = Math.max(0, initialPage);
    }

    @Override
    protected void init() {
        boolean startLoad = !this.loadStarted;
        if (startLoad) {
            this.loadStarted = true;
            this.state = State.LOADING;
        }

        this.refreshLayout();
        this.addFooterButtons();
        if (this.state == State.LOADED) {
            this.clampPage();
            this.updatePagingButtons();
            this.addRowButtons();
        } else {
            this.previousButton.active = false;
            this.nextButton.active = false;
        }

        if (startLoad) {
            this.loadEntries();
        }
        this.requestVisibleIcons();
    }

    private void refreshLayout() {
        this.contentWidth = Math.min(500, Math.max(200, this.width - 40));
        this.contentLeft = (this.width - this.contentWidth) / 2;
        this.actionButtonWidth = Math.max(MIN_ACTION_BUTTON_WIDTH,
                Math.min(MAX_ACTION_BUTTON_WIDTH, (this.contentWidth - 160) / 3));
        this.rowStartY = 50;
        this.footerButtonY = this.height - 28;
        this.pageIndicatorY = this.footerButtonY - 18;
        int rowsBottom = this.pageIndicatorY - 8;
        this.rowsPerPage = Math.max(1, (rowsBottom - this.rowStartY) / ROW_HEIGHT);
    }

    private void addFooterButtons() {
        int buttonWidth = (this.contentWidth - GAP * 3) / 4;
        this.previousButton = Button.builder(Component.translatable("backup.backup_list.prev"),
                        button -> this.changePage(-1))
                .bounds(this.contentLeft, this.footerButtonY, buttonWidth, FOOTER_BUTTON_HEIGHT).build();
        this.nextButton = Button.builder(Component.translatable("backup.backup_list.next"),
                        button -> this.changePage(1))
                .bounds(this.contentLeft + buttonWidth + GAP, this.footerButtonY,
                        buttonWidth, FOOTER_BUTTON_HEIGHT).build();
        this.openFolderButton = Button.builder(Component.translatable("backup.backup_list.open_folder"),
                        button -> this.openBackupFolder())
                .bounds(this.contentLeft + (buttonWidth + GAP) * 2, this.footerButtonY,
                        buttonWidth, FOOTER_BUTTON_HEIGHT).build();
        this.backButton = Button.builder(Component.translatable("backup.backup_list.back"),
                        button -> this.onClose())
                .bounds(this.contentLeft + (buttonWidth + GAP) * 3, this.footerButtonY,
                        buttonWidth, FOOTER_BUTTON_HEIGHT).build();
        this.addRenderableWidget(this.previousButton);
        this.addRenderableWidget(this.nextButton);
        this.addRenderableWidget(this.openFolderButton);
        this.addRenderableWidget(this.backButton);
    }

    private int actionsLeft() {
        return this.contentLeft + this.contentWidth
                - this.actionButtonWidth * 3 - GAP * 2;
    }

    private int textLeft() {
        return this.contentLeft + ICON_SIZE + ICON_GAP;
    }

    private int maxTextWidth() {
        return Math.max(0, this.actionsLeft() - this.textLeft() - 6);
    }

    private void addRowButtons() {
        int pageStart = this.page * this.rowsPerPage;
        int shown = Math.min(this.rowsPerPage, Math.max(0, this.entries.size() - pageStart));
        int actionX3 = this.contentLeft + this.contentWidth - this.actionButtonWidth;
        int actionX2 = actionX3 - GAP - this.actionButtonWidth;
        int actionX1 = actionX2 - GAP - this.actionButtonWidth;
        int buttonY = (ROW_HEIGHT - FOOTER_BUTTON_HEIGHT) / 2;
        for (int i = 0; i < shown; i++) {
            BackupRepository.BackupEntry entry = this.entries.get(pageStart + i);
            int rowTop = this.rowStartY + i * ROW_HEIGHT;
            Button loadButton = Button.builder(Component.translatable("backup.backup_list.load"),
                            button -> this.requestLoad(entry))
                    .bounds(actionX1, rowTop + buttonY,
                            this.actionButtonWidth, FOOTER_BUTTON_HEIGHT).build();
            Button renameButton = Button.builder(Component.translatable("backup.backup_list.rename"),
                            button -> this.requestRename(entry))
                    .bounds(actionX2, rowTop + buttonY,
                            this.actionButtonWidth, FOOTER_BUTTON_HEIGHT).build();
            Button deleteButton = Button.builder(Component.translatable("backup.backup_list.delete"),
                            button -> this.requestDelete(entry))
                    .bounds(actionX3, rowTop + buttonY,
                            this.actionButtonWidth, FOOTER_BUTTON_HEIGHT).build();
            this.addRenderableWidget(loadButton);
            this.addRenderableWidget(renameButton);
            this.addRenderableWidget(deleteButton);
        }
    }

    private void loadEntries() {
        Util.backgroundExecutor().execute(() -> {
            try {
                List<BackupRepository.BackupEntry> loaded = BackupRepository.listCurrentWorld(
                        this.backupDirectory, this.levelId);
                this.minecraft.execute(() -> this.finishLoading(loaded, null));
            } catch (Throwable throwable) {
                LOGGER.error("Could not list backups for {}", this.levelId, throwable);
                this.minecraft.execute(() -> this.finishLoading(null, throwable));
            }
        });
    }

    private void finishLoading(List<BackupRepository.BackupEntry> loaded, Throwable throwable) {
        if (this.minecraft.gui.screen() != this) {
            return;
        }
        if (throwable != null) {
            this.state = State.ERROR;
            this.errorMessage = LocalBackupContext.errorMessage(throwable);
            this.entries = List.of();
        } else {
            this.state = State.LOADED;
            this.entries = loaded;
            this.errorMessage = null;
        }
        this.rebuildWidgets();
    }

    private void clampPage() {
        this.page = Math.max(0, Math.min(this.page, this.pageCount() - 1));
    }

    private void updatePagingButtons() {
        int pageCount = this.pageCount();
        this.previousButton.active = this.page > 0;
        this.nextButton.active = this.page < pageCount - 1;
    }

    private int pageCount() {
        return Math.max(1, (this.entries.size() + this.rowsPerPage - 1) / this.rowsPerPage);
    }

    private void changePage(int delta) {
        if (this.state != State.LOADED) {
            return;
        }
        int target = this.page + delta;
        if (target < 0 || target >= this.pageCount()) {
            return;
        }
        this.page = target;
        this.rebuildWidgets();
    }

    private void requestLoad(BackupRepository.BackupEntry entry) {
        this.minecraft.gui.setScreen(BackupConfirmScreen.loadConfirmation(
                entry.fileName(),
                backupCurrent -> this.confirmLoad(entry, backupCurrent),
                () -> this.openListPage(this.page)
        ));
    }

    private void confirmLoad(BackupRepository.BackupEntry entry, boolean backupCurrent) {
        if (this.gameContext != null) {
            boolean started = WorldRestoreFlow.startFromGame(this.gameContext, entry.path(), backupCurrent);
            if (!started) {
                this.minecraft.gui.setScreen(null);
                SystemToast.add(
                        this.minecraft.gui.toastManager(),
                        SystemToast.SystemToastId.WORLD_BACKUP,
                        Component.translatable("backup.restore.failed.title"),
                        Component.translatable("backup.restore.start_failed")
                );
            }
            return;
        }

        boolean started = WorldRestoreFlow.startFromMenu(this.access, entry.path(), backupCurrent);
        if (!started) {
            this.minecraft.gui.setScreen(new TitleScreen());
            SystemToast.add(
                    this.minecraft.gui.toastManager(),
                    SystemToast.SystemToastId.WORLD_BACKUP,
                    Component.translatable("backup.restore.failed.title"),
                    Component.translatable("backup.restore.start_failed")
            );
        }
    }

    private void requestDelete(BackupRepository.BackupEntry entry) {
        this.minecraft.gui.setScreen(BackupConfirmScreen.removeConfirmation(
                entry.fileName(),
                ignored -> this.confirmDelete(entry),
                () -> this.openListPage(this.page)
        ));
    }

    private void confirmDelete(BackupRepository.BackupEntry entry) {
        Util.backgroundExecutor().execute(() -> {
            Throwable failure = null;
            try {
                Files.delete(entry.path());
            } catch (Throwable throwable) {
                failure = throwable;
                LOGGER.error("Could not delete backup {}", entry.path(), throwable);
            }
            Throwable finalFailure = failure;
            this.minecraft.execute(() -> {
                this.openListPage(this.page);
                if (finalFailure == null) {
                    BackupNameCache.refreshNow();
                    SystemToast.add(
                            this.minecraft.gui.toastManager(),
                            SystemToast.SystemToastId.WORLD_BACKUP,
                            Component.translatable("backup.backup_list.deleted.title"),
                            Component.literal(entry.fileName())
                    );
                } else {
                    SystemToast.add(
                            this.minecraft.gui.toastManager(),
                            SystemToast.SystemToastId.WORLD_BACKUP,
                            Component.translatable("backup.backup_list.delete_failed.title"),
                            Component.literal(LocalBackupContext.errorMessage(finalFailure))
                    );
                }
            });
        });
    }

    private void requestRename(BackupRepository.BackupEntry entry) {
        this.minecraft.gui.setScreen(new RenameStoredBackupScreen(
                entry,
                this::finishRename,
                () -> this.openListPage(this.page)
        ));
    }

    private void finishRename(RenameStoredBackupScreen.Result result) {
        this.openListPage(this.page);
        if (result.error() != null) {
            SystemToast.add(
                    this.minecraft.gui.toastManager(),
                    SystemToast.SystemToastId.WORLD_BACKUP,
                    Component.translatable("backup.backup_list.rename_failed.title"),
                    result.error()
            );
        } else if (result.renamed()) {
            BackupNameCache.refreshNow();
            SystemToast.add(
                    this.minecraft.gui.toastManager(),
                    SystemToast.SystemToastId.WORLD_BACKUP,
                    Component.translatable("backup.backup_list.renamed.title"),
                    Component.literal(result.fileName() == null ? "" : result.fileName())
            );
        }
    }

    /**
     * Shows a fresh list instance (the previous one is discarded) and keeps
     * the current page. Entering a new list screen also re-scans backups so
     * files changed by an external program are picked up again.
     */
    private void openListPage(int requestedPage) {
        if (this.gameContext != null && !this.gameContext.isStillCurrent()) {
            this.minecraft.gui.setScreen(null);
            return;
        }
        BackupListScreen next = this.gameContext != null
                ? new BackupListScreen(this.gameContext, requestedPage)
                : new BackupListScreen(this.access, this.parent, requestedPage);
        this.minecraft.gui.setScreen(next);
    }

    private void openBackupFolder() {
        try {
            FileUtil.createDirectoriesSafe(this.backupDirectory);
            Blaze3D.openPath(this.backupDirectory);
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not open backup folder {}", this.backupDirectory, e);
            SystemToast.add(
                    this.minecraft.gui.toastManager(),
                    SystemToast.SystemToastId.WORLD_BACKUP,
                    Component.translatable("backup.backup_list.open_failed.title"),
                    Component.translatable("backup.backup_list.open_failed",
                            Component.literal(LocalBackupContext.errorMessage(e)))
            );
        }
    }

    @Override
    public void removed() {
        super.removed();
        this.disposed = true;
        this.iconRequests.clear();
        this.iconFailures.clear();
        for (FaviconTexture icon : this.icons.values()) {
            try {
                icon.close();
            } catch (RuntimeException exception) {
                LOGGER.debug("Could not release a backup list icon texture", exception);
            }
        }
        this.icons.clear();
    }

    /**
     * Opened from an in-game command while a world is running, the list must
     * hold the singleplayer world just like the name and confirmation screens.
     */
    @Override
    public boolean isPauseScreen() {
        return true;
    }

    @Override
    public void onClose() {
        this.minecraft.gui.setScreen(this.parent);
    }

    private void requestVisibleIcons() {
        if (this.state != State.LOADED || this.disposed) {
            return;
        }
        int pageStart = this.page * this.rowsPerPage;
        int shown = Math.min(this.rowsPerPage, Math.max(0, this.entries.size() - pageStart));
        for (int i = 0; i < shown; i++) {
            this.requestIcon(this.entries.get(pageStart + i).path());
        }
    }

    private void requestIcon(Path backupFile) {
        if (this.icons.containsKey(backupFile)
                || this.iconRequests.contains(backupFile)
                || this.iconFailures.contains(backupFile)) {
            return;
        }
        this.iconRequests.add(backupFile);
        String iconWorldId = "backup icon " + backupFile.toAbsolutePath().normalize();
        Util.backgroundExecutor().execute(() -> {
            NativeImage image = null;
            try {
                image = BackupIcons.read(backupFile, this.levelId);
            } catch (Throwable throwable) {
                LOGGER.debug("Could not read the world icon from {}", backupFile, throwable);
            }
            NativeImage loaded = image;
            this.minecraft.execute(() -> this.finishIcon(backupFile, iconWorldId, loaded));
        });
    }

    private void finishIcon(Path backupFile, String iconWorldId, NativeImage image) {
        this.iconRequests.remove(backupFile);
        if (this.disposed || this.minecraft.gui.screen() != this) {
            if (image != null) {
                image.close();
            }
            return;
        }
        if (image == null) {
            this.iconFailures.add(backupFile);
            return;
        }
        if (this.icons.containsKey(backupFile)) {
            image.close();
            return;
        }

        FaviconTexture icon = FaviconTexture.forWorld(this.minecraft.getTextureManager(), iconWorldId);
        try {
            icon.upload(image);
            this.icons.put(backupFile, icon);
        } catch (Throwable throwable) {
            image.close();
            icon.close();
            this.iconFailures.add(backupFile);
            LOGGER.debug("Could not upload the world icon from {}", backupFile, throwable);
        }
    }

    private Identifier iconLocation(Path backupFile) {
        FaviconTexture icon = this.icons.get(backupFile);
        return icon == null ? MISSING_ICON : icon.textureLocation();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);

        graphics.centeredText(this.font, this.title, this.width / 2, 15, -1);
        graphics.centeredText(this.font,
                Component.translatable("backup.backup_list.world", Component.literal(this.levelId)),
                this.width / 2, 30, 0xFFAAAAAA);

        if (this.state == State.LOADING) {
            graphics.centeredText(this.font, Component.translatable("backup.backup_list.loading"),
                    this.width / 2, this.rowStartY + 20, 0xFFAAAAAA);
            return;
        }

        if (this.state == State.ERROR) {
            List<net.minecraft.util.FormattedCharSequence> lines = this.font.split(
                    Component.translatable("backup.backup_list.error", Component.literal(
                            this.errorMessage == null ? "" : this.errorMessage)),
                    this.contentWidth);
            for (int i = 0; i < lines.size(); i++) {
                graphics.centeredText(this.font, lines.get(i),
                        this.width / 2, this.rowStartY + 10 + i * (this.font.lineHeight + 1), 0xFFFF5555);
            }
            return;
        }

        int pageCount = this.pageCount();
        if (this.entries.isEmpty()) {
            graphics.centeredText(this.font, Component.translatable("backup.backup_list.empty"),
                    this.width / 2, this.rowStartY + 20, 0xFFAAAAAA);
            return;
        }

        graphics.centeredText(this.font,
                Component.translatable("backup.backup_list.page", this.page + 1, pageCount),
                this.width / 2, this.pageIndicatorY, 0xFFAAAAAA);

        int pageStart = this.page * this.rowsPerPage;
        int shown = Math.min(this.rowsPerPage, Math.max(0, this.entries.size() - pageStart));
        int textLeft = this.textLeft();
        int textWidth = this.maxTextWidth();
        int iconY = (ROW_HEIGHT - ICON_SIZE) / 2;
        int nameY = 6;
        int infoY = nameY + this.font.lineHeight + 2;
        for (int i = 0; i < shown; i++) {
            BackupRepository.BackupEntry entry = this.entries.get(pageStart + i);
            int rowTop = this.rowStartY + i * ROW_HEIGHT;

            graphics.blit(RenderPipelines.GUI_TEXTURED, this.iconLocation(entry.path()),
                    this.contentLeft, rowTop + iconY,
                    0.0F, 0.0F, ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE);
            graphics.text(this.font, this.truncate(entry.fileName(), textWidth),
                    textLeft, rowTop + nameY, -1);

            String fullInfo = String.format(Locale.ROOT, "%.1f", entry.size() / 1048576.0)
                    + " MB  "
                    + LIST_TIME_FORMATTER.format(Instant.ofEpochMilli(entry.modifiedMillis()));
            Component latest = Component.literal("  [").withStyle(ChatFormatting.GREEN)
                    .append(Component.translatable("backup.backup_list.latest")
                            .withStyle(ChatFormatting.GREEN))
                    .append(Component.literal("]").withStyle(ChatFormatting.GREEN));
            int latestWidth = this.font.width(latest);
            boolean showLatest = pageStart + i == 0 && latestWidth <= textWidth;
            String info = this.truncate(fullInfo,
                    showLatest ? textWidth - latestWidth : textWidth);
            graphics.text(this.font, info, textLeft, rowTop + infoY, 0xFFAAAAAA);
            if (showLatest) {
                graphics.text(this.font, latest,
                        textLeft + this.font.width(info), rowTop + infoY, -1);
            }
        }
    }

    private String truncate(String text, int maxWidth) {
        if (maxWidth <= 0) {
            return "";
        }
        if (this.font.width(text) <= maxWidth) {
            return text;
        }
        String suffix = "...";
        if (maxWidth <= this.font.width(suffix)) {
            return this.font.plainSubstrByWidth(text, maxWidth);
        }
        int available = maxWidth - this.font.width(suffix);
        return this.font.plainSubstrByWidth(text, available) + suffix;
    }
}
