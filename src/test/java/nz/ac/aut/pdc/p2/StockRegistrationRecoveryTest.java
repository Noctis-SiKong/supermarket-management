package nz.ac.aut.pdc.p2;

import java.nio.file.Path;
import java.sql.Connection;
import java.util.List;
import java.util.concurrent.*;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;
import static nz.ac.aut.pdc.p2.StockRegistrations.*;

public class StockRegistrationRecoveryTest {
    @Rule public TemporaryFolder folder=new TemporaryFolder();
    private static final String ITEM="82000001";

    private static Store.Session manager(Store store){return store.login("manager.demo","DemoManager26");}
    private Path fixture(Kind kind){return folder.getRoot().toPath().resolve(kind.name());}
    private static Operation operation(Kind kind,String target,String key){
        return kind==Kind.OPENING?opening(target,key,new Inventory.StockForm(ITEM,"W",3,"Physical count")):
            loss(target,key,new Loss.Form(ITEM,"W",2,"Torn wrapper","Held for disposal",true));
    }
    private static String confirm(Store store,Store.Session s,Operation op){
        return op.kind()==Kind.OPENING?new Inventory(store).opening(s,op.key(),op.target(),op.opening()):
                new Loss(store).record(s,op.key(),op.target(),op.loss());
    }
    private static void fault(Store db,String point){
        db.faults(hit->{if(point.equals(hit))throw new IllegalStateException(point);});
    }
    private static void ledger(Store db,Store.Session s,Operation op,int done,long w,long shelf,long ordinal){
        db.read(s,(c,a)->{
            assertEquals(done,Sql.count(c,"SELECT COUNT(*) FROM document WHERE document_id=?",op.target()));
            assertEquals(done,Sql.count(c,"SELECT COUNT(*) FROM doc_line WHERE document_id=?",op.target()));
            assertEquals(done,Sql.count(c,"SELECT COUNT(*) FROM doc_event WHERE document_id=? AND version=1",op.target()));
            assertEquals(done,Sql.count(c,"SELECT COUNT(*) FROM op_result WHERE request_key=? AND document_id=?",op.key(),op.target()));
            assertEquals(done,Sql.count(c,"SELECT COUNT(*) FROM stock_entry WHERE source_line_id=?",lineId(op.key())));
            assertEquals(op.kind()==Kind.LOSS_RECORD?done:0,Sql.count(c,"SELECT COUNT(*) FROM loss_record WHERE loss_id=?",op.target()));
            assertEquals(0,Sql.count(c,"SELECT COUNT(*) FROM money_entry WHERE request_key=? OR document_id=?",op.key(),op.target()));
            assertEquals(w,Sql.balance(c,ITEM,"W"));assertEquals(shelf,Sql.balance(c,ITEM,"S"));
            assertEquals(ordinal,Sql.count(c,"SELECT last_ordinal FROM commit_counter"));
            return null;
        });
    }

    @Test public void lostResponseIsFoundByActorAfterReopenAndOriginalBalancesSurviveAnotherIdenticalRegistration(){
        for(Kind kind:Kind.values()){
            var op=operation(kind,"REG-FIRST",Store.key());
            long warehouse=10+op.delta();
            try(var db=Store.open(fixture(kind))){
                var user=manager(db);fault(db,"AFTER_COMMIT");
                assertThrows(IllegalStateException.class,()->confirm(db,user,op));
                ledger(db,user,op,1,warehouse,5,4);
                fault(db,"STOCK_REGISTRATION_LOOKUP");
                assertEquals(State.UNKNOWN,new StockRegistrations(db).lookup(user,kind,op.target(),op).state());
                ledger(db,user,op,1,warehouse,5,4);
            }
            try(var db=Store.open(fixture(kind))){
                var user=manager(db);var registrations=new StockRegistrations(db);
                assertEquals(List.of(op.target()),registrations.recent(user,kind));
                var first=registrations.lookup(user,kind,registrations.recent(user,kind).get(0),null);
                assertEquals(State.POSTED,first.state());assertEquals(op,first.operation());
                assertEquals(new StockRegistrations.Receipt(lineId(op.key()),"manager.demo",warehouse,5,4),first.receipt());
                confirm(db,user,op);
                ledger(db,user,op,1,warehouse,5,4);
                var next=operation(kind,"REG-SECOND",Store.key());confirm(db,user,next);
                ledger(db,user,next,1,warehouse+op.delta(),5,5);
                assertEquals(first,registrations.lookup(user,kind,op.target(),op));
            }
        }
    }

