package nz.ac.aut.pdc.infrastructure;

import nz.ac.aut.pdc.shared.*;
import nz.ac.aut.pdc.shared.JsonCodec.BusinessRequest;
import nz.ac.aut.pdc.shared.SubmissionPort.*;
import nz.ac.aut.pdc.fixture.FictionalDependencies;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import java.nio.file.*;
import java.util.*;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import nz.ac.aut.pdc.fixture.WindowsMoveHold;
import static org.junit.Assert.*;

public class StoreTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    FictionalDependencies dependencies = new FictionalDependencies();
    BusinessRequest original = BusinessRequest.of(Map.of("name", "虚构商品"));
    private DataRoot root() throws Exception {
        Path project = temp.newFolder().toPath(); Files.writeString(project.resolve("pom.xml"), "test");
        Files.writeString(project.resolve("README.md"), "test"); Files.createDirectory(project.resolve("docs"));
        return DataRoot.forProject(project);
    }
    private JsonStore store(DataRoot root) throws Exception { return store(root, p -> {}); }
    private JsonStore store(DataRoot root, JsonStore.BeforeReplace fault) throws Exception {
        // Generic fixture validator permits TEST records only; no production business validation is claimed.
        return new JsonStore(root, dependencies, Map.of("TEST", (op,a,r,w,c,time) ->
            c.patches().isEmpty() && c.inserts().stream().allMatch(x -> x.table().equals("TEST"))
            ? Result.value(null) : Result.rejected("INVALID_INPUT", "test only")), w -> {}, fault);
    }
    private OperationContext op() { return new OperationContext(dependencies.manager, UUID.randomUUID().toString(), "TEST", null); }
    private ChangeSet delta(String id) { return new ChangeSet(List.of(RecordData.of("TEST",id,Map.of("value","虚构"))),List.of()); }
    @Test public void replayBeforeStaleAndLookupRequiresAllFourMatchesAfterRestart() throws Exception {
        DataRoot root = root(); OperationContext op = op();
        try (JsonStore store = store(root)) {
            WorkingCopy wc = store.open(op).value();
            assertEquals(Result.Status.SUCCESS, store.submit(op,original,wc,delta("first")).status());
            assertTrue(store.submit(op,original,wc,delta("ignored-on-replay")).value().replayed());
            assertEquals(1, store.open(op).value().baseLast());
            assertEquals("REQUEST_KEY_CONFLICT",store.lookupResult(op,BusinessRequest.of(Map.of("name","different"))).code());
            assertEquals("REQUEST_KEY_CONFLICT",store.lookupResult(new OperationContext(dependencies.clerk,op.requestKey(),"TEST",null),original).code());
            assertEquals("REQUEST_KEY_CONFLICT",store.lookupResult(new OperationContext(dependencies.manager,op.requestKey(),"OTHER",null),original).code());
            assertEquals("AUTH_REQUIRED",store.lookupResult(new OperationContext(new Object(),op.requestKey(),"TEST",null),original).code());
        }
        try (JsonStore store = store(root)) {
            Result<CommitReceipt> receipt = store.lookupResult(op, original);
            assertEquals(Result.Status.SUCCESS,receipt.status()); assertEquals(1,receipt.value().commitOrdinal());
            assertTrue(receipt.value().replayed());
            assertEquals(Result.Status.NOT_FOUND,store.lookupResult(op(),original).status());
        }
    }
    @Test public void staleAndForgedHandlesCannotOverwriteAndSecondWriterCannotStart() throws Exception {
        DataRoot root = root();
        try (JsonStore store = store(root)) {
            OperationContext a = op(), b = op(); WorkingCopy wa = store.open(a).value(), wb = store.open(b).value();
            assertEquals(Result.Status.SUCCESS,store.submit(a,original,wa,delta("one")).status());
            assertEquals("STALE_WORKING_COPY",store.submit(b,original,wb,delta("two")).code());
            WorkingCopy real = store.open(b).value();
            WorkingCopy forged = new WorkingCopy(real.workingCopyId(),real.baseLast(),real.allRecords());
            assertEquals("STALE_WORKING_COPY",store.submit(b,original,forged,delta("two")).code());
            try { store(root).close(); fail("Second writer acquired lock"); } catch (java.io.IOException expected) { assertTrue(expected.getMessage().contains("WRITE_BLOCKED")); }
        }
    }
    @Test public void atomicReplaceFailureKeepsPreviousSnapshotAndOrdinal() throws Exception {
        DataRoot root = root();
        try (JsonStore store = store(root)) { OperationContext op = op(); assertEquals(Result.Status.SUCCESS,store.submit(op,original,store.open(op).value(),delta("one")).status()); }
        byte[] old = Files.readAllBytes(root.resolve("snapshot.json"));
        OperationContext failed = op();
        try (JsonStore store = store(root, p -> { throw new java.io.IOException("Injected before atomic replace"); })) {
            assertEquals(Result.Status.FAILED, store.submit(failed,original,store.open(failed).value(),delta("two")).status());
            assertArrayEquals(old,Files.readAllBytes(root.resolve("snapshot.json")));
            assertEquals(1, store.open(failed).value().baseLast());
        }
        try (JsonStore store = store(root)) {
            assertEquals(Result.Status.NOT_FOUND,store.lookupResult(failed,original).status());
            assertEquals(Result.Status.SUCCESS,store.submit(failed,original,store.open(failed).value(),delta("two")).status());
            assertEquals(2,store.open(failed).value().baseLast());
        }
    }
    @Test public void malformedRecoveryBlocksAndDoesNotLoadTemporarySnapshot() throws Exception {
        DataRoot root = root();
        Files.writeString(root.resolve("snapshot.next.json"), "{broken");
        try (JsonStore store = store(root)) { assertEquals(0,store.open(op()).value().baseLast()); }
        Files.writeString(root.resolve("snapshot.json"), "{broken");
        try { store(root).close(); fail(); } catch (java.io.IOException expected) { assertTrue(expected.getMessage().contains("RECOVERY_WRITE_BLOCKED")); }
    }
    @Test public void explicitPreviousRecoveryRestoresWholeSnapshotAndContinuesAtLastPlusOne() throws Exception {
        DataRoot root = root(); OperationContext first = op(), second = op();
        try (JsonStore store = store(root)) {
            store.submit(first,original,store.open(first).value(),delta("one"));
            store.submit(second,original,store.open(second).value(),delta("two"));
        }
        Files.writeString(root.resolve("snapshot.json"),"{corrupt");
        var fixtureValidator = Map.<String,CommitValidator>of("TEST",(op,a,r,w,c,time) -> Result.value(null));
        try (JsonStore recovered = new JsonStore(root,dependencies,fixtureValidator,w -> {},p -> {},JsonStore.RecoveryMode.PREVIOUS,List.of())) {
            assertEquals(1,recovered.open(first).value().baseLast());
            assertEquals(Result.Status.SUCCESS,recovered.lookupResult(first,original).status());
            assertEquals(Result.Status.NOT_FOUND,recovered.lookupResult(second,original).status());
            assertEquals(1,recovered.open(first).value().records("TEST").size());
            assertEquals(2,recovered.submit(second,original,recovered.open(second).value(),delta("two")).value().commitOrdinal());
        }
    }
    /** Two independent successful versions with distinct bytes, records, request keys and ordinals. */
    private final class Versions {
        final DataRoot dir = root();
        final Path current = dir.resolve("snapshot.json"), previous = dir.resolve("previous.json");
        final OperationContext first = op(), second = op(), next = op();
        final byte[] one, two;
        Versions() throws Exception {
            try (JsonStore store = store(dir)) {
                assertEquals(1, submit(store, first, "one").value().commitOrdinal());
                one = Files.readAllBytes(current);
                assertEquals(2, submit(store, second, "two").value().commitOrdinal());
                two = Files.readAllBytes(current);
                assertArrayEquals(one, Files.readAllBytes(previous));
            }
        }
        JsonStore recover(JsonStore.BeforeReplace hook) throws IOException {
            return new JsonStore(dir, dependencies, Map.of("TEST",(op,a,r,w,c,time) -> Result.value(null)),
                    w -> {}, hook, JsonStore.RecoveryMode.PREVIOUS, List.of());
        }
        void assertRecovered(JsonStore restored) {
            assertEquals(1, restored.open(first).value().baseLast());
            assertEquals(List.of("one"), restored.lookupResult(first,original).value().resultIds());
            assertEquals(Result.Status.NOT_FOUND, restored.lookupResult(second,original).status());
            assertEquals(1, restored.open(first).value().records("TEST").size());
        }
    }

    private Result<CommitReceipt> submit(JsonStore store, OperationContext op, String id) {
        return store.submit(op, original, store.open(op).value(), delta(id));
    }
    private static String sha(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    @Test public void temporaryBackupDenialKeepsOnePreparedSnapshotOneValidationAndOneAcceptanceTime() throws Exception {
        Versions v = new Versions();
        AtomicInteger validations = new AtomicInteger(), times = new AtomicInteger(), ready = new AtomicInteger();
        AtomicReference<byte[]> prepared = new AtomicReference<>();
        Map<String, CommitValidator> validators = Map.of("TEST", (op,a,r,w,c,time) -> {
            validations.incrementAndGet();
            return Result.value(null);
        });
        try (JsonStore store = new JsonStore(v.dir, dependencies, validators, w -> {}, path -> {
            // Backup is now in place, but the official snapshot still has its old bytes.
            assertArrayEquals(v.two, Files.readAllBytes(v.previous));
            assertArrayEquals(v.two, Files.readAllBytes(v.current));
            ready.incrementAndGet();
            prepared.set(Files.readAllBytes(path));
        }, JsonStore.RecoveryMode.CURRENT, List.of(), () -> {
            times.incrementAndGet();
            return java.time.Instant.parse("2026-10-20T12:00:00Z");
        }); WindowsMoveHold hold = WindowsMoveHold.untilRefused(v.previous, "PREVIOUS")) {
            Result<CommitReceipt> result = submit(store, v.next, "three");
            hold.assertRefused();
            assertEquals(result.detail(), Result.Status.SUCCESS, result.status());
            assertEquals(v.next.requestKey(), result.value().requestKey());
            assertEquals(3, result.value().commitOrdinal());
            assertEquals(1, validations.get());
            assertEquals(1, times.get());
            assertEquals(1, ready.get());
            assertArrayEquals(prepared.get(), Files.readAllBytes(v.current));
            assertArrayEquals(v.two, Files.readAllBytes(v.previous));
            System.out.printf("BACKUP_RELEASE result=%s key=%s D2=2->3 accepted=%d validated=%d prepared=%d old=%s backup=%s candidate=%s installed=%s%n",
                    result.status(), v.next.requestKey(), times.get(), validations.get(), ready.get(), sha(v.two),
                    sha(Files.readAllBytes(v.previous)), sha(prepared.get()), sha(Files.readAllBytes(v.current)));
        }
        try (JsonStore reopened = store(v.dir)) {
            var replay = submit(reopened, v.next, "three");
            assertEquals(Result.Status.SUCCESS, replay.status());
            assertTrue(replay.value().replayed());
            assertEquals(3, replay.value().commitOrdinal());
            assertEquals(3, reopened.open(v.next).value().records("TEST").size());
            assertArrayEquals(prepared.get(), Files.readAllBytes(v.current));
        }
    }

    @Test(timeout=15000) public void persistentBackupDenialLeavesBothVersionsIntactAndOriginalKeyUsableAfterReopen() throws Exception {
        Versions v = new Versions();
        AtomicInteger beforeCurrent = new AtomicInteger();
        try (JsonStore store = store(v.dir, path -> beforeCurrent.incrementAndGet());
             WindowsMoveHold hold = WindowsMoveHold.untilClosed(v.previous, "PREVIOUS")) {
            long start = System.nanoTime();
            var failed = submit(store, v.next, "three");
            long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            hold.assertRefused();
            assertTrue(hold.refusedAttempts() > 1);
            assertEquals(Result.Status.FAILED, failed.status());
            assertEquals("PERSISTENCE_FAILED", failed.code());
            assertEquals(0, beforeCurrent.get());
            assertEquals(Result.Status.NOT_FOUND, store.lookupResult(v.next, original).status());
            assertEquals(2, store.open(v.next).value().baseLast());
            assertArrayEquals(v.one, Files.readAllBytes(v.previous));
            assertArrayEquals(v.two, Files.readAllBytes(v.current));
            System.out.printf("BACKUP_HELD result=%s/%s key=%s refusedAttempts=%d elapsedMs=%d currentMoveHook=%d old=%s current=%s previous=%s D2=2%n",
                    failed.status(), failed.code(), v.next.requestKey(), hold.refusedAttempts(), elapsed, beforeCurrent.get(),
                    sha(v.two), sha(Files.readAllBytes(v.current)), sha(Files.readAllBytes(v.previous)));
        }
        try (JsonStore reopened = store(v.dir)) {
            assertEquals(2, reopened.open(v.next).value().records("TEST").size());
            assertEquals(Result.Status.NOT_FOUND, reopened.lookupResult(v.next, original).status());
            var retried = submit(reopened, v.next, "three");
            assertEquals(Result.Status.SUCCESS, retried.status());
            assertEquals(3, retried.value().commitOrdinal());
            assertArrayEquals(v.two, Files.readAllBytes(v.previous));
            System.out.printf("BACKUP_REOPEN_RETRY key=%s receipt=%s count=%d%n", v.next.requestKey(),
                    retried.value(), reopened.open(v.next).value().records("TEST").size());
        }
    }

    @Test public void recoveryRetriesOnlyTheVerifiedBackupWhilePreservingTheBackupBytes() throws Exception {
        Versions v = new Versions();
        Files.writeString(v.current, "{corrupt current");
        AtomicInteger ready = new AtomicInteger();
        try (WindowsMoveHold hold = WindowsMoveHold.untilRefused(v.current, "RECOVERY");
             JsonStore restored = v.recover(path -> ready.incrementAndGet())) {
            hold.assertRefused();
            assertEquals(1, ready.get());
            v.assertRecovered(restored);
            assertArrayEquals(v.one, Files.readAllBytes(v.previous));
            assertEquals(JsonCodec.tree(Files.readString(v.previous)), JsonCodec.tree(Files.readString(v.current)));
            System.out.printf("RECOVERY_RELEASE opened=true first=%s second=%s originalBackup=%s retainedBackup=%s installed=%s D2=1%n",
                    v.first.requestKey(), v.second.requestKey(), sha(v.one), sha(Files.readAllBytes(v.previous)), sha(Files.readAllBytes(v.current)));
        }
        try (JsonStore reopened = store(v.dir)) { v.assertRecovered(reopened); }
    }

    @Test(timeout=15000) public void exhaustedExplicitRecoveryKeepsCorruptCurrentAndPreviousUntilOperatorRetriesRecovery() throws Exception {
        Versions v = new Versions();
        Files.writeString(v.current, "{corrupt current");
        byte[] original = Files.readAllBytes(v.current);
        try (WindowsMoveHold hold = WindowsMoveHold.untilClosed(v.current, "RECOVERY")) {
            long start = System.nanoTime();
            IOException error = assertThrows(IOException.class, () -> v.recover(path -> {}).close());
            long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            hold.assertRefused();
            assertTrue(error.getMessage().contains("RECOVERY_WRITE_BLOCKED"));
            assertTrue(error.getCause().getMessage().contains("RECOVERY"));
            assertTrue(error.getCause().getCause() instanceof AccessDeniedException);
            assertTrue(hold.refusedAttempts() > 1);
            assertArrayEquals(original, Files.readAllBytes(v.current));
            assertArrayEquals(v.one, Files.readAllBytes(v.previous));
            System.out.printf("RECOVERY_HELD opened=false error=%s cause=%s refusals=%d elapsedMs=%d corrupt=%s current=%s previous=%s%n",
                    error.getMessage(), error.getCause().getCause().getClass().getName(), hold.refusedAttempts(), elapsed,
                    sha(original), sha(Files.readAllBytes(v.current)), sha(Files.readAllBytes(v.previous)));
        }
        assertThrows(IOException.class, () -> store(v.dir).close());
        try (JsonStore restored = v.recover(path -> {})) { v.assertRecovered(restored); }
    }

    @Test(timeout=15000) public void interruptAfterTheWindowsDenialLeavesOldCurrentAndPreservesInterruptStatus() throws Exception {
        Versions v = new Versions();
        try (JsonStore store = store(v.dir);
             WindowsMoveHold hold = WindowsMoveHold.interruptCallerOnRefusal(v.current, "CURRENT")) {
            Result<CommitReceipt> failed;
            boolean interrupted;
            try {
                failed = submit(store, v.next, "three");
            } finally {
                interrupted = Thread.interrupted(); // Capture and clear only for the JUnit worker's cleanup.
            }
            assertTrue("Store returned with the interrupt flag cleared", interrupted);
            hold.assertRefused();
            assertEquals(1, hold.refusedAttempts());
            assertEquals(Result.Status.FAILED, failed.status());
            assertEquals("PERSISTENCE_FAILED", failed.code());
            assertEquals(Result.Status.NOT_FOUND, store.lookupResult(v.next, original).status());
            assertArrayEquals(v.two, Files.readAllBytes(v.current));
            assertEquals(2, store.open(v.next).value().baseLast());
            System.out.printf("CURRENT_INTERRUPTED key=%s result=%s/%s interrupt=%s refusedAttempts=%d D2=2 current=%s%n",
                    v.next.requestKey(), failed.status(), failed.code(), interrupted, hold.refusedAttempts(), sha(v.two));
        }
    }

    @Test public void missingPreparedFileFailsOnFirstRecoveryMoveAndRetainsUnderlyingException() throws Exception {
        Versions v = new Versions();
        IOException error = assertThrows(IOException.class, () -> v.recover(Files::delete).close());
        assertTrue(error.getMessage().contains("RECOVERY_WRITE_BLOCKED"));
        assertTrue(error.getCause().getMessage().contains("RECOVERY"));
        assertTrue(error.getCause().getMessage().contains("attempt=1"));
        assertTrue(error.getCause().getCause() instanceof NoSuchFileException);
        assertArrayEquals(v.two, Files.readAllBytes(v.current));
        assertArrayEquals(v.one, Files.readAllBytes(v.previous));
        System.out.printf("MISSING_PREPARED result=%s diagnostic=%s cause=%s current=%s previous=%s%n",
                error.getMessage(), error.getCause().getMessage(), error.getCause().getCause().getClass().getName(),
                sha(v.two), sha(v.one));
    }

    @Test public void overlayDeduplicatesIdenticalDeltaRejectsConflictingDeltaAndIsImmutable() {
        RecordData one = RecordData.of("TEST","one",Map.of("number",1));
        ChangeSet delta = new ChangeSet.Builder().add(one).add(one).build(); assertEquals(1,delta.inserts().size());
        WorkingCopy wc = new WorkingCopy("wc",0,List.of()); assertEquals(1,wc.overlay(delta).records("TEST").size());
        assertTrue(wc.records("TEST").isEmpty()); one.data().deepCopy(); assertEquals(1,one.data().path("number").asInt());
        try { new ChangeSet.Builder().add(one).add(RecordData.of("TEST","one",Map.of("number",2))); fail(); } catch (IllegalArgumentException expected) { assertEquals("EVENT_CONFLICT",expected.getMessage()); }
    }
    @Test public void canonicalFingerprintSortsPropertiesPreservesArrayOrderAndDecimalValue() {
        BusinessRequest a = new BusinessRequest("{\"b\":[1,2],\"amount\":1.00}");
        BusinessRequest b = new BusinessRequest("{\"amount\":1.0,\"b\":[1,2]}");
        assertEquals(JsonCodec.fingerprint("T","A",a),JsonCodec.fingerprint("T","A",b));
        assertNotEquals(JsonCodec.fingerprint("T","A",a),JsonCodec.fingerprint("T","A",new BusinessRequest("{\"amount\":1,\"b\":[2,1]}")));
    }
}
