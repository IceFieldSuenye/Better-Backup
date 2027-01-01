package com.backup.client;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Opens the platform file manager on a backup ZIP. On Windows this selects the
 * file inside its containing folder instead of opening the archive.
 */
public final class BackupFileExplorer {
    private BackupFileExplorer() {
    }

    public static void openAndSelect(Path zipFile) throws IOException {
        String osName = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        ProcessBuilder process;
        if (osName.contains("win")) {
            // Explorer accepts /select, followed by the full file path. Passing
            // the switch and its path as separate arguments keeps paths with
            // spaces intact without going through a command shell.
            process = new ProcessBuilder("explorer.exe", "/select,", zipFile.toString());
        } else if (osName.contains("mac")) {
            process = new ProcessBuilder("open", "-R", zipFile.toString());
        } else {
            Path parent = zipFile.getParent();
            String target = parent != null ? parent.toString() : zipFile.toString();
            process = new ProcessBuilder("xdg-open", target);
        }
        process.start();
    }
}
