package nz.ac.aut.pdc.p2;

import java.sql.Connection;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** The desk must also guard other recoverable payments while one confirmation is in flight. */
public final class GuiPendingPayments {
    private static final String PRODUCT="82000001";

    public static void main(String[] args) {
        GuiDriver.launch(args,(d,stage)->run(d));
    }

    static void run(GuiDriver d) throws Exception {
        d.login("clerk.a");
        d.type("sale.search",PRODUCT);d.click("sale.find");d.type("sale.qty","2");
        d.ui.store().faults(point->{
            if("PARTIAL".equals(point))throw new IllegalStateException("Interrupt two-pack sale before commit");
        });
        try { d.click("sale.confirm"); }
        finally { d.ui.store().faults(null); }
        String rolledBack=d.sourceId(d.read("recovery.target"));
        d.check(d.read("recovery.state").equals("This transaction has not been posted"),
                "Two-pack sale reliably rolled back under its original number "+rolledBack);
        String retryKey;
        long before;
        try(Connection c=Startup.connect(d.db,false)) {
            retryKey=(String)Sql.one(c,"SELECT request_key FROM op_intent WHERE target_id=? AND kind='SALE_CONFIRM'",rolledBack).get("REQUEST_KEY");
            before=Sql.count(c,"SELECT last_ordinal FROM commit_counter");
        }
        try(Store peer=Store.open(d.db)) {
            var actor=peer.login("clerk.a","DemoClerkA26");
            var sales=new Sales(peer);
            String inFlight=peer.number("SALE"),runningKey=Store.key();
            var items=List.of(new Sales.Item("SL-GUARD-PEER",PRODUCT,1));
            var quote=sales.quote(actor,items);
            var prepared=new CountDownLatch(1);
            var release=new CountDownLatch(1);
            peer.faults(point->{
                if("AFTER_PREPARE".equals(point)) {
                    prepared.countDown();
                    try {
                        if(!release.await(60,TimeUnit.SECONDS))throw new AssertionError("Timed out holding the prepared sale");
                    } catch(InterruptedException interrupted) {
                        Thread.currentThread().interrupt();throw new AssertionError(interrupted);
                    }
                }
            });
            var worker=Executors.newSingleThreadExecutor();
            try {
                var running=worker.submit(()->sales.confirm(actor,inFlight,items,quote,true,runningKey));
                d.check(prepared.await(15,TimeUnit.SECONDS),"Peer confirmation reached durable intent under "+inFlight+" / "+runningKey);
                d.click("recovery.scan");
                d.check(d.read("recovery.state").equals("Posting result awaiting confirmation")
                        && d.read("recovery.target").equals(d.visibleId(inFlight)),"Refresh found the real in-flight sale");
                for(String number:List.of("","SALE-999999")) {
                    lookup(d,number);d.click("nav.checkout");
                    d.check(d.edt(()->GuiDriver.find(d.ui,"recovery.target")!=null
                            && GuiDriver.find(d.ui,"sale.search")==null),"Checkout remains locked after looking up ["+number+"]");
                }
                d.click("recovery.scan");lookup(d,d.visibleId(rolledBack));
                d.check(d.read("recovery.state").equals("This transaction has not been posted"),"The other sale can still be checked");
                d.check(d.edt(()->GuiDriver.find(d.ui,"recovery.retry")==null && GuiDriver.find(d.ui,"recovery.resume")==null
                        && GuiDriver.find(d.ui,"recovery.verified")==null),"No posting or resume action on the other sale during the pending confirmation");
                d.shot("other-payment-under-guard");
                account(d,inFlight,runningKey,0,0,before,5);
                account(d,rolledBack,retryKey,0,0,before,5);
                release.countDown();running.get(20,TimeUnit.SECONDS);
                d.click("recovery.scan");lookup(d,d.visibleId(inFlight));
                d.check(d.read("recovery.state").equals("Posted"),"Original in-flight sale now has its receipt");
                account(d,inFlight,runningKey,1,4,before+1,4);
                lookup(d,d.visibleId(rolledBack));d.click("recovery.verified");d.click("recovery.retry");
                d.check(d.read("recovery.state").equals("Posted"),"Second sale became recoverable once the first outcome was known");
                d.click("recovery.check");d.click("recovery.scan");
                account(d,inFlight,runningKey,1,4,before+2,2);
                account(d,rolledBack,retryKey,1,8,before+2,2);
                d.click("nav.checkout");
                d.check(d.edt(()->GuiDriver.find(d.ui,"sale.search")!=null),"Both outcomes known; the actual checkout screen opens");
            } finally {
                release.countDown();worker.shutdownNow();
                worker.awaitTermination(10,TimeUnit.SECONDS);
            }
        }
    }

    private static void lookup(GuiDriver d,String number) throws Exception {
        d.type("recovery.target",number);d.click("recovery.check");
    }

    private static void account(GuiDriver d,String target,String key,int effects,int amount,long ordinal,int shelf) throws Exception {
        try(Connection c=Startup.connect(d.db,false)) {
            long requests=Sql.count(c,"SELECT COUNT(*) FROM op_intent WHERE target_id=? AND request_key=?",target,key);
            long receipts=Sql.count(c,"SELECT COUNT(*) FROM op_result WHERE document_id=? AND request_key=?",target,key);
            long money=Sql.count(c,"SELECT COUNT(*) FROM money_entry WHERE document_id=?",target);
            long paid=Sql.count(c,"SELECT COUNT(*) FROM money_entry WHERE document_id=? AND request_key=? AND amount_signed=?",target,key,amount);
            long moves=Sql.count(c,"SELECT COUNT(*) FROM stock_entry s JOIN doc_line l ON s.source_line_id=l.line_id WHERE l.document_id=?",target);
            long balance=Sql.balance(c,PRODUCT,"S");
            long commit=Sql.count(c,"SELECT last_ordinal FROM commit_counter");
            d.check(requests==1 && receipts==effects && money==effects && paid==effects && moves==effects
                    && balance==shelf && commit==ordinal,"Independent ledger for "+target+" / "+key+" | requests "+requests
                    +" | receipts "+receipts+" | payments "+money+" | matching "+amount+".00 payments "+paid
                    +" | stock entries "+moves+" | shelf "+balance+" | ordinal "+commit);
        }
    }
}
