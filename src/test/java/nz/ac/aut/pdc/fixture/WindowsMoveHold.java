package nz.ac.aut.pdc.fixture;

import com.sun.nio.file.ExtendedOpenOption;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.file.AccessDeniedException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import nz.ac.aut.pdc.infrastructure.JsonStore;
import org.junit.Assume;
import static org.junit.Assert.assertTrue;

/** The Windows handle allows reads and writes but denies the DELETE access needed for replacement. */
public final class WindowsMoveHold extends Handler implements AutoCloseable {
    private enum OnRefusal { RELEASE, KEEP, INTERRUPT }

    private final Logger logger = Logger.getLogger(JsonStore.class.getName());
    private final Level previousLevel = logger.getLevel();
    private final FileChannel handle;
    private final Path target;
    private final String stage;
    private final OnRefusal action;
    private int refusedAttempts;
    private Throwable latestRefusal;

    private WindowsMoveHold(Path target, String stage, OnRefusal action) throws IOException {
        Assume.assumeTrue("Requires Windows file sharing modes",
                System.getProperty("os.name").toLowerCase(Locale.ROOT).startsWith("windows"));
        this.target = target.toAbsolutePath().normalize();
        this.stage = stage;
        this.action = action;
        handle = FileChannel.open(target, StandardOpenOption.READ, ExtendedOpenOption.NOSHARE_DELETE);
        setLevel(Level.ALL);
        logger.setLevel(Level.FINE);
        logger.addHandler(this);
    }

    public static WindowsMoveHold untilRefused(Path target, String stage) throws IOException {
        return new WindowsMoveHold(target, stage, OnRefusal.RELEASE);
    }

    public static WindowsMoveHold untilClosed(Path target, String stage) throws IOException {
        return new WindowsMoveHold(target, stage, OnRefusal.KEEP);
    }

    public static WindowsMoveHold interruptCallerOnRefusal(Path target, String stage) throws IOException {
        return new WindowsMoveHold(target, stage, OnRefusal.INTERRUPT);
    }

    @Override public void publish(LogRecord record) {
        if (!(record.getThrown() instanceof AccessDeniedException denied)
                || denied.getOtherFile() == null || !target.equals(Path.of(denied.getOtherFile()).toAbsolutePath().normalize())
                || !record.getMessage().contains(stage) || denied == latestRefusal) return;
        latestRefusal = denied;
        refusedAttempts++;
        System.out.printf("WINDOWS_MOVE_REFUSED %s | %s | %s | target=%s%n",
                stage, record.getMessage(), denied.getClass().getName(), target);
        if (refusedAttempts != 1) return;
        if (action == OnRefusal.RELEASE) {
            try { handle.close(); }
            catch (IOException ex) { throw new UncheckedIOException(ex); }
        } else if (action == OnRefusal.INTERRUPT) {
            Thread.currentThread().interrupt();
        }
    }

    public int refusedAttempts() { return refusedAttempts; }

    public void assertRefused() {
        assertTrue("No Windows atomic move refusal observed at " + stage + " for " + target, refusedAttempts > 0);
    }

    @Override public void flush() {}
    @Override public void close() {
        logger.removeHandler(this);
        logger.setLevel(previousLevel);
        try { handle.close(); }
        catch (IOException ex) { throw new UncheckedIOException(ex); }
    }
}
