package nz.ac.aut.pdc.p2;

import java.nio.file.Path;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

/** A manager's reversal invalidates the administrator's previously previewed correction. */
public class LossCorrectionAuditTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    private static final String ITEM="82000001",LOSS="LOSS-AUDIT",ADJUST="CORR-AUDIT",UNDO="REV-AUDIT";

    private static List<Long> counts(Store store,Store.Session user) {
        return store.read(user,(c,a)->List.of(Sql.count(c,"SELECT last_ordinal FROM commit_counter"),
                Sql.count(c,"SELECT COUNT(*) FROM loss_correction"),Sql.count(c,"SELECT COUNT(*) FROM stock_entry"),
                Sql.balance(c,ITEM,"W"),Sql.balance(c,ITEM,"S")));
    }
    @Test public void dispositionAddsNoSecondStockIssueAndVoidingTheOriginalRejectsAPreviewedCorrection() {
        Path dir = temp.getRoot().toPath().resolve("store");
        try (Store store = Store.open(dir); Store other = Store.open(dir)) {
            var manager = store.login("manager.demo", "DemoManager26");
            var admin = other.login("admin.demo", "DemoAdmin26");
            var losses = new Loss(store);
            var edits = new Loss(other);
            String registrationKey = Store.key();
            losses.record(manager, registrationKey, LOSS, new Loss.Form(ITEM, "W", 2, "Torn packs", "Hold for disposal", true));
            var recorded = counts(store, manager);
            var original = losses.open(manager, LOSS);
            String dispositionKey = Store.key();
            losses.dispose(manager, dispositionKey, LOSS, original.version(), "Recycled");
            var disposed = counts(store, manager);
            assertEquals(recorded.get(0) + 1, disposed.get(0).longValue());
            assertEquals(recorded.subList(1, 5), disposed.subList(1, 5));
            assertEquals(List.of(8L, 5L), disposed.subList(3, 5));

            var effective = edits.open(admin, LOSS);
            assertEquals("Recycled", effective.disposition());
            var stale = new Loss.Correction(LOSS, effective.version(), "W", 1, "Second count", "Recycled");
            assertEquals(1, edits.previewCorrection(admin, stale).warehouseDelta());
            var reversals = new Reversal(store);
            var plan = reversals.preview(manager, LOSS);
            assertTrue(plan.obstacles().isEmpty());
            String reversalKey = Store.key();
            reversals.confirm(manager, reversalKey, UNDO, LOSS, plan.version(), "Loss registered in error");
            var reversed = counts(store, manager);
            assertEquals(List.of(10L, 5L), reversed.subList(3, 5));
            assertEquals(disposed.get(2) + 1, reversed.get(2).longValue());

            String refusedKey = Store.key();
            assertThrows(IllegalArgumentException.class, () -> edits.previewCorrection(admin, stale));
            assertThrows(IllegalArgumentException.class, () -> edits.correct(admin, refusedKey, ADJUST, stale));
            assertEquals(reversed, counts(store, manager));
            store.read(manager, (connection, actor) -> {
                assertEquals(0, Sql.count(connection, "SELECT COUNT(*) FROM op_result WHERE request_key=?", refusedKey));
                assertEquals(0, Sql.count(connection, "SELECT COUNT(*) FROM document WHERE document_id=?", ADJUST));
                assertEquals(1, Sql.count(connection, "SELECT COUNT(*) FROM doc_event WHERE document_id=? AND action='DISPOSE'", LOSS));
                return null;
            });
            System.out.printf("Original loss %s request %s; disposal %s; reversal %s request %s; refused correction %s. " +
                    "Snapshots [ordinal,corrections,stock rows,W,S]: registered=%s disposed=%s reversed=%s after refusal=%s%n",
                    LOSS, registrationKey, dispositionKey, UNDO, reversalKey, refusedKey, recorded, disposed, reversed, counts(store, manager));
        }
    }
    @Test public void reversingAnEffectiveCorrectionRejectsAnOldDispositionEditAndKeepsItsLineage()throws Exception {
        Path dir=temp.getRoot().toPath().resolve("store");
        String recordKey=Store.key(),correctKey=Store.key(),reverseKey=Store.key(),staleKey=Store.key(),newKey=Store.key();
        try(Store store=Store.open(dir);Store alternate=Store.open(dir)){
            var mgr=store.login("manager.demo","DemoManager26");var admin=alternate.login("admin.demo","DemoAdmin26");
            var manager=new Loss(store);var edits=new Loss(alternate);
            assertEquals(10L,(long)counts(store,mgr).get(3));
            manager.record(mgr,recordKey,LOSS,new Loss.Form(ITEM,"W",2,"Torn packs","Recycling",false));
            assertEquals(8L,(long)counts(store,mgr).get(3));
            var registered=edits.open(admin,LOSS);
            edits.correct(admin,correctKey,ADJUST,new Loss.Correction(LOSS,registered.version(),"W",1,"Recount","Recycling"));
            var earlier=edits.open(admin,LOSS);
            var oldEdit=new Loss.Correction(LOSS,earlier.version(),"W",earlier.quantity(),"Update destination","Bin B");
            assertEquals(1,earlier.quantity());assertEquals(9L,(long)counts(store,mgr).get(3));
            assertEquals(0,edits.previewCorrection(admin,oldEdit).warehouseDelta());
            var undo=new Reversal(store);var plan=undo.preview(mgr,ADJUST);assertTrue(plan.obstacles().isEmpty());
            undo.confirm(mgr,reverseKey,UNDO,ADJUST,plan.version(),"Second count verified two losses");
            var after=counts(store,mgr);
            assertEquals(8L,(long)after.get(3));assertEquals(5L,(long)after.get(4));
            assertThrows(IllegalArgumentException.class,()->edits.previewCorrection(admin,oldEdit));
            var rejected=assertThrows(IllegalArgumentException.class,()->edits.correct(admin,staleKey,"CORR-STALE",oldEdit));
            assertTrue(rejected.getMessage().contains("Reopen"));
            assertEquals(after,counts(store,mgr));
            var fresh=edits.open(admin,LOSS);
            assertEquals(2,fresh.quantity());assertTrue(fresh.version()>earlier.version());
            var corrected=new Loss.Correction(LOSS,fresh.version(),fresh.position(),fresh.quantity(),"Update destination","Bin B");
            var difference=edits.previewCorrection(admin,corrected);
            assertEquals(0,difference.warehouseDelta());assertEquals(0,difference.shelfDelta());
            edits.correct(admin,newKey,"CORR-NOTE",corrected);
            assertEquals(List.of(after.get(0)+1,after.get(1)+1,after.get(2),8L,5L),counts(store,mgr));
            System.out.printf("Loss audit store=%s manager=%s admin=%s loss=%s key=%s correction=%s key=%s reversal=%s key=%s staleKey=%s noteKey=%s W=10->8->9->8->8, S=5; old version %d current %d. Before/after rejected action %s. %s%n",
                    dir,"manager.demo","admin.demo",LOSS,recordKey,ADJUST,correctKey,UNDO,reverseKey,staleKey,newKey,earlier.version(),fresh.version(),after,rejected.getMessage());
        }
        try(Store reopened=Store.open(dir)){
            var mgr=reopened.login("manager.demo","DemoManager26");var loss=new Loss(reopened).open(mgr,LOSS);
            var history=new History(reopened);
            assertEquals(2,loss.quantity());assertEquals("Bin B",loss.disposition());
            assertEquals("manager.demo",history.detail(mgr,LOSS).header().get("CREATED_BY"));
            assertEquals("admin.demo",history.detail(mgr,ADJUST).header().get("CONFIRMED_BY"));
            assertEquals(UNDO,history.detail(mgr,ADJUST).header().get("REVERSED_BY"));
            assertEquals(ADJUST,history.detail(mgr,UNDO).header().get("TARGET_DOCUMENT_ID"));
            assertEquals("manager.demo",history.detail(mgr,UNDO).header().get("AUTHORIZED_BY"));
            var event=history.detail(mgr,LOSS).events().stream().filter(e->"CORRECTION_REVERSED".equals(e.get("ACTION"))).findFirst().orElseThrow();
            assertEquals("manager.demo",event.get("ACTOR_ID"));
            var details=Store.JSON.readTree((String)event.get("DETAIL_SNAPSHOT"));
            assertEquals(ADJUST,details.path("correction").asText());assertEquals(UNDO,details.path("reversal").asText());
            System.out.println("Reopened effective loss "+loss+"; reversal "+details+" by "+event.get("ACTOR_ID"));
        }
    }
}
