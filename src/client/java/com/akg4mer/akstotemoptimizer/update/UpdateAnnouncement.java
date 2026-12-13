package com.akg4mer.akstotemoptimizer.update;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.util.Window;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class UpdateAnnouncement {
    private static final System.Logger LOGGER = System.getLogger("akstotemoptimizer/update");
    private static final URI RELEASE_API = URI.create("https://api.github.com/repos/akgamer4354/aks-totem-optimizer/releases/latest");
    private static final String RELEASE_ASSET_PREFIX = "https://github.com/akgamer4354/aks-totem-optimizer/releases/download/";
    private static final String MOD_ID = "akstotemoptimizer";
    private static final String MINECRAFT_DEPENDENCY = "~1.21.11";
    private static final int TEXTURE_WIDTH = 400;
    private static final int TEXTURE_HEIGHT = 160;
    private static final int MAX_DOWNLOAD_BYTES = 64 * 1024 * 1024;
    private static final long FADE_IN_NANOS = Duration.ofMillis(350).toNanos();
    private static final long CARD_VISIBLE_NANOS = Duration.ofSeconds(12).toNanos();
    private static final long FADE_OUT_NANOS = Duration.ofMillis(650).toNanos();
    private static final Pattern VERSION_PATTERN = Pattern.compile("^[vV]?(\\d+)\\.(\\d+)\\.(\\d+)(?:\\+[0-9A-Za-z.-]+)?$");
    private static final Pattern SHA256_PATTERN = Pattern.compile("[0-9a-f]{64}");
    private static final Identifier CARD_TEXTURE = Identifier.of(MOD_ID, "textures/gui/update-announce-card.png");
    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build();
    private static final AtomicBoolean CHECK_STARTED = new AtomicBoolean();
    private static final AtomicBoolean DOWNLOAD_STARTED = new AtomicBoolean();

    private static volatile Release availableRelease;
    private static volatile DownloadState downloadState = DownloadState.NONE;
    private static volatile long announcementStartedAt;

    private UpdateAnnouncement() {
    }

    public static void checkForUpdate() {
        if (!CHECK_STARTED.compareAndSet(false, true)) {
            return;
        }

        String currentVersion = readCurrentVersion();
        VersionNumber parsedCurrentVersion = VersionNumber.parse(currentVersion);
        if (parsedCurrentVersion == null) {
            LOGGER.log(System.Logger.Level.WARNING, "Unable to read the current mod version; update check skipped");
            return;
        }

        HttpRequest request = HttpRequest.newBuilder(RELEASE_API)
            .timeout(Duration.ofSeconds(15))
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "AKsTotemOptimizer")
            .GET()
            .build();

        HTTP_CLIENT.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
            .whenComplete((response, failure) -> {
                if (failure != null) {
                    LOGGER.log(System.Logger.Level.WARNING, "Unable to check for a mod update", failure);
                    return;
                }
                if (response.statusCode() == 404) {
                    return;
                }
                if (response.statusCode() != 200) {
                    LOGGER.log(System.Logger.Level.WARNING, "GitHub update check returned HTTP " + response.statusCode());
                    return;
                }

                try {
                    Release release = parseRelease(response.body(), parsedCurrentVersion);
                    if (release == null) {
                        return;
                    }
                    MinecraftClient.getInstance().execute(() -> {
                        availableRelease = release;
                        downloadState = DownloadState.AVAILABLE;
                        announcementStartedAt = 0L;
                    });
                } catch (RuntimeException exception) {
                    LOGGER.log(System.Logger.Level.WARNING, "Unable to parse the GitHub release metadata", exception);
                }
            });
    }

    public static void render(DrawContext context, RenderTickCounter tickCounter) {
        Release release = availableRelease;
        DownloadState state = downloadState;
        if (release == null || state == DownloadState.NONE || state == DownloadState.STAGED) {
            return;
        }

        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null) {
            return;
        }
        if (announcementStartedAt == 0L) {
            announcementStartedAt = System.nanoTime();
        }

        long elapsed = System.nanoTime() - announcementStartedAt;
        if (elapsed < 0 || (state != DownloadState.DOWNLOADING && elapsed >= CARD_VISIBLE_NANOS + FADE_OUT_NANOS)) {
            return;
        }

        float alpha = Math.min(1.0F, elapsed / (float) FADE_IN_NANOS);
        if (state != DownloadState.DOWNLOADING && elapsed > CARD_VISIBLE_NANOS) {
            alpha *= Math.max(0.0F, (CARD_VISIBLE_NANOS + FADE_OUT_NANOS - elapsed) / (float) FADE_OUT_NANOS);
        }
        if (alpha <= 0.0F) {
            return;
        }

        Window window = client.getWindow();
        CardBounds bounds = cardBounds(window.getScaledWidth(), window.getScaledHeight());
        if (bounds == null) {
            return;
        }

        int color = ((int) (alpha * 255.0F) << 24) | 0x00FFFFFF;
        context.drawTexture(
            RenderPipelines.GUI_TEXTURED,
            CARD_TEXTURE,
            bounds.x,
            bounds.y,
            0.0F,
            0.0F,
            bounds.width,
            bounds.height,
            TEXTURE_WIDTH,
            TEXTURE_HEIGHT,
            TEXTURE_WIDTH,
            TEXTURE_HEIGHT,
            color
        );
    }

    public static boolean handleClick(MinecraftClient client, double mouseX, double mouseY) {
        Release release = availableRelease;
        DownloadState state = downloadState;
        if (release == null || client.currentScreen != null || client.player == null
            || state == DownloadState.NONE || state == DownloadState.STAGED) {
            return false;
        }

        long elapsed = System.nanoTime() - announcementStartedAt;
        if (elapsed < 0 || (state != DownloadState.DOWNLOADING && elapsed >= CARD_VISIBLE_NANOS + FADE_OUT_NANOS)) {
            return false;
        }

        Window window = client.getWindow();
        CardBounds bounds = cardBounds(window.getScaledWidth(), window.getScaledHeight());
        if (bounds == null || !bounds.containsUpdateButton(mouseX, mouseY)) {
            return false;
        }
        if (state == DownloadState.DOWNLOADING || !DOWNLOAD_STARTED.compareAndSet(false, true)) {
            return true;
        }

        downloadState = DownloadState.DOWNLOADING;
        client.player.sendMessage(Text.literal("Downloading and verifying AK's Totem Optimizer update..."), false);
        CompletableFuture.supplyAsync(() -> downloadAndStage(release))
            .whenComplete((path, failure) -> client.execute(() -> {
                if (failure != null) {
                    DOWNLOAD_STARTED.set(false);
                    downloadState = DownloadState.AVAILABLE;
                    LOGGER.log(System.Logger.Level.WARNING, "Update download or verification failed", failure);
                    if (client.player != null) {
                        client.player.sendMessage(Text.literal("The update could not be downloaded or verified. You can try again."), false);
                    }
                    return;
                }

                downloadState = DownloadState.STAGED;
                if (client.player != null) {
                    client.player.sendMessage(Text.literal(
                        "Update verified and staged at " + path.toAbsolutePath()
                            + ". Close Minecraft, replace the old mod JAR with this file, then restart."
                    ), false);
                }
            }));
        return true;
    }

    private static Release parseRelease(String responseBody, VersionNumber currentVersion) {
        JsonElement rootElement = JsonParser.parseString(responseBody);
        if (!rootElement.isJsonObject()) {
            return null;
        }
        JsonObject root = rootElement.getAsJsonObject();
        if (readBoolean(root, "draft") || readBoolean(root, "prerelease")) {
            return null;
        }

        VersionNumber releaseVersion = VersionNumber.parse(readString(root, "tag_name"));
        if (releaseVersion == null || releaseVersion.compareTo(currentVersion) <= 0) {
            return null;
        }

        JsonArray assets = root.getAsJsonArray("assets");
        if (assets == null) {
            return null;
        }

        Release selected = null;
        for (JsonElement assetElement : assets) {
            if (!assetElement.isJsonObject()) {
                continue;
            }
            JsonObject asset = assetElement.getAsJsonObject();
            String name = readString(asset, "name");
            if (!isCompatibleAssetName(name)) {
                continue;
            }

            String downloadUrl = readString(asset, "browser_download_url");
            URI assetUri = safeReleaseAssetUri(downloadUrl);
            JsonElement sizeElement = asset.get("size");
            if (assetUri == null || sizeElement == null || sizeElement.isJsonNull()) {
                continue;
            }
            long size = sizeElement.getAsLong();
            if (size <= 0 || size > MAX_DOWNLOAD_BYTES) {
                continue;
            }

            String digest = readString(asset, "digest");
            String sha256 = null;
            if (digest != null) {
                if (!digest.regionMatches(true, 0, "sha256:", 0, 7)) {
                    continue;
                }
                sha256 = digest.substring(7).toLowerCase(Locale.ROOT);
                if (!SHA256_PATTERN.matcher(sha256).matches()) {
                    continue;
                }
            }

            if (selected != null) {
                return null;
            }
            selected = new Release(releaseVersion.normalized, name, assetUri, size, sha256);
        }
        return selected;
    }

    private static String readCurrentVersion() {
        try (InputStream stream = UpdateAnnouncement.class.getResourceAsStream("/akstotemoptimizer.version")) {
            if (stream == null) {
                return null;
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8).trim();
        } catch (IOException exception) {
            LOGGER.log(System.Logger.Level.WARNING, "Unable to read the packaged mod version", exception);
            return null;
        }
    }

    private static boolean readBoolean(JsonObject object, String name) {
        JsonElement element = object.get(name);
        return element != null && !element.isJsonNull() && element.getAsBoolean();
    }

    private static String readString(JsonObject object, String name) {
        JsonElement element = object.get(name);
        return element == null || element.isJsonNull() ? null : element.getAsString();
    }

    private static boolean isCompatibleAssetName(String name) {
        return name != null
            && name.startsWith("akstotemoptimizer-")
            && name.endsWith("+mc1.21.11-fabric.jar")
            && name.matches("[A-Za-z0-9._+-]+\\.jar");
    }

    private static URI safeReleaseAssetUri(String url) {
        if (url == null || !url.startsWith(RELEASE_ASSET_PREFIX)) {
            return null;
        }
        try {
            URI uri = URI.create(url);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || !"github.com".equalsIgnoreCase(uri.getHost())) {
                return null;
            }
            return uri;
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private static CardBounds cardBounds(int screenWidth, int screenHeight) {
        if (screenWidth <= 0 || screenHeight <= 0) {
            return null;
        }
        double scale = Math.min(0.5, Math.min(screenWidth * 0.40 / TEXTURE_WIDTH, screenHeight * 0.30 / TEXTURE_HEIGHT));
        int width = Math.max(1, (int) Math.round(TEXTURE_WIDTH * scale));
        int height = Math.max(1, (int) Math.round(width * (double) TEXTURE_HEIGHT / TEXTURE_WIDTH));
        return new CardBounds(8, Math.max(0, screenHeight - height - 8), width, height);
    }

    private static Path downloadAndStage(Release release) {
        Path temporaryFile = null;
        try {
            Path stagingDirectory = Path.of(System.getProperty("user.dir"))
                .resolve("akstotemoptimizer-updates")
                .resolve(release.version);
            Files.createDirectories(stagingDirectory);
            temporaryFile = Files.createTempFile(stagingDirectory, "update-", ".part");

            HttpRequest request = HttpRequest.newBuilder(release.assetUri)
                .timeout(Duration.ofMinutes(2))
                .header("Accept", "application/octet-stream")
                .header("User-Agent", "AKsTotemOptimizer")
                .GET()
                .build();
            HttpResponse<Path> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofFile(temporaryFile));
            if (response.statusCode() != 200) {
                throw new IOException("GitHub asset download returned HTTP " + response.statusCode());
            }

            long actualSize = Files.size(temporaryFile);
            if (actualSize != release.size || actualSize <= 0 || actualSize > MAX_DOWNLOAD_BYTES) {
                throw new IOException("Downloaded asset size did not match GitHub release metadata");
            }
            if (release.sha256 != null && !release.sha256.equals(sha256(temporaryFile))) {
                throw new IOException("Downloaded asset SHA-256 did not match GitHub release metadata");
            }
            validateModJar(temporaryFile, release);

            Path stagedFile = stagingDirectory.resolve(release.assetName);
            try {
                Files.move(temporaryFile, stagedFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporaryFile, stagedFile, StandardCopyOption.REPLACE_EXISTING);
            }
            return stagedFile;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new CompletionException(exception);
        } catch (IOException | RuntimeException exception) {
            throw new CompletionException(exception);
        } finally {
            if (temporaryFile != null) {
                try {
                    Files.deleteIfExists(temporaryFile);
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static String sha256(Path file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream stream = Files.newInputStream(file)) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = stream.read(buffer)) != -1) {
                    digest.update(buffer, 0, count);
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private static void validateModJar(Path jarPath, Release release) throws IOException {
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            JarEntry metadataEntry = jar.getJarEntry("fabric.mod.json");
            if (metadataEntry == null || metadataEntry.getSize() > 1024 * 1024) {
                throw new IOException("Downloaded JAR has no valid Fabric mod metadata");
            }

            JsonObject metadata;
            try (InputStreamReader reader = new InputStreamReader(jar.getInputStream(metadataEntry), StandardCharsets.UTF_8)) {
                JsonElement element = JsonParser.parseReader(reader);
                if (!element.isJsonObject()) {
                    throw new IOException("Downloaded JAR has invalid Fabric mod metadata");
                }
                metadata = element.getAsJsonObject();
            } catch (RuntimeException exception) {
                throw new IOException("Downloaded JAR has invalid Fabric mod metadata", exception);
            }

            VersionNumber jarVersion = VersionNumber.parse(readString(metadata, "version"));
            JsonObject dependencies = metadata.getAsJsonObject("depends");
            if (!MOD_ID.equals(readString(metadata, "id"))
                || jarVersion == null
                || !release.version.equals(jarVersion.normalized)
                || dependencies == null
                || !MINECRAFT_DEPENDENCY.equals(readString(dependencies, "minecraft"))) {
                throw new IOException("Downloaded JAR does not match this mod, release version, or Minecraft version");
            }
        }
    }

    private enum DownloadState {
        NONE,
        AVAILABLE,
        DOWNLOADING,
        STAGED
    }

    private record Release(String version, String assetName, URI assetUri, long size, String sha256) {
    }

    private record CardBounds(int x, int y, int width, int height) {
        private boolean containsUpdateButton(double mouseX, double mouseY) {
            double imageX = (mouseX - x) * TEXTURE_WIDTH / width;
            double imageY = (mouseY - y) * TEXTURE_HEIGHT / height;
            return imageX >= 20.0 && imageX <= 193.0 && imageY >= 99.0 && imageY <= 152.0;
        }
    }

    private record VersionNumber(int major, int minor, int patch, String normalized) implements Comparable<VersionNumber> {
        private static VersionNumber parse(String version) {
            if (version == null) {
                return null;
            }
            Matcher matcher = VERSION_PATTERN.matcher(version.trim());
            if (!matcher.matches()) {
                return null;
            }
            try {
                return new VersionNumber(
                    Integer.parseInt(matcher.group(1)),
                    Integer.parseInt(matcher.group(2)),
                    Integer.parseInt(matcher.group(3)),
                    matcher.group(1) + "." + matcher.group(2) + "." + matcher.group(3)
                );
            } catch (NumberFormatException exception) {
                return null;
            }
        }

        @Override
        public int compareTo(VersionNumber other) {
            int comparison = Integer.compare(major, other.major);
            if (comparison != 0) {
                return comparison;
            }
            comparison = Integer.compare(minor, other.minor);
            return comparison != 0 ? comparison : Integer.compare(patch, other.patch);
        }
    }
}