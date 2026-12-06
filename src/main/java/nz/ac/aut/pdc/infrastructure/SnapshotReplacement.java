package nz.ac.aut.pdc.infrastructure;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Install the same forced temporary file while the caller still holds the store's writer lock. */
enum SnapshotReplacement {
    CURRENT, PREVIOUS, RECOVERY;

    private static final Logger LOG = Logger.getLogger(JsonStore.class.getName());
    private static final long WINDOW_NANOS = TimeUnit.SECONDS.toNanos(1);
    private static final long MAX_DELAY_MILLIS = 100;

    void install(Path prepared, Path target) throws IOException {
        long start = System.nanoTime();
        long delayMillis = 10;
        for (int attempt = 1; ; attempt++) {
            if (Thread.currentThread().isInterrupted()) {
                throw terminal("interrupted before move", attempt, new InterruptedIOException("Snapshot writer interrupted"));
            }
            try {
                Files.move(prepared, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                return;
            } catch (IOException failure) {
                if (!canRetry(prepared, target, failure)) {
                    throw terminal("failed", attempt, failure);
                }
                long remaining = WINDOW_NANOS - (System.nanoTime() - start);
                if (remaining <= 0) {
                    throw terminal("retry window exhausted", attempt, failure);
                }
                long wait = Math.min(remaining, TimeUnit.MILLISECONDS.toNanos(delayMillis));
                LOG.log(Level.FINE, name() + " atomic move denied, attempt=" + attempt
                        + ", retry delay nanos=" + wait, failure);
                try {
                    TimeUnit.NANOSECONDS.sleep(wait);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    InterruptedIOException stopped = new InterruptedIOException("Snapshot writer interrupted during retry");
                    stopped.initCause(failure);
                    stopped.addSuppressed(interrupted);
                    throw terminal("interrupted during retry", attempt, stopped);
                }
                delayMillis = Math.min(MAX_DELAY_MILLIS, delayMillis * 2);
            }
        }
    }

    private static boolean canRetry(Path prepared, Path target, IOException failure) {
        // Windows reports a readable destination held without delete sharing as AccessDeniedException.
        // Java cannot distinguish every permanent ACL denial from this transient condition.
        return failure instanceof AccessDeniedException
                && prepared.getFileSystem() == FileSystems.getDefault()
                && "\\".equals(prepared.getFileSystem().getSeparator())
                && Files.isRegularFile(prepared, LinkOption.NOFOLLOW_LINKS)
                && Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS);
    }

    private IOException terminal(String outcome, int attempt, IOException failure) {
        String diagnostic = name() + " atomic move " + outcome + ", attempt=" + attempt;
        LOG.log(Level.WARNING, diagnostic, failure);
        return new IOException(diagnostic, failure);
    }
}
