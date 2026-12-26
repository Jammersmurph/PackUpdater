package dev.packupdater.sync;

import java.io.*;
import java.nio.channels.*;
import java.nio.file.*;
import java.util.*;
import static java.nio.file.StandardCopyOption.*;

/**
 * Shared on-disk protocol for the Java 8 companion and the Java 17 fallback.
 * Keep this source identical in both distributions. A pending journal means
 * roll back, even if the previous process finished moving every file.
 */
public final class InstallTransaction implements Closeable {
    private final Path root, state, work, pending;
    private final FileChannel channel;
    private final Map<Path, Path> writes = new LinkedHashMap<>();
    private final Set<Path> deletes = new LinkedHashSet<>();
    private final Set<Path> modified = new LinkedHashSet<>();
    private final String mode;
    private int retries;
    private boolean reporting;

    public InstallTransaction(Path folder) throws IOException {
        root = folder.toAbsolutePath().normalize();
        state = root.resolve(".packupdater");
        work = state.resolve("transaction");
        pending = work.resolve("pending");
        Files.createDirectories(state);
        if (Files.isSymbolicLink(state)) throw new IOException("Unsafe updater directory");
        channel = FileChannel.open(state.resolve("lock"), StandardOpenOption.CREATE,
                StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
        try {
            try {
                if (channel.tryLock() == null) throw new OverlappingFileLockException();
            } catch (OverlappingFileLockException busy) {
                throw new IOException("Another pack update is in progress", busy);
            }
            if (Files.isSymbolicLink(work)) throw new IOException("Unsafe staging directory");
            if (!Files.notExists(pending)) restore();
            clean();
            Files.createDirectory(work);
            Path request = state.resolve("request");
            if (Files.isSymbolicLink(request) || (Files.exists(request) && Files.size(request) > 64))
                throw new IOException("Invalid updater request");
            mode = Files.exists(request) ? new String(Files.readAllBytes(request), "UTF-8").trim() : "normal";
            if (!Arrays.asList("normal", "verify", "repair").contains(mode))
                throw new IOException("Expected verify or repair in .packupdater/request");
        } catch (IOException | RuntimeException failure) {
            channel.close();
            throw failure;
        }
    }

    public boolean checking() { return !mode.equals("normal"); }
    public boolean verifyOnly() { return mode.equals("verify"); }
    public synchronized void retried() { retries++; }

    /** A separate, shareable diagnostic deliberately excludes paths, URLs and exception text. */
    public synchronized void report(String result) {
        Properties summary = new Properties();
        summary.setProperty("java", System.getProperty("java.version", "unknown"));
        summary.setProperty("os", System.getProperty("os.name", "unknown"));
        summary.setProperty("mode", mode);
        summary.setProperty("result", result);
        summary.setProperty("retries", Integer.toString(retries));
        summary.setProperty("replacements", Integer.toString(writes.size()));
        summary.setProperty("removals", Integer.toString(deletes.size()));
        summary.setProperty("modified", Integer.toString(modified.size()));
        try {
            save(summary, state.resolve("support.properties"));
        } catch (IOException failure) {
            System.err.println("Could not export PackUpdater diagnostics: " + failure);
        }
    }

    private Path checked(Path path) throws IOException {
        Path target = path.toAbsolutePath().normalize();
        if (!target.startsWith(root) || target.equals(root) || target.startsWith(state))
            throw new IOException("Invalid installation path: " + path);
        for (Path p = target; !p.equals(root); p = p.getParent())
            if (Files.isSymbolicLink(p)) throw new IOException("Symlink in installation path: " + p);
        if (Files.exists(target) && !Files.isRegularFile(target))
            throw new IOException("Expected a file: " + target);
        return target;
    }

    public synchronized Path stage(Path target) throws IOException {
        Path path = checked(target);
        if (!reporting) {
            reporting = true;
            report("staging");
        }
        if (writes.containsKey(path)) throw new IOException("Duplicate installation target: " + target);
        Path temp = Files.createTempFile(work, "new-", ".tmp");
        writes.put(path, temp);
        return temp;
    }

    public synchronized boolean remove(Path target) throws IOException {
        Path path = checked(target);
        return Files.exists(path) && deletes.add(path);
    }

    public synchronized void modified(Path target) throws IOException {
        modified.add(checked(target));
    }

    /** Snapshot after all workers finish. Only these destinations can lose local edits. */
    public Set<Path> changes() {
        Set<Path> paths = new LinkedHashSet<>(writes.keySet());
        paths.addAll(deletes);
        return paths;
    }

    // Never let an obsolete metadata entry delete a still-selected destination.
    public void retain(Path target) {
        deletes.remove(target.toAbsolutePath().normalize());
    }

    public void commit(Path manifest, byte[] contents) throws IOException {
        deletes.removeAll(writes.keySet());
        Properties report = new Properties();
        report.setProperty("mode", mode);
        report.setProperty("result", verifyOnly() ? "verified" : "committed");
        report.setProperty("retries", Integer.toString(retries));
        record(report, "replace", writes.keySet());
        record(report, "remove", deletes);
        record(report, "modified", modified);
        if (!verifyOnly()) {
            Path backup = state.resolve("local-" + UUID.randomUUID());
            for (Path path : modified) {
                if (!writes.containsKey(path) && !deletes.contains(path)) continue;
                Path copy = backup.resolve(root.relativize(path));
                Files.createDirectories(copy.getParent());
                Files.copy(checked(path), copy);
                report.setProperty("backup", backup.getFileName().toString());
            }
            Path stagedManifest = stage(manifest);
            Files.write(stagedManifest, contents);
            apply();
            writes.remove(manifest.toAbsolutePath().normalize());
        }
        report(report.getProperty("result"));
        try {
            save(report, state.resolve("last-update.properties"));
            if (checking()) Files.deleteIfExists(state.resolve("request"));
        } catch (IOException failure) {
            // A diagnostics error after commit is not a failed installation.
            System.err.println("Could not finalize PackUpdater report: " + failure);
        }
    }

    private void record(Properties report, String key, Collection<Path> paths) {
        int i = 0;
        for (Path path : paths) report.setProperty(key + "." + i++, root.relativize(path).toString());
        report.setProperty(key + ".count", Integer.toString(i));
    }

    private static void save(Properties properties, Path target) throws IOException {
        Path temp = Files.createTempFile(target.getParent(), "journal-", ".tmp");
        try (FileOutputStream out = new FileOutputStream(temp.toFile())) {
            properties.store(out, null);
            out.getFD().sync();
        }
        move(temp, target);
    }

    private static void move(Path from, Path to) throws IOException {
        try {
            Files.move(from, to, ATOMIC_MOVE, REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(from, to, REPLACE_EXISTING);
        }
    }

    private void apply() throws IOException {
        List<Path> paths = new ArrayList<>(deletes);
        paths.addAll(writes.keySet()); // manifest is last
        Properties journal = new Properties();
        for (int i = 0; i < paths.size(); i++) {
            Path path = checked(paths.get(i));
            journal.setProperty("path." + i, root.relativize(path).toString());
            if (Files.notExists(path)) journal.setProperty("new." + i, "true");
            else Files.copy(path, work.resolve("old-" + i), COPY_ATTRIBUTES);
        }
        journal.setProperty("count", Integer.toString(paths.size()));
        save(journal, pending);
        try {
            for (Path path : paths) {
                checked(path);
                if (writes.containsKey(path)) {
                    Files.createDirectories(path.getParent());
                    move(writes.get(path), path);
                } else Files.deleteIfExists(path);
            }
            Files.delete(pending);
        } catch (IOException | RuntimeException failure) {
            try { restore(); } catch (IOException recovery) { failure.addSuppressed(recovery); }
            throw failure;
        }
    }

    private void restore() throws IOException {
        Properties journal = new Properties();
        try (InputStream in = Files.newInputStream(pending, LinkOption.NOFOLLOW_LINKS)) {
            journal.load(in);
        }
        int count = Integer.parseInt(journal.getProperty("count"));
        if (count < 1 || count > journal.size()) throw new IOException("Invalid recovery journal");
        for (int i = count - 1; i >= 0; i--) {
            Path path = checked(root.resolve(journal.getProperty("path." + i)));
            if (journal.containsKey("new." + i)) Files.deleteIfExists(path);
            else {
                Path old = work.resolve("old-" + i);
                if (!Files.isRegularFile(old, LinkOption.NOFOLLOW_LINKS))
                    throw new IOException("Missing recovery file: " + old);
                Path temp = Files.createTempFile(work, "restore-", ".tmp");
                Files.copy(old, temp, REPLACE_EXISTING, COPY_ATTRIBUTES);
                Files.createDirectories(path.getParent());
                move(temp, path);
            }
        }
        Files.delete(pending);
    }

    private void clean() throws IOException {
        if (Files.notExists(work)) return;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(work)) {
            for (Path file : files) {
                if (!file.getFileName().toString().matches("old-\\d+|(?:new|restore|journal)-\\d+\\.tmp")
                        || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))
                    throw new IOException("Unexpected file in staging directory: " + file);
                Files.delete(file);
            }
        }
        Files.delete(work);
    }

    @Override public void close() throws IOException {
        try {
            if (Files.notExists(pending)) clean();
        } finally {
            channel.close();
        }
    }
}
