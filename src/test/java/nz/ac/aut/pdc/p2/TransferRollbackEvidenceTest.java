package nz.ac.aut.pdc.p2;

import java.nio.file.Path;
import java.sql.Connection;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class TransferRollbackEvidenceTest {
    @Rule public TemporaryFolder folder=new TemporaryFolder();
    private static final String ITEM="82000001";
    private static Transfers.Operation operation(String target) {
        var line=new Transfers.Line("L-"+target,ITEM,3);
        return new Transfers.Operation(target,Store.key(),new Transfers.Form(List.of(line)),null);
    }
    private static Store.Session clerk(Store store){return store.login("clerk.a","DemoClerkA26");}
    private static void failAt(Store db,String point) {
        db.faults(check->{if(check.equals(point))throw new IllegalStateException(point);});
    }
    private static void balances(Store db,Store.Session user,long w,long s,long ordinal){
        assertEquals(List.of(w,s,ordinal),db.read(user,(c,a)->List.of(Sql.balance(c,ITEM,"W"),
                Sql.balance(c,ITEM,"S"),Sql.count(c,"SELECT last_ordinal FROM commit_counter"))));
    }
    private static String intent(Store db,Store.Session user,String key) {
        return db.read(user,(c,a)->(String)Sql.one(c,"SELECT canonical_input FROM op_intent WHERE request_key=?",key).get("CANONICAL_INPUT"));
    }
    @Test public void absentOrPreparedIntentNeverProvesBusinessRollback() {
        for(String point:List.of("BEFORE_INTENT_COMMIT","AFTER_PREPARE")){
            Path dir=folder.getRoot().toPath().resolve(point);var op=operation("TR-INTERRUPTED");
            try(var db=Store.open(dir)){
                var user=clerk(db);var transfers=new Transfers(db);failAt(db,point);
                assertThrows(IllegalStateException.class,()->transfers.confirm(user,op));
                db.faults(null);
                assertEquals(Transfers.State.UNKNOWN,transfers.lookup(user,op.target(),op).state());
                assertEquals(point.equals("BEFORE_INTENT_COMMIT"),intent(db,user,op.key())==null);
                balances(db,user,10,5,3);
            }
            try(var db=Store.open(dir)){
                var user=clerk(db);var transfers=new Transfers(db);
                assertEquals(Transfers.State.UNKNOWN,transfers.lookup(user,op.target(),op).state());
                if(point.equals("AFTER_PREPARE"))
                    assertThrows(IllegalStateException.class,()->transfers.confirm(user,op));
                balances(db,user,10,5,3);
                System.out.println(point+" target="+op.target()+" key="+op.key()+" lookup=UNKNOWN before and after reopen; W/S=10/5 D2=3");
            }
        }
    }
    @Test public void actualRollbackSurvivesReopenAndItsEvidenceIsConsumedAtRetry() {
        Path dir=folder.getRoot().toPath().resolve("rollback");var op=operation("TR-ROLLED-BACK");
        try(var db=Store.open(dir)){
            var user=clerk(db);failAt(db,"TRANSFER_BEFORE_SHELF");
            assertThrows(IllegalStateException.class,()->new Transfers(db).confirm(user,op));
            balances(db,user,10,5,3);
        }
        try(var db=Store.open(dir)){
            var user=clerk(db);var transfers=new Transfers(db);
            assertEquals(Transfers.State.ROLLED_BACK,transfers.lookup(user,op.target(),op).state());
            failAt(db,"AFTER_PREPARE");
            assertThrows(IllegalStateException.class,()->transfers.confirm(user,op));db.faults(null);
            assertEquals(Transfers.State.UNKNOWN,transfers.lookup(user,op.target(),op).state());
            assertThrows(IllegalStateException.class,()->transfers.confirm(user,op));balances(db,user,10,5,3);
            System.out.println("Original "+op.key()+" rollback verified after reopen; interruption before retry dispatched clears permission; W/S=10/5 D2=3");
        }
    }
    @Test public void versionTwoUpgradePreservesPostedReceiptAndLeavesLegacyUnprovenRequestsUnknown() {
        Path dir=folder.getRoot().toPath().resolve("upgrade");var posted=operation("TR-POSTED");var interrupted=operation("TR-PREPARED");
        String receipt,postedInput,preparedInput;
        try(var db=Store.open(dir)){
            var user=clerk(db);var transfers=new Transfers(db);
            receipt=transfers.confirm(user,posted);failAt(db,"AFTER_PREPARE");
            assertThrows(IllegalStateException.class,()->transfers.confirm(user,interrupted));
            db.faults(null);postedInput=intent(db,user,posted.key());preparedInput=intent(db,user,interrupted.key());
            db.transaction(Connection.TRANSACTION_SERIALIZABLE,c->{
                SchemaUpgradeTest.removePracticeSchema(c);
                Sql.update(c,"DROP TABLE document_number");
                Sql.update(c,"ALTER TABLE op_intent DROP COLUMN transfer_rolled_back_at RESTRICT");
                return Sql.update(c,"UPDATE seed_state SET schema_version=2 WHERE singleton_id=1");
            });
        }
        try(var db=Store.open(dir)){
            var user=clerk(db);var transfers=new Transfers(db);
            assertEquals(5L,(long)db.read(user,(c,a)->Sql.count(c,"SELECT schema_version FROM seed_state")));
            assertEquals(postedInput,intent(db,user,posted.key()));assertEquals(preparedInput,intent(db,user,interrupted.key()));
            assertEquals(Transfers.State.UNKNOWN,transfers.lookup(user,interrupted.target(),null).state());
            assertEquals(Transfers.State.POSTED,transfers.lookup(user,posted.target(),null).state());
            assertEquals(receipt,transfers.confirm(user,posted));balances(db,user,7,8,4);
            System.out.println("v2 -> v3 posted="+posted.key()+" prepared="+interrupted.key()+"; both inputs, original receipt, W/S=7/8 D2=4 preserved");
        }
    }
}
