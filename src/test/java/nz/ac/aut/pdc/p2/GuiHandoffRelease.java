package nz.ac.aut.pdc.p2;

import java.awt.Frame;
import java.awt.event.WindowEvent;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Two JVM stages per store. Assertions pair the visible recovery actions with an independent JDBC connection. */
public final class GuiHandoffRelease {
    private static final String CUP="82000004", ORIGINAL="SL-DEMO-01", OP="AFTERSALE_CONFIRM";
    private final GuiDriver d;
    private String id,claim;
    private GuiHandoffRelease(GuiDriver d){this.d=d;}

    public static void main(String[] args) {
        GuiDriver.launch(args,(driver,stage)->{
            var route=new GuiHandoffRelease(driver);
            String[] parts=stage.split("-",2);
            if(parts.length!=2 || !Set.of("unused","rollback","lost","delivered","known-delivered","unknown","race").contains(parts[1]))
                throw new IllegalArgumentException(stage);
            if(parts[0].equals("prepare"))route.prepare(parts[1]);
            else if(parts[0].equals("reopen"))route.reopen(parts[1]);
            else throw new IllegalArgumentException(stage);
        });
    }

    private record Ledger(String state,long version,long claims,long heldStock,long heldUnits,BigDecimal heldAmount,
                          long payments,BigDecimal cash,long units,BigDecimal redeemed,long losses,long moves,long receipts,
                          long shelf,long originalWarehouse,long originalShelf,long d2) {}
    private Ledger ledger(String label)throws Exception{
        try(Connection c=Startup.connect(d.db,false)){
            c.setReadOnly(true);c.setAutoCommit(false);c.setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE);
            var head=Sql.one(c,"select status,version from document where document_id=?",id);
            var held=Sql.one(c,"select coalesce(sum(units),0) as units,coalesce(sum(amount),0.00) as amount from aftersale_counter_quota where document_id=?",id);
            var used=Sql.one(c,"select coalesce(sum(l.quantity),0) as units,coalesce(sum(r.amount),0.00) as amount from redemption r join doc_line l on l.line_id=r.source_line_id where r.aftersale_id=? and r.effect='CONSUME'",id);
            var currency=Sql.one(c,"select count(*) as n,coalesce(sum(amount_signed),0.00) as cash from money_entry where document_id=?",id);
            var value=new Ledger((String)head.get("STATUS"),((Number)head.get("VERSION")).longValue(),
                    Sql.count(c,"select count(*) from aftersale_counter_claim where document_id=?",id),
                    Sql.count(c,"select coalesce(sum(units),0) from aftersale_counter_stock where document_id=?",id),
                    ((Number)held.get("UNITS")).longValue(),(BigDecimal)held.get("AMOUNT"),
                    ((Number)currency.get("N")).longValue(),(BigDecimal)currency.get("CASH"),((Number)used.get("UNITS")).longValue(),(BigDecimal)used.get("AMOUNT"),
                    Sql.count(c,"select count(*) from loss_record r join doc_line l on l.line_id=r.source_line_id where l.document_id=?",id),
                    Sql.count(c,"select count(*) from stock_entry e join doc_line l on e.source_line_id=l.line_id where l.document_id=?",id),
                    Sql.count(c,"select count(*) from op_result r join op_intent i on i.request_key=r.request_key where r.document_id=? and i.kind='AFTERSALE_CONFIRM'",id),
                    Sql.balance(c,CUP,"S"),Sql.balance(c,"82000003","W"),Sql.balance(c,"82000003","S"),Sql.count(c,"select last_ordinal from commit_counter"));
            var requests=Sql.rows(c,"select i.kind,i.request_key,r.commit_ordinal,i.superseded_by from op_intent i left join op_result r on i.request_key=r.request_key where i.target_id=? order by i.created_at",id);
            var events=Sql.rows(c,"select action,actor_id,detail_snapshot from doc_event where document_id=? and action in ('COUNTER_HANDOFF','COUNTER_RECONCILED','HANDOFF_RELEASED','APPLICATION_REVISE') order by version",id);
            c.commit();d.log(label+" · "+id+" / "+ORIGINAL+" / "+CUP+" / original claim "+claim+" | "+value+" | requests "+requests+" | audit "+events);return value;
        }
    }
    private void unposted(String label,String expected,int holds)throws Exception{
        var l=ledger(label);
        d.check(l.state().equals(expected) && l.claims()==holds && l.heldStock()==holds && l.heldUnits()==holds
                && l.heldAmount().compareTo(BigDecimal.valueOf(8L*holds))==0
                && l.payments()==0 && l.units()==0 && l.redeemed().signum()==0 && l.cash().signum()==0 && l.losses()==0
                && l.moves()==0 && l.receipts()==0 && l.shelf()==3 && l.originalWarehouse()==0 && l.originalShelf()==2,
                label+" | original sale two units / 16.00 unchanged; settlement has zero effects");
    }
    private void posted(String label,int amount)throws Exception{
        var l=ledger(label);
        d.check("CONFIRMED".equals(l.state()) && l.claims()==0 && l.heldStock()==0 && l.heldUnits()==0
                && l.payments()==1 && l.cash().compareTo(BigDecimal.valueOf(amount))==0 && l.units()==1
                && l.redeemed().compareTo(BigDecimal.valueOf(8))==0 && l.losses()==1 && l.moves()==1 && l.receipts()==1
                && l.shelf()==2 && l.originalWarehouse()==0 && l.originalShelf()==2,label+" | one actual settlement, unchanged returned-item warehouse/shelf");
    }
    private Path handoverFile(){return d.db.resolveSibling(d.db.getFileName()+"-original-handover.txt");}
    private boolean visible(String control)throws Exception{return d.edt(()->GuiDriver.find(d.ui,control)!=null);}
    private void application()throws Exception{
        d.click("nav.after");d.tab("after.tabs",2);d.type("after.application.number",id);d.click("after.application.open");
    }
    private void query()throws Exception{
        d.click("nav.recovery");d.combo("recovery.kind",OP);d.type("recovery.target",id);d.click("recovery.check");
    }
    private Desktop second(String account)throws Exception{
        Desktop first=d.ui;
        Desktop.main(new String[]{"--db",d.db.toString()});
        d.ui=d.edt(()->{for(Frame frame:Frame.getFrames())if(frame instanceof Desktop other && other!=first && other.isShowing())return other;
            throw new AssertionError("Second window unavailable");});
        d.login(account);return first;
    }
    private void closeSecond(Desktop first)throws Exception{
        var second=d.ui;
        d.edt(()->{second.dispatchEvent(new WindowEvent(second,WindowEvent.WINDOW_CLOSING));return null;});d.ui=first;
    }
    private void reprice()throws Exception{
        var clerk=second("manager.demo");
        try{
            d.click("nav.inventory");d.tab("inventory.tabs",2);d.type("product.search",CUP);d.click("product.find");
            d.row("product.results",0);d.click("product.load");d.type("product.price","11.00");d.click("product.save");
            try(Connection c=Startup.connect(d.db,false)){
                d.check(Sql.count(c,"select count(*) from product where barcode=? and selling_price=11",CUP)==1,
                        "Separate manager session changed only the current replacement price to 11.00");
            }
        }finally{closeSecond(clerk);}
    }
    private void prepare(String branch)throws Exception{
        d.login("clerk.a");var store=d.ui.store();var a=d.ui.session();var svc=d.ui.after;
        id=store.number("AS");
        svc.readOriginal(a,id,ORIGINAL,List.of(),Store.key());
        var input=new AfterSale.Input(List.of(new AfterSale.Surrender(store.number("AL"),ORIGINAL,"EXCHANGE",1,false,false,"Customer exchange","Return desk")),
                List.of(new AfterSale.Outgoing(store.number("AL"),CUP,1,null)));
        var manager=store.login("manager.demo","DemoManager26");
        try{AfterSaleFixture.approve(svc,a,manager,id,1,input);}finally{store.logout(manager);}
        unposted("Before the original counter handover","APPROVED",0);
        application();d.click("after.application.begin");GuiAfterSaleHandoff.awaitClaim(d);
        try(Connection c=Startup.connect(d.db,false)){
            claim=(String)Sql.one(c,"select handoff_key from aftersale_application where document_id=? and application_version=2",id).get("HANDOFF_KEY");
        }
        Files.writeString(handoverFile(),id+"\n"+claim);
        d.check(claim!=null && visible("after.confirm"),"Original operator may deliver at the approved +2.00 difference");
        unposted("Counter claimed, before physical handover","HANDOFF",1);
        if(!branch.equals("race"))reprice();
        if(Set.of("unused","race","unknown").contains(branch)){
            if(branch.equals("unknown"))store.faults(p->{if("RECONCILE_READ".equals(p))throw new IllegalStateException("Injected original-evidence read failure");});
            try{d.click("after.application.reconcile");}
            finally{store.faults(null);}
            if(branch.equals("unknown")){
                d.check(d.read("recovery.state").contains("awaiting confirmation") && !visible("recovery.release") && !visible("recovery.retry"),
                        "Unknown original result offers query only");d.shot("unknown-original-result");
            }else{
                d.check(d.read("recovery.state").contains("No local posting") && visible("recovery.release"),
                        "The original request has no posting despite the catalog price change");d.shot("original-no-payment");
            }
        }else{
            String boundary=switch(branch){case "lost"->"AFTER_COMMIT"; case "delivered"->"BEFORE_INTENT_COMMIT";default->"PARTIAL";};
            var injected=new java.util.concurrent.atomic.AtomicBoolean();
            store.faults(p->{if(p.equals(boundary)){injected.set(true);throw new IllegalStateException("Injected "+boundary);}});
            try{d.click("after.confirm");}finally{store.faults(null);}
            d.check(injected.get(),"Original financial confirmation reached "+boundary);
            d.shot("original-financial-result");
        }
        if(branch.equals("lost"))posted("Lost response, money already exchanged",2);
        else unposted("Before original process shutdown","HANDOFF",1);
    }
    private void reopen(String branch)throws Exception{
        var original=Files.readAllLines(handoverFile());id=original.get(0);claim=original.get(1);
        d.login("clerk.a");query();
        if(branch.equals("lost")){
            d.check(d.read("recovery.state").equals("Posted") && d.read("recovery.evidence").contains("2.00") && !visible("recovery.release"),
                    "Response loss reopened the sole original +2.00 receipt");
            var facts=ledger("Reopened original receipt");query();d.check(facts.equals(ledger("Repeated original query")),"Queries have no ledger increment");
            posted("Original payment retained",2);d.shot("reopened-posted");return;
        }
        unposted("Reopened before any recovery action","HANDOFF",1);
        if(branch.equals("unknown")){
            unauthorized();
            d.ui.store().faults(p->{if(p.equals("RECONCILE_READ"))throw new IllegalStateException("Injected read failure");});
            try{query();d.check(!visible("recovery.release") && !visible("recovery.retry"),"Read failure after reopening still offers lookup only");}
            finally{d.ui.store().faults(null);}
            query();
        }
        if(branch.equals("race")){race();return;}
        if(branch.equals("delivered") || branch.equals("known-delivered")){completePriorDelivery(branch.equals("delivered"));return;}
        d.check(visible("recovery.release"),"Only the original operator may explicitly certify there was no physical handover");
        d.shot("before-release");d.confirm("recovery.release");
        boolean durable=branch.equals("rollback");
        unposted("After explicit no-money/no-goods declaration",durable?"DRAFT":"APPROVED",0);
        d.shot("after-release");
        if(durable){
            d.check("REAPPLICATION".equals(d.ui.finance.reconcile(d.ui.session(),OP,id,claim).state()),"Rolled-back original request is retired");
        }else{application();d.confirm("after.application.revise");}
        d.tab("after.tabs",1);d.click("after.preview");
        d.check(d.read("after.settlement").contains("3.00"),"Revised application quotes 3.00 after current replacement changed to 11.00");
        GuiAfterSaleHandoff.approveAndClaim(d,id);
        unposted("Revised version approved and claimed before actual payment","HANDOFF",1);
        d.click("after.confirm");posted("Re-approved revision paid once",3);
        d.shot("revised-original-result");
    }
    private void unauthorized()throws Exception{
        var clerk=second("clerk.b");
        try{
            query();d.check(!visible("recovery.release") && d.read("status").contains("unavailable"),"Another operator cannot locate or release this handover");
            boolean denied=false;
            try{d.ui.after.releaseHandoff(d.ui.session(),id,claim,Store.key());}
            catch(SecurityException|IllegalArgumentException unavailable){denied=true;}
            d.check(denied,"Release service rechecked the active login");unposted("Unauthorized release rejected","HANDOFF",1);
        }finally{closeSecond(clerk);}
    }
    private void completePriorDelivery(boolean unprepared)throws Exception{
        d.click("recovery.verified");
        d.check(!visible("recovery.release"),"Verified delivery does not offer release");
        if(unprepared){
            d.ui.store().faults(point->{if(point.equals("PARTIAL"))throw new IllegalStateException("Interrupt verified recovery before commit");});
            try{d.confirm("recovery.retry");}finally{d.ui.store().faults(null);}
            query();
            d.check(!visible("recovery.release") && visible("recovery.retry"),"Durable prior physical handover excludes release even after recovery itself rolls back");
            unposted("Verified delivery, posting interrupted","HANDOFF",1);
            d.click("recovery.verified");
        }
        d.click("recovery.retry");posted("Cash and goods already exchanged, recorded at authorized amount",2);
        d.check(d.read("recovery.state").equals("Posted") && !visible("recovery.release"),"Only the original receipt remains");
        d.shot("completed-without-another-exchange");
    }
    private void race()throws Exception{
        var first=second("clerk.a");
        try{
            query();var stale=d.ui;d.ui=first;
            d.confirm("recovery.release");application();d.click("after.application.begin");GuiAfterSaleHandoff.awaitClaim(d);
            d.click("after.application.reconcile");
            var current=d.ui.finance.reconcile(d.ui.session(),OP,id,null);
            d.check(current.handoffKey()!=null && !claim.equals(current.handoffKey()),"Second claim obtained a different financial identity under the same approval version");
            var protectedFacts=ledger("Claim two owns the resources");d.ui=stale;
            d.confirm("recovery.release");
            d.check(protectedFacts.equals(ledger("Stale release command refused")),"A stale window cannot release the later claim or affect its ledgers");
            var app=d.ui.after.application(d.ui.session(),id);
            boolean rejected=false;
            try{d.ui.after.confirm(d.ui.session(),id,app.version(),app.input(),d.ui.after.counterPreview(d.ui.session(),id),true,claim);}
            catch(RuntimeException staleKey){rejected=true;}
            d.check(rejected && protectedFacts.equals(ledger("Late confirmation with first claim refused")),
                    "Superseded handover cannot deliver by its old key");
            d.shot("stale-window-refused");
            var gate=new CountDownLatch(1);var ready=new CountDownLatch(2);var workers=Executors.newFixedThreadPool(2);
            var quote=first.after.counterPreview(first.session(),id);
            try{
                var release=workers.submit(()->compete(ready,gate,()->first.after.releaseHandoff(first.session(),id,current.handoffKey(),Store.key())));
                var post=workers.submit(()->compete(ready,gate,()->stale.after.recoverUnprepared(stale.session(),id,current.handoffKey(),quote,true,Store.key())));
                d.check(ready.await(10,TimeUnit.SECONDS),"Two independently signed-in windows have reached the same claim");
                gate.countDown();
                boolean released=release.get(20,TimeUnit.SECONDS),paid=post.get(20,TimeUnit.SECONDS);
                d.check(released!=paid,"Simultaneous recovery decisions on the same claim: release="+released+", confirm prior handoff="+paid);
                if(released)unposted("Release won, late original delivery cannot settle","APPROVED",0);
                else posted("Physical handover won, competing release refused",2);
                query();d.shot("simultaneous-decisions-original-result");
            }finally{gate.countDown();workers.shutdownNow();}
        }finally{if(d.ui!=first)closeSecond(first);}
    }
    private boolean compete(CountDownLatch ready,CountDownLatch gate,Callable<String> operation)throws Exception{
        ready.countDown();
        if(!gate.await(10,TimeUnit.SECONDS))throw new AssertionError("Start gate did not open");
        try{operation.call();return true;}
        catch(RuntimeException refused){d.log("Competing action refused: "+refused.getMessage());return false;}
    }
}
