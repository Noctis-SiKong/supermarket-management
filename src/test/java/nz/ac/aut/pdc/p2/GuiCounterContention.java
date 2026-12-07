package nz.ac.aut.pdc.p2;

import java.awt.event.WindowEvent;
import java.math.BigDecimal;
import java.nio.file.*;
import java.sql.Connection;
import java.util.*;
import java.util.concurrent.*;
import javax.swing.*;

/** Two actual clerks and two independent Store handles, with separate JDBC audit snapshots. */
public final class GuiCounterContention {
    private static final String SOLD="03062001", OUT="03062002", EXTRA="03062003";
    private record Desk(Desktop frame,String id,String owner,String line){}
    private record Audit(long claims,long quotaHolds,long stockHolds,long demand,long receipts,long payments,
                         long losses,long redemptions,long stockMoves,BigDecimal net,long shelf,long free,
                         long sourceW,long sourceS,long d2){}

    public static void main(String[] args) throws Exception {
        if(args.length!=3)throw new IllegalArgumentException("STAGE DATABASE_DIRECTORY EVIDENCE_DIRECTORY");
        boolean prepareOnly=Set.of("prepare-quota","prepare-shelf").contains(args[0]);
        boolean reopen=args[0].equals("shelf-reopen");
        Path db=Path.of(args[1]);
        if(!reopen){
            if(Files.exists(db))throw new IllegalArgumentException("Use an independent, new database for "+args[0]);
            try(var setup=Store.open(db,"SHOP")){
                String mode=prepareOnly?args[0].substring("prepare-".length()):args[0];
                prepare(setup,mode);
                if(prepareOnly){
                    var facts=new StringBuilder("Database: ").append(db.toAbsolutePath()).append('\n');
                    try(Connection c=Startup.connect(db,false)){
                        for(String counter:List.of("A","B")){
                            String id="AS-COUNTER-"+counter,line=sharedLine(mode)?"SL-COUNTER-A":"SL-COUNTER-"+counter;
                            var orig=SalesDao.original(c,line);
                            facts.append(setup.publicNumber(id,true)).append(" (").append(id).append(") · clerk.").append(counter.toLowerCase(Locale.ROOT))
                                    .append(" · approved version 2 · original line ").append(line).append(" · available ")
                                    .append(orig.remaining()).append(" / ").append(orig.remainingAmount()).append(" · expected ")
                                    .append(sharedLine(mode)?"refund ¥8.00":"exchange +¥2.00 · replacement "+OUT+" · shelf "+Sql.balance(c,OUT,"S")).append('\n');
                        }
                    }
                    Path dir=Files.createDirectories(Path.of(args[2]));Files.writeString(dir.resolve(args[0]+".log"),facts);
                    System.out.print(facts);return;
                }
            }
        }
        GuiDriver.launch(args,GuiCounterContention::run);
    }
    private static boolean sharedLine(String stage){return stage.startsWith("quota");}
    private static void prepare(Store store,String stage){
        var a=store.login("clerk.a","DemoClerkA26");var b=store.login("clerk.b","DemoClerkB26");
        var manager=store.login("manager.demo","DemoManager26");var inv=new Inventory(store);
        product(inv,manager,SOLD,"Tideway original cup",8,2);
        product(inv,manager,OUT,"Tideway replacement mug",10,stage.equals("disjoint")?2:1);
        if(stage.equals("multi-line"))product(inv,manager,EXTRA,"Tideway spare mug",4,1);
        sale(store,a,"A");if(!sharedLine(stage))sale(store,b,"B");
        for(String desk:List.of("A","B")){
            String id="AS-COUNTER-"+desk,line="SL-COUNTER-"+(sharedLine(stage)?"A":desk);
            var owner=desk.equals("A")?a:b;var after=new AfterSale(store);
            after.readOriginal(owner,id,line,List.of(),Store.key());
            var items=new ArrayList<AfterSale.Outgoing>();
            if(stage.equals("multi-line") && desk.equals("B"))items.add(new AfterSale.Outgoing("OUT-EXTRA",EXTRA,1,null));
            if(!sharedLine(stage))items.add(new AfterSale.Outgoing("OUT-"+desk,OUT,1,null));
            var form=new AfterSale.Input(List.of(new AfterSale.Surrender("IN-"+desk,line,sharedLine(stage)?"REFUND":"EXCHANGE",1,
                    false,false,"Packaging intact","Returns desk")),items);
            AfterSaleFixture.approve(after,owner,manager,id,1,form);
        }
    }
    private static void product(Inventory inventory,Store.Session manager,String code,String name,int price,int units){
        inventory.saveProduct(manager,Store.key(),new Inventory.ProductEdit(code,name,"piece",BigDecimal.valueOf(price),"",0));
        inventory.opening(manager,Store.key(),"OPEN-"+code,new Inventory.StockForm(code,"S",units,"Counter contention fixture"));
    }
    private static void sale(Store store,Store.Session clerk,String suffix){
        var sales=new Sales(store);var items=List.of(new Sales.Item("SL-COUNTER-"+suffix,SOLD,1));
        sales.confirm(clerk,"SALE-COUNTER-"+suffix,items,sales.quote(clerk,items),true,Store.key());
    }
    private static void show(GuiDriver d,Desk desk)throws Exception {
        d.ui=desk.frame();d.click("nav.after");d.tab("after.tabs",2);d.type("after.application.number",desk.id());d.click("after.application.open");
    }
    private static void run(GuiDriver d,String stage)throws Exception{
        Desktop first=d.ui;
        var side=Store.open(d.db);
        Desktop second=d.edt(()->{var f=new Desktop(side);f.setLocation(first.getX()+36,first.getY()+24);f.setVisible(true);return f;});
        Desk a=new Desk(first,"AS-COUNTER-A","clerk.a","SL-COUNTER-A");
        Desk b=new Desk(second,"AS-COUNTER-B","clerk.b",sharedLine(stage)?"SL-COUNTER-A":"SL-COUNTER-B");
        try{
            for(var desk:List.of(a,b)){d.ui=desk.frame();d.login(desk.owner());show(d,desk);}
            var before=audit(d,"before",a,b);
            d.check(before.payments()==0 && before.losses()==0 && before.receipts()==0,"Neither application has settled");
            for(var desk:List.of(a,b)){d.ui=desk.frame();d.shot("before-"+desk.owner());}
            boolean resumed=stage.equals("shelf-reopen"),concurrent=stage.endsWith("simultaneous"),disjoint=stage.equals("disjoint");
            if(concurrent){
                var arriving=new CountDownLatch(2);var start=new CountDownLatch(1);
                for(var desk:List.of(a,b))desk.frame().store().faults(point->{
                    if(point.equals("BEFORE_COUNTER_CLAIM")){
                        arriving.countDown();try{if(!start.await(8,TimeUnit.SECONDS))throw new AssertionError("counter dispatch timed out");}
                        catch(InterruptedException interrupted){Thread.currentThread().interrupt();throw new AssertionError(interrupted);}
                    }
                });
                try{
                    d.ui=first;d.click("after.application.begin");d.ui=second;d.click("after.application.begin");
                    d.check(arriving.await(6,TimeUnit.SECONDS),"Two distinct live counter windows reached the claim service before either could proceed");
                }finally{start.countDown();}
            }else{
                if(!resumed){
                    d.ui=first;
                    // Two click events are sent in one EDT turn, before the claim result can return.
                    d.edt(()->{var button=(JButton)d.component("after.application.begin");button.doClick(0);button.doClick(0);return null;});
                    GuiAfterSaleHandoff.awaitClaim(d);
                }
                d.ui=second;d.click("after.application.begin");
            }
            waitResult(d,a,resumed);waitResult(d,b,false);
            first.store().faults(null);second.store().faults(null);
            boolean aWon=visible(d,a,"after.confirm");boolean bWon=visible(d,b,"after.confirm");
            d.check(resumed?!aWon && !bWon:disjoint?aWon && bWon:aWon!=bWon,"Enabled final instructions match the number of admissible physical handovers");
            var winner=aWon || resumed?a:b;var loser=winner==a?b:a;
            for(var desk:List.of(a,b)){
                d.ui=desk.frame();String feedback=d.edt(()->GuiDriver.find(desk.frame(),"status") instanceof JLabel notice?notice.getText():"");
                String instructions=d.read("after.application.facts");
                d.log("COUNTER "+desk.owner()+" "+desk.id()+" submitted version 2; original "+desk.line()+
                        "; final="+visible(d,desk,"after.confirm")+"; notice="+feedback+"; shown="+instructions.replace('\n',' '));
                d.check(d.read("after.current").equals("Review and counter") && d.edt(()->GuiDriver.find(d.ui,"after.id")==null),
                        "Review stays on the opened application without a separate draft number");
                if(visible(d,desk,"after.confirm"))d.check(feedback.contains(d.visibleId(desk.id())),
                        "The active handover notice names this clerk's application");
                d.shot("after-claim-"+desk.owner());
            }
            if(!disjoint){
                d.ui=loser.frame();String why=d.read("status").toLowerCase(Locale.ROOT);
                d.check(sharedLine(stage)?why.contains("another counter"):why.contains("shelf shortage"),"Losing clerk saw the specific reason before handover: "+why);
            }
            var held=audit(d,"after claims",a,b);
            d.check(held.claims()==(disjoint?2:1) && held.quotaHolds()==held.claims() && held.stockHolds()==(sharedLine(stage)?0:held.claims()),
                    "Exactly the admitted complete line and shelf protections exist");
            d.check(held.payments()==0 && held.redemptions()==0 && held.losses()==0 && held.stockMoves()==0 && held.receipts()==0 &&
                    held.sourceW()==before.sourceW() && held.sourceS()==before.sourceS(),"Handover instructions did not post assets, quota, cash or settlement receipts");
            if(!sharedLine(stage) && !disjoint){
                d.check(held.shelf()==1 && held.free()==0,"Last shelf unit still on ledger, with zero available for other counters");
                d.ui=loser.frame();d.click("nav.checkout");d.type("sale.search",OUT);d.click("sale.find");d.type("sale.qty","1");d.click("sale.add");
                String rejection=d.read("status");d.check(rejection.contains("0"),"Checkout could not use the reserved unit: "+rejection);
                d.shot("checkout-last-unit");show(d,loser);
            }
            if(stage.equals("shelf-close")){
                d.check(held.claims()==1,"First process ends with original counter circumstances still unresolved");return;
            }
            if(resumed || stage.equals("quota-release")){
                d.ui=winner.frame();d.click("after.application.reconcile");d.confirm("recovery.release");
                var released=audit(d,"confirmed no physical handover",a,b);
                d.check(released.claims()==0 && released.quotaHolds()==0 && released.stockHolds()==0 && released.payments()==0 && released.redemptions()==0,
                        "Clerk's explicit no-handover confirmation removed all protections together");
                show(d,loser);d.click("after.application.begin");GuiAfterSaleHandoff.awaitClaim(d);winner=loser;
            }
            for(var desk:disjoint?List.of(a,b):List.of(winner)){
                d.ui=desk.frame();d.click("after.confirm");d.check(d.read("after.application.facts").contains("Actually "),"Completed application displays actual counter result for "+desk.owner());d.shot("completed-"+desk.owner());
            }
            var end=audit(d,"after physical exchange",a,b);
            int count=disjoint?2:1;
            BigDecimal expected=BigDecimal.valueOf((sharedLine(stage)?-8:2)*count);
            d.check(end.claims()==0 && end.quotaHolds()==0 && end.stockHolds()==0 && end.receipts()==count && end.redemptions()==count &&
                    end.losses()==count && end.payments()==count && end.stockMoves()==(sharedLine(stage)?0:count) && end.net().compareTo(expected)==0,
                    "Only completed handovers have the original settlement receipt, money, redemption, disposition and outgoing stock");
            d.check(end.sourceW()==before.sourceW() && end.sourceS()==before.sourceS(),"Customer returns did not add to warehouse or shelf");
            for(var desk:disjoint?List.of(a,b):List.of(winner)){
                try(Connection c=Startup.connect(d.db,false)){
                    var paid=Sql.one(c,"select i.request_key,i.canonical_input,r.receipt_snapshot from op_intent i join op_result r on r.request_key=i.request_key "
                            +"where i.target_id=? and i.kind='AFTERSALE_CONFIRM'",desk.id());
                    var after=new AfterSale(desk.frame().store());String replay=after.retry(desk.frame().session(),SalesDao.str(paid,"CANONICAL_INPUT"),SalesDao.str(paid,"REQUEST_KEY"));
                    d.check(replay.equals(paid.get("RECEIPT_SNAPSHOT")),"Original financial key returned the same settlement receipt");
                }
            }
            d.check(end.equals(audit(d,"after replay",a,b)),"Replaying the original request changed no financial or stock fact and did not advance D2");
        }finally{
            d.edt(()->{second.dispatchEvent(new WindowEvent(second,WindowEvent.WINDOW_CLOSING));return null;});d.ui=first;
        }
    }
    private static boolean visible(GuiDriver d,Desk desk,String name)throws Exception{
        return d.edt(()->{var c=GuiDriver.find(desk.frame(),name);return c!=null && c.isEnabled();});
    }
    private static void waitResult(GuiDriver d,Desk desk,boolean alreadyClaimed)throws Exception{
        if(alreadyClaimed)return;
        long timeout=System.nanoTime()+TimeUnit.SECONDS.toNanos(25);
        while(System.nanoTime()<timeout){
            if(visible(d,desk,"after.confirm") || visible(d,desk,"after.application.begin"))return;
            Thread.sleep(20);
        }
        throw new AssertionError("No counter outcome for "+desk.id());
    }
    private static Audit audit(GuiDriver d,String phase,Desk a,Desk b)throws Exception{
        try(Connection c=Startup.connect(d.db,false)){
            c.setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE);c.setAutoCommit(false);
            String pair=" in ('AS-COUNTER-A','AS-COUNTER-B')";
            var totals=new Audit(Sql.count(c,"select count(*) from aftersale_counter_claim where document_id"+pair),
                    Sql.count(c,"select count(*) from aftersale_counter_quota where document_id"+pair),
                    Sql.count(c,"select count(*) from aftersale_counter_stock where document_id"+pair),
                    Sql.count(c,"select coalesce(sum(units),0) from aftersale_counter_quota where document_id"+pair),
                    Sql.count(c,"select count(*) from op_result r join op_intent i on i.request_key=r.request_key where i.kind='AFTERSALE_CONFIRM' and i.target_id"+pair),
                    Sql.count(c,"select count(*) from money_entry where document_id"+pair),
                    Sql.count(c,"select count(*) from loss_record k join doc_line l on l.line_id=k.source_line_id where l.document_id"+pair),
                    Sql.count(c,"select count(*) from redemption where aftersale_id"+pair),
                    Sql.count(c,"select count(*) from stock_entry s join doc_line l on l.line_id=s.source_line_id where l.document_id"+pair),
                    SalesDao.money(Sql.one(c,"select coalesce(sum(amount_signed),0.00) as net from money_entry where document_id"+pair),"NET"),
                    Sql.balance(c,OUT,"S"),CounterProtection.availableShelf(c,OUT),Sql.balance(c,SOLD,"W"),Sql.balance(c,SOLD,"S"),
                    Sql.count(c,"select last_ordinal from commit_counter"));
            d.log(phase+" | "+totals);
            for(var desk:List.of(a,b)){
                var orig=SalesDao.original(c,desk.line());var held=CounterProtection.held(c,desk.line());
                var facts=Sql.one(c,"select d.status,d.version,x.handoff_key from document d join aftersale_application x on x.document_id=d.document_id where d.document_id=?",desk.id());
                var payment=Sql.rows(c,"select i.request_key,r.commit_ordinal,m.amount_signed from op_intent i join op_result r on r.request_key=i.request_key join money_entry m on m.request_key=i.request_key where i.kind='AFTERSALE_CONFIRM' and i.target_id=?",desk.id());
                d.log("  "+desk.id()+" "+facts+" | "+desk.line()+" remaining "+orig.remaining()+"/"+orig.remainingAmount()+" booked "+held+" | actual payment "+payment);
                if(phase.startsWith("after claims"))d.check(orig.remaining()==1 && orig.remainingAmount().compareTo(new BigDecimal("8.00"))==0,"Original line remains at 1 / 8.00 until actual settlement");
                if(phase.equals("after physical exchange")){
                    int expected=!payment.isEmpty() || a.line().equals(b.line())?0:1;
                    d.check(orig.remaining()==expected && orig.remainingAmount().compareTo(BigDecimal.valueOf(8L*expected))==0,"Actual original-line balance matches the winning application only");
                }
            }
            c.commit();return totals;
        }
    }
}
