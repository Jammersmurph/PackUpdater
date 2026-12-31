package dev.packupdater;

import com.sun.net.httpserver.HttpServer;
import dev.packupdater.sync.InstallTransaction;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

class ReliabilityTest {
    @TempDir Path root;

    @Test
    void competingInstallerCannotCleanStaging() throws Exception {
        try (var tx = new InstallTransaction(root)) {
            Path staged = Files.writeString(tx.stage(root.resolve("file")), "pending");
            assertThrows(IOException.class, () -> new InstallTransaction(root));
            assertEquals("pending", Files.readString(staged));
            assertThrows(IOException.class, () -> tx.stage(root.resolve("../outside")));
            assertThrows(IOException.class, () -> tx.stage(root.resolve(".packupdater/lock")));
        }
        assertFalse(Files.exists(root.resolve("file")));
    }

    @Test
    void nextStartRollsBackInterruptedCommitBeforeNetworkAccess() throws Exception {
        Path work = Files.createDirectories(root.resolve(".packupdater/transaction"));
        Files.writeString(work.resolve("old-0"), "previous");
        Files.writeString(root.resolve("changed"), "replacement");
        Files.writeString(root.resolve("added"), "new");
        Files.writeString(work.resolve("pending"), "count=2\npath.0=changed\npath.1=added\nnew.1=true\n");
        try (var ignored = new InstallTransaction(root)) {
            assertEquals("previous", Files.readString(root.resolve("changed")));
            assertFalse(Files.exists(root.resolve("added")));
            assertFalse(Files.exists(work.resolve("pending")));
        }
    }

    @Test
    void recoveryLeavesAlreadyCorrectFilesInPlaceAndChecksBeyondFirstBuffer() throws Exception {
        Path work = Files.createDirectories(root.resolve(".packupdater/transaction"));
        Path original = Files.writeString(root.resolve("loaded.jar"), "already correct");
        Path link = Files.createLink(root.resolve("same-file"), original);
        Files.copy(original, work.resolve("old-1"));
        String prefix = "x".repeat(32768);
        Files.writeString(work.resolve("old-0"), prefix + "A");
        Files.writeString(root.resolve("changed"), prefix + "B");
        Files.writeString(work.resolve("pending"), "count=2\npath.0=changed\npath.1=loaded.jar\n");
        try (var ignored = new InstallTransaction(root)) {
            assertTrue(Files.isSameFile(original, link), "An unchanged file must not be replaced");
            assertEquals(prefix + "A", Files.readString(root.resolve("changed")));
            assertFalse(Files.exists(work.resolve("pending")));
        }
    }

    @Test
    void blockedDestinationDoesNotPreventOtherRestoresAndRecoveryCanResume() throws Exception {
        Path work = Files.createDirectories(root.resolve(".packupdater/transaction"));
        Files.writeString(work.resolve("old-0"), "original");
        Files.writeString(work.resolve("old-1"), "saved jar");
        Files.writeString(root.resolve("config"), "changed");
        // A directory reliably prevents replacement even on Unix, where open files can be renamed.
        Path blocked = Files.createDirectory(root.resolve("locked.jar"));
        Files.writeString(work.resolve("pending"), "count=2\npath.0=config\npath.1=locked.jar\n");
        var error = assertThrows(InstallTransaction.RecoveryException.class, () -> new InstallTransaction(root));
        assertEquals(Path.of("locked.jar"), error.relativePath);
        assertEquals("original", Files.readString(root.resolve("config")));
        assertTrue(Files.exists(work.resolve("pending")));
        assertEquals("saved jar", Files.readString(work.resolve("old-1")));
        Files.delete(blocked);
        try (var ignored = new InstallTransaction(root)) {
            assertEquals("saved jar", Files.readString(blocked));
            assertFalse(Files.exists(work.resolve("pending")));
        }
    }

    @Test
    void failedCommitRestoresDeletedFilesAndOldManifest() throws Exception {
        Path old = Files.writeString(root.resolve("obsolete"), "original");
        Path manifest = Files.writeString(root.resolve("manifest"), "v1");
        try (var tx = new InstallTransaction(root)) {
            tx.remove(old);
            Files.writeString(tx.stage(root.resolve("added")), "new");
            Files.delete(tx.stage(root.resolve("missing-stage")));
            assertThrows(IOException.class, () -> tx.commit(manifest, "v2".getBytes(UTF_8)));
        }
        assertEquals("original", Files.readString(old));
        assertFalse(Files.exists(root.resolve("added")));
        assertEquals("v1", Files.readString(manifest));
    }

    private static String hash(String value) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(UTF_8)));
    }

    private static void publish(Map<String, String> remote, String version, String second) throws Exception {
        String index = "hash-format = \"sha256\"\n";
        for (String name : new String[]{"config/a.txt", second}) {
            remote.put("/" + name, version);
            index += "[[files]]\nfile = \"" + name + "\"\nhash = \"" + hash(version) + "\"\n";
        }
        remote.put("/index.toml", index);
        remote.put("/pack.toml", "[index]\nfile = \"index.toml\"\nhash-format = \"sha256\"\nhash = \"" + hash(index) + "\"\n");
    }

    @Test
    void downloadFailureVerificationRepairAndBackup() throws Exception {
        Map<String, String> remote = new ConcurrentHashMap<>();
        AtomicInteger attempts = new AtomicInteger();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                String path = exchange.getRequestURI().getPath();
                byte[] body = remote.get(path).getBytes(UTF_8);
                int code = path.equals("/config/a.txt") && attempts.incrementAndGet() == 1 ? 503 : 200;
                exchange.sendResponseHeaders(code, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/pack.toml";
            HttpClient client = HttpClient.newHttpClient();
            Path file = root.resolve("config/a.txt");
            Path old = root.resolve("obsolete.txt");
            Path manifest = root.resolve("packupdater-manifest.json");
            Path request = root.resolve(".packupdater/request");
            publish(remote, "v1", "obsolete.txt");
            InProcessInstaller.sync(root, url, "client", client, null);
            assertEquals(2, attempts.get());
            Path report = root.resolve(".packupdater/support.properties");
            assertTrue(Files.readString(report).contains("retries=1"));
            assertFalse(Files.readString(report).contains(url));
            String before = Files.readString(manifest);
            publish(remote, "v2", "new.txt");
            remote.put("/new.txt", "broken");
            assertThrows(IOException.class, () -> InProcessInstaller.sync(root, url, "client", client, null));
            assertTrue(Files.readString(report).contains("result=failed"));
            assertEquals("v1", Files.readString(old));
            assertEquals("v1", Files.readString(file));
            assertEquals(before, Files.readString(manifest));
            remote.put("/new.txt", "v2");
            InProcessInstaller.sync(root, url, "client", client, null);
            assertFalse(Files.exists(old));
            Files.writeString(file, "local edit");
            Files.writeString(request, "verify");
            int count = attempts.get();
            InProcessInstaller.sync(root, url, "client", client, null);
            assertEquals(count, attempts.get());
            assertEquals("local edit", Files.readString(file));
            assertFalse(Files.exists(request));
            Files.writeString(request, "repair");
            InProcessInstaller.sync(root, url, "client", client, null);
            assertEquals("v2", Files.readString(file));
            try (var backups = Files.list(request.getParent())) {
                var dirs = backups.filter(p -> p.getFileName().toString().startsWith("local-")).toList();
                assertEquals(1, dirs.size());
                assertEquals("local edit", Files.readString(dirs.get(0).resolve("config/a.txt")));
            }
        } finally {
            server.stop(0);
        }
    }
}