    @Test public void rolledBackBusinessAllowsOriginalInputAndKeyOnlyAndStockIsRevalidatedOnRetry(){
        for(Kind kind:Kind.values()){
            var op=operation(kind,"REG-RETRY",Store.key());
            try(var db=Store.open(fixture(kind))){
                var user=manager(db);fault(db,"BEFORE_BUSINESS_COMMIT");
                assertThrows(IllegalStateException.class,()->confirm(db,user,op));
                ledger(db,user,op,0,10,5,3);
            }
            try(var db=Store.open(fixture(kind))){
                var user=manager(db);var registrations=new StockRegistrations(db);
                assertEquals(State.ROLLED_BACK,registrations.lookup(user,kind,op.target(),op).state());
                assertThrows(IllegalStateException.class,()->confirm(db,user,operation(kind,op.target(),Store.key())));
                Operation changed=kind==Kind.OPENING?opening(op.target(),op.key(),new Inventory.StockForm(ITEM,"W",4,"Physical count")):
                    loss(op.target(),op.key(),new Loss.Form(ITEM,"W",3,"Torn wrapper","Held for disposal",true));
                assertEquals(State.UNKNOWN,registrations.lookup(user,kind,op.target(),changed).state());
                assertThrows(IllegalArgumentException.class,()->confirm(db,user,changed));
                ledger(db,user,op,0,10,5,3);
                if(kind==Kind.LOSS_RECORD){
                    new Loss(db).record(user,Store.key(),"LOSS-OTHER",new Loss.Form(ITEM,"W",9,"Flood","Destroyed",false));
                    assertThrows(IllegalArgumentException.class,()->confirm(db,user,op));
                    ledger(db,user,op,0,1,5,4);
                    new Inventory(db).opening(user,Store.key(),"OPEN-REPLENISH",new Inventory.StockForm(ITEM,"W",9,"Count"));
                }
                confirm(db,user,op);
                assertEquals(State.POSTED,registrations.lookup(user,kind,op.target(),op).state());
                ledger(db,user,op,1,10+op.delta(),5,kind==Kind.OPENING?4:6);
            }
        }
    }

    @Test public void preparedIntentWithoutRollbackProofRemainsQueryOnlyIncludingAfterASecondInterruptedAttempt(){
        for(Kind kind:Kind.values()){
            var op=operation(kind,"REG-PREPARED",Store.key());
            try(var db=Store.open(fixture(kind))){
                var user=manager(db);fault(db,"BEFORE_BUSINESS_COMMIT");
                assertThrows(IllegalStateException.class,()->confirm(db,user,op));
                assertEquals(State.ROLLED_BACK,new StockRegistrations(db).lookup(user,kind,op.target(),op).state());
                fault(db,"AFTER_PREPARE");
                assertThrows(IllegalStateException.class,()->confirm(db,user,op));
            }
            try(var db=Store.open(fixture(kind))){
                var user=manager(db);var registrations=new StockRegistrations(db);
                assertEquals(List.of(op.target()),registrations.recent(user,kind));
                assertEquals(State.UNKNOWN,registrations.lookup(user,kind,op.target(),op).state());
                assertThrows(IllegalStateException.class,()->confirm(db,user,op));
                ledger(db,user,op,0,10,5,3);
            }
        }
    }

