package net.vulkanmod.config;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import net.minecraft.SharedConstants;
import net.vulkanmod.Initializer;
import org.apache.maven.artifact.versioning.ComparableVersion;

import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

public abstract class UpdateChecker {
    private static final AtomicBoolean started = new AtomicBoolean(false);
    private static boolean updateAvailable = false;

    public static void checkForUpdates() {
        if (!started.compareAndSet(false, true)) {
            return;
        }

        CompletableFuture.supplyAsync(() -> {
            try {
                String req = "https://api.modrinth.com/v2/project/vulkanmod/version?include_changelog=false";
                String mcVersion = SharedConstants.getCurrentVersion().getName();
                req += "&game_versions=%s".formatted(mcVersion);

                HttpURLConnection http = (HttpURLConnection) URI.create(req).toURL().openConnection();
                http.setConnectTimeout(2500);
                http.setReadTimeout(2500);

                JsonArray versions;
                try (var reader = new InputStreamReader(http.getInputStream(), StandardCharsets.UTF_8)) {
                    versions = JsonParser.parseReader(reader).getAsJsonArray();
                } finally {
                    http.disconnect();
                }

                if (versions.isEmpty()) {
                    return null;
                }

                String version = String.valueOf(versions.get(0).getAsJsonObject().get("version_number")).replace("\"", "");

                var currentVersion = new ComparableVersion(Initializer.getVersion());
                updateAvailable = currentVersion.compareTo(new ComparableVersion(version)) < 0;

                if (updateAvailable) {
                    Initializer.LOGGER.info("Update available!");
                }
            }
            catch (IOException e) {
                Initializer.LOGGER.info("Error occurred, skipping update check.");
            }
            return null;
        });
    }

    public static boolean isUpdateAvailable() {
        return updateAvailable;
    }
}
