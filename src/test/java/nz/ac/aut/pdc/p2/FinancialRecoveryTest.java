package nz.ac.aut.pdc.p2;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

/** Exercises coordination across handles and the evidence used to authorize an explicit retry. */
public class FinancialRecoveryTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    private Store first,second;
    private Store.Session a,b,otherA;
    private AfterSale after;
    private final String target="AS-TARGET";
    private final String kind="AFTERSALE_CONFIRM";
    @Before public void open() {
        Path path=temp.getRoot().toPath().resolve("db");
        first=Store.open(path);second=Store.open(path);
        a=first.login("clerk.a","DemoClerkA26");otherA=second.login("clerk.a","DemoClerkA26");
        b=second.login("clerk.b","DemoClerkB26");after=new AfterSale(first);
        after.readOriginal(a,target,"SL-DEMO-01",List.of(),Store.key());
    }
    @After public void close(){if(second!=null)second.close();if(first!=null)first.close();}

    private AfterSale.Input form(String disposition) {
        return new AfterSale.Input(List.of(new AfterSale.Surrender("LINE-IN","SL-DEMO-01","EXCHANGE",1,false,false,"Customer choice",disposition)),
                List.of(new AfterSale.Outgoing("LINE-OUT","82000004",1,null)));
    }
    private AfterSaleFixture.Counter counter(AfterSale.Input input,String key) {
        var manager=first.login("manager.demo","DemoManager26");
        return AfterSaleFixture.counter(after,a,manager,target,1,input,key);
    }
    private String legacyPost(AfterSale.Input input,String key,String replaces) {
        return after.confirm(a,target,1,input,after.preview(a,target,1,input),true,key,replaces);
    }
    private void at(String fault) {
        first.faults(point->{if(point.equals(fault))throw new IllegalStateException("injected "+fault);});
    }

    @Test public void tracedDraftIsNotAnAttemptToCollectMoney() {
        var finance=new Finance(second);
        assertTrue(finance.scan(otherA).isEmpty());
        assertTrue(finance.hasPaymentReference(otherA,kind,target));
        var check=finance.reconcile(otherA,kind,target,null);
        assertEquals("NO_INTENT",check.state());
        assertEquals("DRAFT",check.summary());
        assertNull(check.key());
    }

    @Test public void unpostedHandoffRemainsVerifiableWhenOtherSaleTakesAllUnreservedStock(){
        String key=Store.key();
        var claimed=counter(form("Counter"),key);
        at("PARTIAL");
        assertThrows(IllegalStateException.class,claimed::confirm);
        first.faults(null);
        var finance=new Finance(second);
        assertEquals("UNPOSTED",finance.reconcile(otherA,kind,target,key).state());
        var checkout=new Sales(second);
        var order=List.of(new Sales.Item("OTHER-OUT","82000004",3));
        assertThrows(IllegalArgumentException.class,()->checkout.quote(b,order));
        var available=List.of(new Sales.Item("OTHER-OUT","82000004",2));
        checkout.confirm(b,"SALE-OTHER",available,checkout.quote(b,available),true,Store.key());
        assertEquals(1L,(long)second.read(b,(c,actor)->Sql.balance(c,"82000004","S")));
        assertEquals(0L,(long)second.read(b,(c,actor)->CounterProtection.availableShelf(c,"82000004")));
        long previous=second.read(otherA,(c,actor)->Sql.count(c,"select last_ordinal from commit_counter"));
        var check=finance.reconcile(otherA,kind,target,key);
        assertEquals("UNPOSTED",check.state());
        assertEquals(key,check.handoffKey());
        assertFalse(check.input().isEmpty());
        assertEquals(0L,(long)second.read(otherA,(c,actor)->Sql.count(c,"select count(*) from money_entry where document_id=?",target)));
        assertEquals(previous,(long)second.read(otherA,(c,actor)->Sql.count(c,"select last_ordinal from commit_counter")));
    }

    @Test public void conflictingStoredHandoffEvidenceAllowsOnlyAnotherCheck() throws Exception {
        String key=Store.key();
        var claimed=counter(form("Counter"),key);
        at("PARTIAL");
        assertThrows(IllegalStateException.class,claimed::confirm);
        first.faults(null);
        try(var c=Startup.connect(temp.getRoot().toPath().resolve("db"),false)){
            assertEquals(1,Sql.update(c,"update aftersale_counter_stock set units=2 where document_id=?",target));
            long before=Sql.count(c,"select last_ordinal from commit_counter");
            var check=new Finance(second).reconcile(otherA,kind,target,key);
            assertEquals("PENDING",check.state());
            assertTrue(check.input().isEmpty());
            assertThrows(RuntimeException.class,()->new AfterSale(second).reviseUnposted(otherA,target,key,Store.key()));
            assertEquals(1L,Sql.count(c,"select count(*) from aftersale_counter_claim where document_id=?",target));
            assertEquals(0L,Sql.count(c,"select count(*) from money_entry where document_id=?",target));
            assertEquals(before,Sql.count(c,"select last_ordinal from commit_counter"));
        }
    }

    @Test public void anotherClerkCannotReserveSomebodyElsesDraftWithAnIntent() {
        var input=form("Counter");var quote=after.preview(a,target,1,input);String foreignKey=Store.key();
        assertThrows(SecurityException.class,()->new AfterSale(second).confirm(b,target,1,input,quote,true,foreignKey));
        assertEquals(0L,(long)first.read(a,(c,actor)->Sql.count(c,"SELECT COUNT(*) FROM op_intent WHERE request_key=?",foreignKey)));
        String ownerKey=Store.key();counter(input,ownerKey).confirm();
        assertEquals("POSTED",new Finance(second).reconcile(otherA,kind,target,ownerKey).state());
    }
    private static void await(CountDownLatch gate) {
        try {assertTrue("Timed out",gate.await(12,TimeUnit.SECONDS));}
        catch(InterruptedException e){Thread.currentThread().interrupt();throw new AssertionError(e);}
    }
    @Test public void supersededIntentRemainsLinkedAndCannotCollectTwice() {
        var finance=new Finance(second);
        String k1=Store.key(), k2=Store.key();
        var original=form("交值班店长暂存");AfterSaleFixture.legacyIntent(first,a,target,1,original,k1);
        at("PARTIAL");assertThrows(IllegalStateException.class,()->legacyPost(original,k1,null));
        first.faults(null);
        var pending=finance.reconcile(otherA,kind,target,k1);assertEquals("UNPOSTED",pending.state());
        assertThrows(SecurityException.class,()->finance.reconcile(b,kind,target,k1));
        var changed=form("交回收处登记处理");
        after.submit(a,target,1,changed,after.preview(a,target,1,changed),List.of(),Store.key(),k1);
        assertEquals("REAPPLICATION",finance.reconcile(otherA,kind,target,k1).state());
        assertThrows(IllegalStateException.class,()->after.retry(a,pending.input(),k1));
        var manager=first.login("manager.demo","DemoManager26");
        after.review(manager,target,2,true,"Revised contents checked",Store.key());
        after.beginHandoff(a,target,2,k2,Store.key());
        after.confirm(a,target,2,changed,after.counterPreview(a,target),true,k2);
        var old=finance.reconcile(otherA,kind,target,k1);
        assertEquals("SUPERSEDED",old.state());assertEquals(k2,old.replacement());
        var scan=finance.scan(otherA);
        assertEquals(2,scan.size());
        assertTrue(scan.stream().allMatch(v->target.equals(v.target()) && kind.equals(v.kind()) && v.key()!=null));
        assertThrows(IllegalStateException.class,()->after.retry(a,pending.input(),k1));
        var posted=finance.reconcile(otherA,kind,target,k2);
        assertEquals("POSTED",posted.state());assertTrue(posted.summary().contains("交回收处登记处理"));
        assertEquals(2L,(long)second.read(otherA,(c,actor)->Sql.balance(c,"82000004","S")));
        System.out.printf("Supersession %s -> %s paid %s%n",k1,k2,posted.summary());
    }

    @Test public void dispatchedButUnpreparedConfirmationBlocksNegativeReconciliation() throws Exception {
        var started=new CountDownLatch(1);var proceed=new CountDownLatch(1);
        String key=Store.key();var finance=new Finance(second);
        var claimed=counter(form("Counter"),key);
        first.faults(p->{if(p.equals("BEFORE_INTENT_COMMIT")){started.countDown();await(proceed);}});
        var pool=Executors.newSingleThreadExecutor();
        try {
            var result=pool.submit(()->claimed.confirm());await(started);
            assertEquals("PENDING",finance.reconcile(otherA,kind,target,key).state());
            assertThrows(IllegalStateException.class,()->new AfterSale(second).cancelDraft(otherA,target,1,Store.key()));
            proceed.countDown();result.get(15,TimeUnit.SECONDS);
            assertEquals("POSTED",finance.reconcile(otherA,kind,target,key).state());
        } finally {proceed.countDown();pool.shutdownNow();}
    }

    @Test public void reconciliationHoldingTargetReadsCompletePreConfirmationState() throws Exception {
        var inside=new CountDownLatch(1);var proceed=new CountDownLatch(1);
        var pool=Executors.newFixedThreadPool(2);
        second.faults(point->{if(point.equals("RECONCILE_READ")){inside.countDown();await(proceed);}});
        String key=Store.key();var claimed=counter(form("Counter"),key);
        try {
            var read=pool.submit(()->new Finance(second).reconcile(otherA,kind,target,null));await(inside);
            var dispatch=new CountDownLatch(1);
            var write=pool.submit(()->{dispatch.countDown();return claimed.confirm();});
            await(dispatch);
            assertThrows(TimeoutException.class,()->write.get(150,TimeUnit.MILLISECONDS));
            proceed.countDown();assertEquals("NO_INTENT",read.get(10,TimeUnit.SECONDS).state());write.get(12,TimeUnit.SECONDS);
            assertEquals("POSTED",new Finance(second).reconcile(otherA,kind,target,key).state());
        } finally {proceed.countDown();pool.shutdownNow();}
    }

    @Test public void failedLookupOrInconsistentOriginalEffectsOnlyPermitLookup() {
        String key=Store.key();counter(form("Counter"),key).confirm();
        var finance=new Finance(second);assertEquals("POSTED",finance.reconcile(otherA,kind,target,key).state());
        second.faults(point->{if(point.equals("RECONCILE_READ"))throw new IllegalStateException("injected read failure");});
        assertEquals("PENDING",finance.reconcile(otherA,kind,target,key).state());second.faults(null);
        // Independent, disposable fault fixture. A conflicting money row is deliberately introduced by the test.
        first.transaction(java.sql.Connection.TRANSACTION_SERIALIZABLE,c->Sql.update(c,"UPDATE money_entry SET amount_signed=2.01 WHERE request_key=?",key));
        assertEquals("PENDING",finance.reconcile(otherA,kind,target,key).state());
        assertEquals(1L,(long)first.read(a,(c,actor)->Sql.count(c,"SELECT COUNT(*) FROM money_entry WHERE request_key=?",key)));
    }

    @Test public void cancellationRequiresReliableNegativeEvidenceAndSealsTheRolledBackRequest() {
        String payment=Store.key();
        var input=form("Return desk");AfterSaleFixture.legacyIntent(first,a,target,1,input,payment);
        at("PARTIAL");
        assertThrows(IllegalStateException.class,()->legacyPost(input,payment,null));
        first.faults(null);
        var finance=new Finance(first);
        var before=finance.reconcile(a,kind,target,payment);
        assertEquals("UNPOSTED",before.state());
        at("RECONCILE_READ");
        assertEquals("PENDING",finance.reconcile(a,kind,target,payment).state());
        assertThrows(IllegalStateException.class,()->after.cancelDraft(a,target,1,Store.key()));
        first.faults(null);
        assertEquals(1,after.draft(a,target).version());
        String canonicalHash=Store.digest(before.input());
        first.transaction(java.sql.Connection.TRANSACTION_SERIALIZABLE,c->Sql.update(c,
                "UPDATE op_intent SET content_hash=? WHERE request_key=?","0".repeat(64),payment));
        assertEquals("PENDING",finance.reconcile(a,kind,target,payment).state());
        assertThrows(IllegalArgumentException.class,()->after.cancelDraft(a,target,1,Store.key()));
        first.transaction(java.sql.Connection.TRANSACTION_SERIALIZABLE,c->Sql.update(c,
                "UPDATE op_intent SET content_hash=? WHERE request_key=?",canonicalHash,payment));
        String cancel=Store.key();String original=after.cancelDraft(a,target,1,cancel);
        assertEquals(original,after.cancelDraft(a,target,1,cancel));
        assertEquals("CANCELLED",finance.reconcile(a,kind,target,null).state());
        assertEquals("CANCELLED",finance.reconcile(a,kind,target,payment).state());
        assertThrows(SecurityException.class,()->finance.reconcile(b,kind,target,payment));
        assertThrows(IllegalStateException.class,()->after.retry(a,before.input(),payment));
        assertEquals(0L,(long)first.read(a,(c,actor)->Sql.count(c,"SELECT COUNT(*) FROM op_result WHERE request_key=?",payment)));
        first.transaction(java.sql.Connection.TRANSACTION_SERIALIZABLE,c->Sql.update(c,
                "UPDATE document SET status='DRAFT' WHERE document_id=?",target));
        assertEquals("PENDING",finance.reconcile(a,kind,target,payment).state());
        assertThrows(IllegalStateException.class,()->after.retry(a,before.input(),payment));
        first.transaction(java.sql.Connection.TRANSACTION_SERIALIZABLE,c->Sql.update(c,
                "UPDATE document SET status='CANCELLED' WHERE document_id=?",target));
        // Contradictory cancellation evidence also takes precedence over the terminal header.
        first.transaction(java.sql.Connection.TRANSACTION_SERIALIZABLE,c->Sql.update(c,
                "UPDATE op_result SET receipt_snapshot=? WHERE request_key=?","{}",cancel));
        assertEquals("PENDING",finance.reconcile(a,kind,target,payment).state());
    }
}