    @Test public void competingSenderCannotQueueARetryAndLookupRemainsUnknownUntilFirstTransactionFinishes() throws Exception {
        for(Kind kind:Kind.values()){
            var op=operation(kind,"REG-SENDING",Store.key());
            try(var first=Store.open(fixture(kind));var second=Store.open(fixture(kind))){
                var user=manager(first);var observer=manager(second);
                var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
                first.faults(point->{if(point.equals("BEFORE_BUSINESS_COMMIT")){
                    entered.countDown();
                    try {if(!release.await(20,TimeUnit.SECONDS))throw new AssertionError("Posting gate timed out");}
                    catch(InterruptedException e){Thread.currentThread().interrupt();throw new AssertionError(e);}
                }});
                var pool=Executors.newSingleThreadExecutor();
                try{
                    var sender=pool.submit(()->confirm(first,user,op));
                    assertTrue(entered.await(20,TimeUnit.SECONDS));
                    assertEquals(State.UNKNOWN,new StockRegistrations(second).lookup(observer,kind,op.target(),op).state());
                    assertThrows(IllegalStateException.class,()->confirm(second,observer,op));
                    release.countDown();sender.get(20,TimeUnit.SECONDS);
                    ledger(second,observer,op,1,10+op.delta(),5,4);
                }finally{release.countDown();pool.shutdownNow();}
            }
        }
    }

    @Test public void openingOnShelfIsReadOnlyAtPreviewAndRecoveryRespectsRoleAndOriginalActor(){
        try(var db=Store.open(fixture(Kind.OPENING))){
            var manager=manager(db);var admin=db.login("admin.demo","DemoAdmin26");var clerk=db.login("clerk.a","DemoClerkA26");
            var op=opening("OPEN-SHELF",Store.key(),new Inventory.StockForm(ITEM,"S",3,"Shelf count"));
            var registrations=new StockRegistrations(db);
            assertEquals(8,new Inventory(db).previewOpening(admin,op.opening()).shelfAfter());
            ledger(db,manager,op,0,10,5,3);
            assertThrows(SecurityException.class,()->confirm(db,clerk,op));
            assertThrows(SecurityException.class,()->registrations.recent(clerk,op.kind()));
            var loss=operation(Kind.LOSS_RECORD,"LOSS-ROLE",Store.key());
            assertThrows(SecurityException.class,()->confirm(db,admin,loss));
            assertThrows(SecurityException.class,()->confirm(db,clerk,loss));
            assertEquals(0L,(long)db.read(manager,(c,a)->Sql.count(c,"SELECT COUNT(*) FROM op_intent WHERE request_key IN (?,?)",op.key(),loss.key())));
            confirm(db,admin,op);
            assertEquals(List.of(),registrations.recent(manager,op.kind()));
            assertThrows(SecurityException.class,()->registrations.lookup(manager,op.kind(),op.target(),null));
            assertEquals(State.POSTED,registrations.lookup(admin,op.kind(),op.target(),op).state());
            ledger(db,admin,op,1,10,8,4);
        }
    }

    @Test public void inconsistentSourceLedgerDisablesReplayEvenWhenReceiptAndEventAgree(){
        for(Kind kind:Kind.values()){
            var op=operation(kind,"REG-CHECK",Store.key());
            try(var db=Store.open(fixture(kind))){
                var user=manager(db);confirm(db,user,op);
                db.transaction(Connection.TRANSACTION_SERIALIZABLE,c->Sql.update(c,
                        "UPDATE stock_entry SET quantity_delta=? WHERE source_line_id=?",op.delta()*2,lineId(op.key())));
                assertEquals(State.UNKNOWN,new StockRegistrations(db).lookup(user,kind,op.target(),op).state());
                assertThrows(IllegalStateException.class,()->confirm(db,user,op));
                ledger(db,user,op,1,10+op.delta()*2,5,4);
            }
        }
    }
}
