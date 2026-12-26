package dev.packupdater;

import dev.packupdater.sync.InstallTransaction;
import java.io.IOException;
import java.io.OutputStream;
import java.security.DigestInputStream;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Installs a PackWiz pack without starting a second JVM.
 *
 * <p>Exists because some launchers run Minecraft inside their own process and the platform
 * forbids launching another. Android launchers such as PojavLauncher, Pojav Glow·Worm, Fold Craft
 * and Zalith do this: the game's {@code java.home} points at a runtime the app may execute
 * in-process but may not {@code exec}, so spawning {@code bin/java} fails with
 *
 * <pre>Exec failed, error: 13 (Permission denied)</pre>
 *
 * <p>The PackWiz installer's own entry point cannot be called directly for the same reason it
 * cannot be forked: it calls {@link System#exit(int)} on essentially every path, including
 * success ({@code GUIHandler} exits 0 when the player declines an update). In this JVM that
 * would take Minecraft down with it, and Java 21 refuses to allow {@code System.exit} to be
 * trapped because {@code System.setSecurityManager} throws {@link UnsupportedOperationException}.
 * So the download-and-verify loop is implemented here instead.
 *
 * <p>This is deliberately a smaller tool than the real installer. It supports the parts of the
 * format CreateVC packs actually use, and it honours the same rules for optional mods so the
 * installed set matches what the windowed path would have produced.
 */
public final class InProcessInstaller {

    private InProcessInstaller() {}

    /** What the caller should be told, so it can drive the loading screen. */
    public interface Progress {
        void applying(String message, int done, int total);
    }

    public record Result(int installed, int validated, int removed, int skipped) {}

    /**
     * Syncs {@code packUrl} into {@code gameDir}.
     *
     * @param side {@code client} or {@code server}, recorded in the manifest so a later run of
     *             the real installer does not try to reconcile the wrong side.
     */
    public static Result sync(Path gameDir, String packUrl, String side, HttpClient client, Progress progress)
            throws IOException {
        // Normalised once, up front, and it has to be. Some launchers hand us a game directory
        // containing a "." segment, and comparing a normalised child against a non-normalised
        // parent makes startsWith() false, which silently refused every file in the pack.
        gameDir = gameDir.toAbsolutePath().normalize();
        try (InstallTransaction tx = new InstallTransaction(gameDir)) {
            try {
                return syncLocked(gameDir, packUrl, side, client, progress, tx);
            } catch (IOException | RuntimeException failure) {
                tx.report("failed");
                throw failure;
            }
        }
    }

    private static Result syncLocked(Path gameDir, String packUrl, String side, HttpClient client,
            Progress progress, InstallTransaction tx) throws IOException {
        Path manifest = gameDir.resolve("packupdater-manifest.json");
        Map<String, String> previous = readManifest(manifest);
        String packToml = OptionalModFilter.fetch(client, packUrl);
        String indexFile = OptionalModFilter.readIndexFile(packToml, "index.toml");
        URI packUri = URI.create(packUrl);
        String indexUrl = packUri.resolve(indexFile).toString();
        String indexToml = OptionalModFilter.fetch(client, indexUrl);
        URI indexUri = URI.create(indexUrl);
        String indexMetadata = OptionalModFilter.section(packToml, "index");
        if (indexMetadata == null) throw new IOException("Missing pack index section");
        checkMetadata(indexToml, indexMetadata, "sha256", indexFile);

        List<OptionalModFilter.Block> blocks = OptionalModFilter.parseIndex(indexToml);
        String header = blocks.isEmpty() ? indexToml : indexToml.substring(0, blocks.get(0).start());
        String defaultFormat = OptionalModFilter.value(header, "hash-format");
        if (defaultFormat == null) defaultFormat = "sha256";
        if (blocks.isEmpty() && !indexToml.matches("(?s).*\\bfiles\\s*=\\s*\\[\\s*\\].*"))
            throw new IOException("Unrecognized pack index; refusing to remove installed files");
        String indexHash = sha256Hex(indexToml.getBytes(StandardCharsets.UTF_8));

        Map<String, String> manifestFiles = new LinkedHashMap<>();
        int installed = 0;
        int validated = 0;
        int skipped = 0;
        int total = blocks.size();
        int done = 0;

        for (OptionalModFilter.Block block : blocks) {
            String indexedPath = block.file();
            if (indexedPath == null || indexedPath.isBlank()) {
                throw new IOException("Missing file path in pack index");
            }
            done++;
            if (progress != null) {
                progress.applying(indexedPath, done, total);
            }

            Entry entry = resolve(client, indexUri, gameDir, block, defaultFormat, side);
            if (entry == null) {
                throw new IOException("Invalid pack entry: " + indexedPath);
            }
            if (entry.excluded) {
                // Not in the pack as far as the installer will ever see it, so nothing is
                // recorded and a later run will not try to restore it.
                skipped++;
                continue;
            }

            Path target = entry.target;
            String relative = gameDir.relativize(target).toString().replace('\\', '/');
            if (target.equals(manifest) || target.equals(gameDir.resolve("packwiz.json")) || manifestFiles.containsKey(relative))
                throw new IOException("Reserved or duplicate pack destination: " + relative);
            if (entry.downloadUrl == null ||
                    ("true".equals(OptionalModFilter.value(block.body(), "preserve")) && Files.isRegularFile(target))) {
                if (previous.containsKey(relative)) manifestFiles.put(relative, previous.get(relative));
                skipped++;
                continue;
            }
            if (entry.expectedHash == null || entry.expectedHash.isBlank()) {
                throw new IOException("Missing download hash for " + relative);
            }
            if (hashMatches(target, entry.expectedHash, entry.expectedFormat)) {
                validated++;
            } else {
                if (Files.exists(target) && !unchanged(target, previous.get(relative))) tx.modified(target);
                Path staged = tx.stage(target);
                if (!tx.verifyOnly()) download(client, entry, staged, tx);
                installed++;
            }
            manifestFiles.put(relative, entry.expectedFormat + ":" + entry.expectedHash);
        }

        int removed = 0;
        for (var old : previous.entrySet()) {
            if (manifestFiles.containsKey(old.getKey())) continue;
            Path stale = safe(gameDir, old.getKey());
            if (stale != null && tx.remove(stale)) {
                if (!unchanged(stale, old.getValue())) tx.modified(stale);
                removed++;
            }
        }
        tx.commit(manifest, manifestBytes(packUrl, indexHash, manifestFiles, side));
        if (tx.verifyOnly()) return new Result(0, validated, 0, skipped);
        return new Result(installed, validated, removed, skipped);
    }

    private record Entry(
            Path target, String downloadUrl, String expectedHash, String expectedFormat, boolean excluded) {}

    /**
     * Turns one index entry into a concrete download plus destination.
     *
     * <p>A {@code metafile = true} entry points at a {@code .pw.toml} rather than the artifact.
     * The artifact's real name comes from that file's {@code filename}, which is relative to the
     * metadata file's own directory.
     */
    private static Entry resolve(HttpClient client, URI indexUri, Path gameDir, OptionalModFilter.Block block,
            String defaultFormat, String side)
            throws IOException {
        String indexedPath = block.file();
        Path indexedRelative = safe(gameDir, indexedPath);
        if (indexedRelative == null) {
            return null;
        }

        if (!block.isMetafile()) {
            String expected = OptionalModFilter.value(block.body(), "hash");
            String format = OptionalModFilter.value(block.body(), "hash-format");
            return new Entry(
                    indexedRelative,
                    indexUri.resolve(indexedPath).toString(),
                    expected,
                    format == null ? defaultFormat : format,
                    false);
        }

        String meta = OptionalModFilter.fetch(client, indexUri.resolve(indexedPath).toString());
        checkMetadata(meta, block.body(), defaultFormat, indexedPath);
        String declaredSide = OptionalModFilter.value(meta, "side");
        if (declaredSide != null && !declaredSide.equalsIgnoreCase("both") && !declaredSide.equalsIgnoreCase(side))
            return new Entry(indexedRelative, null, null, null, true);
        // Restricted platforms install no optional mods unless the pack author allowed this one.
        // Installing them here would put desktop-only mods on a phone, since there is no window
        // in which a player could have declined them.
        if (OptionalModFilter.isOptedOutRestricted(meta)) {
            return new Entry(indexedRelative, null, null, null, true);
        }

        String filename = OptionalModFilter.value(meta, "filename");
        if (filename == null || filename.isBlank()) {
            return null;
        }
        // filename is relative to the metadata file's own directory, per the PackWiz spec.
        Path metaDir = indexedRelative.getParent();
        Path target = safe(gameDir, (metaDir == null ? "" : gameDir.relativize(metaDir) + "/") + filename);
        if (target == null) {
            return null;
        }

        String url = OptionalModFilter.value(OptionalModFilter.section(meta, "download"), "url");
        if (url == null || url.isBlank()) {
            // A required mod with no direct URL is resolved by the real installer through a
            // platform API, CurseForge or Modrinth. This engine does not call those, so say so
            // rather than leaving the player to wonder why a mod is missing.
            String mode = OptionalModFilter.value(OptionalModFilter.section(meta, "download"), "mode");
            PackUpdater.LOGGER.warn(
                    "[PackUpdater] Cannot install {} without a child process: its metadata has no "
                            + "download URL{} ({}). Use packupdater.engine=fork on a platform that "
                            + "can start a second JVM, or host the file directly.",
                    indexedPath,
                    mode == null || mode.isBlank() ? "" : " and mode=" + mode,
                    OptionalModFilter.value(meta, "name"));
            // Keep a previously installed copy when this engine cannot use the platform API.
            return new Entry(target, null, null, null, false);
        }
        String hash = OptionalModFilter.value(OptionalModFilter.section(meta, "download"), "hash");
        String format = OptionalModFilter.value(OptionalModFilter.section(meta, "download"), "hash-format");
        return new Entry(target, url, hash, format == null ? "sha256" : format, false);
    }

    private static void checkMetadata(String text, String metadata, String defaultFormat, String name) throws IOException {
        String format = OptionalModFilter.value(metadata, "hash-format");
        String expected = OptionalModFilter.value(metadata, "hash");
        String actual = hex(digestOf(format == null ? defaultFormat : format).digest(text.getBytes(StandardCharsets.UTF_8)));
        if (!actual.equalsIgnoreCase(expected)) throw new IOException("Missing or invalid hash for " + name);
    }

    /** Resolves a pack-relative path, refusing anything that escapes the game directory. */
    private static Path safe(Path gameDir, String relative) {
        try {
            Path base = gameDir.toAbsolutePath().normalize();
            Path resolved = base.resolve(relative).normalize();
            if (!resolved.startsWith(base) || resolved.equals(base) || resolved.startsWith(base.resolve(".packupdater")))
                return null;
            for (Path path = resolved; !path.equals(base); path = path.getParent())
                if (Files.isSymbolicLink(path)) return null;
            return resolved;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static void download(HttpClient client, Entry entry, Path staged, InstallTransaction tx) throws IOException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(entry.downloadUrl))
                .timeout(Duration.ofSeconds(60)).header("User-Agent", "PackUpdater").build();
        try {
            for (int attempt = 0; ; attempt++) {
                if (attempt > 0) {
                    tx.retried();
                    Thread.sleep(250L << (attempt - 1));
                }
                int status;
                try {
                    status = client.send(request, HttpResponse.BodyHandlers.ofFile(staged,
                            java.nio.file.StandardOpenOption.WRITE, java.nio.file.StandardOpenOption.TRUNCATE_EXISTING)).statusCode();
                } catch (java.net.SocketException | java.net.http.HttpTimeoutException e) {
                    if (attempt == 2) throw e;
                    continue;
                }
                if (status / 100 == 2) break;
                if (attempt == 2 || !List.of(408, 429, 500, 502, 503, 504).contains(status))
                    throw new IOException("HTTP " + status + " for " + entry.target.getFileName());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted downloading " + entry.target.getFileName(), e);
        }
        if (!hashMatches(staged, entry.expectedHash, entry.expectedFormat))
            throw new IOException("Hash mismatch for " + entry.target.getFileName());
    }

    private static boolean unchanged(Path target, String prior) throws IOException {
        if (prior == null || !prior.contains(":")) return false;
        String[] parts = prior.split(":", 2);
        return hashMatches(target, parts[1], parts[0]);
    }

    private static boolean hashMatches(Path target, String expected, String format) throws IOException {
        if (!Files.isRegularFile(target)) return false;
        MessageDigest digest = digestOf(format);
        try (var input = new DigestInputStream(Files.newInputStream(target), digest)) {
            input.transferTo(OutputStream.nullOutputStream());
        }
        return hex(digest.digest()).equalsIgnoreCase(expected);
    }

    private static MessageDigest digestOf(String format) throws IOException {
        String algorithm = switch (format == null ? "" : format.toLowerCase(Locale.ROOT)) {
            case "sha1" -> "SHA-1";
            case "md5" -> "MD5";
            case "sha512" -> "SHA-512";
            case "sha256" -> "SHA-256";
            default -> throw new IOException("Unsupported hash format: " + format);
        };
        try {
            return MessageDigest.getInstance(algorithm);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException("Hash algorithm unavailable: " + algorithm, e);
        }
    }

    private static String sha256Hex(byte[] data) throws IOException {
        return hex(digestOf("sha256").digest(data));
    }

    private static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            out.append(Character.forDigit((b >> 4) & 0xf, 16)).append(Character.forDigit(b & 0xf, 16));
        }
        return out.toString();
    }

    // The early loader has no guaranteed JSON library. Keep the 1.7 files array
    // for downgrades, and key the new hash records by encoded relative path.
    private static Map<String, String> readManifest(Path manifest) throws IOException {
        Map<String, String> files = new LinkedHashMap<>();
        if (Files.notExists(manifest)) return files;
        boolean inFiles = false;
        for (String line : Files.readAllLines(manifest)) {
            String value = line.trim();
            if (value.startsWith("\"files\": [")) inFiles = !value.endsWith("]");
            else if (value.startsWith("]")) inFiles = false;
            else if (inFiles && value.startsWith("\"")) {
                files.put(value.substring(1, value.lastIndexOf('"')).replace("\\\"", "\"").replace("\\\\", "\\"), null);
            } else if (value.startsWith("\"hash:")) {
                int end = value.indexOf('"', 6);
                String key = new String(Base64.getDecoder().decode(value.substring(6, end)), StandardCharsets.UTF_8);
                files.replace(key, value.substring(end + 4, value.lastIndexOf('"')));
            }
        }
        return files;
    }

    /**
     * Records what was installed.
     *
     * <p>This is deliberately a separate file from the real installer's {@code packwiz.json}.
     * Writing that one from here would make the two tools disagree about what is installed, and
     * the installer would then try to undo our work on its next run.
     */
    private static byte[] manifestBytes(String packUrl, String indexHash, Map<String, String> files, String side) {
        StringBuilder json = new StringBuilder();
        json.append("{\n");
        json.append("  \"packUrl\": \"").append(escape(packUrl)).append("\",\n");
        json.append("  \"side\": \"").append(escape(side)).append("\",\n");
        json.append("  \"indexHash\": \"").append(escape(indexHash)).append("\",\n");
        json.append("  \"files\": [");
        int n = 0;
        for (String file : files.keySet()) {
            json.append(n++ == 0 ? "\n    " : ",\n    ");
            json.append("\"").append(escape(file)).append("\"");
        }
        json.append(n == 0 ? "" : "\n  ");
        json.append("]");
        files.forEach((path, hash) -> {
            if (hash != null) json.append(",\n  \"hash:")
                    .append(Base64.getEncoder().encodeToString(path.getBytes(StandardCharsets.UTF_8)))
                    .append("\": \"").append(escape(hash)).append("\"");
        });
        return json.append("\n}\n").toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
