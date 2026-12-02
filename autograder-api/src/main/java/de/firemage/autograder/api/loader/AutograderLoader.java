package de.firemage.autograder.api.loader;

import de.firemage.autograder.api.AbstractLinter;
import de.firemage.autograder.api.AbstractProblemType;
import de.firemage.autograder.api.AbstractTempLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public class AutograderLoader {
    private static final String AUTOGRADER_DOWNLOAD_URL = "https://github.com/kit-sdq/autograder/releases/download/%s/autograder-cmd.jar";
    private static final String AUTOGRADER_RELEASE_PATH = "https://github.com/kit-sdq/autograder/releases/latest";
    private static final String RELEASE_TAG_PATH = "/kit-sdq/autograder/releases/tag/";

    private static final HttpClient CLIENT = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build();

    private static final Logger LOG = LoggerFactory.getLogger(AutograderLoader.class);

    private static URLClassLoader autograderClassLoader = null;
    private static String currentTag = null;

    public static void loadFromFile(Path autograderPath) throws IOException {
        loadAutograderIntoProcess(autograderPath);
    }

    public static void loadFromGithubWithExtraChecks() throws IOException {
        requireUnloaded();
        String tag = getAutograderVersionTag();
        Path jar = downloadAutograderRelease(tag);
        try {
            loadAutograderIntoProcess(jar);
        } catch (IOException | RuntimeException exception) {
            deleteFailedDownload(jar, exception);
            throw exception;
        }
        currentTag = tag;
    }

    public static boolean isCurrentVersionLoaded() throws IOException {
        if (currentTag == null) {
            return true;
        }

        return getAutograderVersionTag().equals(currentTag);
    }

    public static boolean isAutograderLoaded() {
        return autograderClassLoader != null;
    }

    public static AbstractLinter instantiateLinter(AbstractLinter.Builder builder) {
        return new ImplementationBinder<>(AbstractLinter.class)
                .param(AbstractLinter.Builder.class, builder)
                .classLoader(autograderClassLoader)
                .instantiate();
    }

    public static AbstractTempLocation instantiateTempLocation(Path path) {
        return new ImplementationBinder<>(AbstractTempLocation.class)
                .param(Path.class, path)
                .classLoader(autograderClassLoader)
                .instantiate();
    }

    public static AbstractTempLocation instantiateTempLocation() {
        return new ImplementationBinder<>(AbstractTempLocation.class)
                .classLoader(autograderClassLoader)
                .instantiate();
    }

    public static AbstractProblemType convertProblemType(String problemType) {
        return new ImplementationBinder<>(AbstractProblemType.class)
                .param(String.class, problemType)
                .classLoader(autograderClassLoader)
                .callStatic("fromString", AbstractProblemType.class);
    }

    private static String getAutograderVersionTag() throws IOException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(AUTOGRADER_RELEASE_PATH)).build();
        HttpResponse<Void> response;
        try {
            response = CLIENT.send(request, HttpResponse.BodyHandlers.discarding());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while resolving latest autograder version", exception);
        }
        if (response.statusCode() != 200) {
            throw new IOException("Failed to resolve latest autograder version, got status code %d".formatted(response.statusCode()));
        }

        String path = response.uri().getPath();
        if (!path.startsWith(RELEASE_TAG_PATH) || path.length() == RELEASE_TAG_PATH.length()) {
            throw new IOException("Expected a release tag URL, got " + response.uri());
        }
        return path.substring(RELEASE_TAG_PATH.length());
    }

    private static Path downloadAutograderRelease(String tag) throws IOException {
        String encodedTag = URLEncoder.encode(tag, StandardCharsets.UTF_8).replace("+", "%20");
        HttpRequest request = HttpRequest.newBuilder(URI.create(AUTOGRADER_DOWNLOAD_URL.formatted(encodedTag))).build();
        Path targetPath = Files.createTempFile("autograder_", ".jar");
        LOG.info("Downloading autograder JAR with version/tag {} to {}", tag, targetPath.toAbsolutePath());

        try {
            var response = CLIENT.send(request, HttpResponse.BodyHandlers.ofFile(targetPath));
            if (response.statusCode() != 200) {
                throw new IOException("Failed to download autograder, got status code %d".formatted(response.statusCode()));
            }
            return targetPath;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            var failure = new IOException("Interrupted while downloading autograder", exception);
            deleteFailedDownload(targetPath, failure);
            throw failure;
        } catch (IOException | RuntimeException exception) {
            deleteFailedDownload(targetPath, exception);
            throw exception;
        }
    }

    private static void deleteFailedDownload(Path targetPath, Exception failure) {
        try {
            Files.deleteIfExists(targetPath);
        } catch (IOException | SecurityException exception) {
            failure.addSuppressed(exception);
        }
    }

    private static void requireUnloaded() {
        if (autograderClassLoader != null) {
            throw new IllegalStateException("Autograder already loaded. Restart the process to load a new version.");
        }
    }

    private static void loadAutograderIntoProcess(Path jar) throws IOException {
        requireUnloaded();

        if (!Files.exists(jar)) {
            throw new IOException("Autograder JAR not found at " + jar.toAbsolutePath());
        }

        LOG.info("Loading autograder JAR from {}", jar.toAbsolutePath());
        autograderClassLoader = new URLClassLoader(new URL[]{jar.toUri().toURL()}, AutograderLoader.class.getClassLoader());
    }
}
