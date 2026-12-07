package nz.ac.aut.pdc.p2;

import java.awt.Frame;
import java.awt.event.WindowEvent;
import java.nio.file.*;
import java.sql.Connection;
import java.util.*;
import javax.swing.*;
import static nz.ac.aut.pdc.p2.Sql.*;

/** Isolated JVM stages for the continuous grading day, the four payment failures and configuration editing. */
public final class GuiWorkdayRoutes {
    private final GuiDriver d;
    private GuiWorkdayRoutes(GuiDriver driver){d=driver;}
    public static void main(String[] args){GuiDriver.launch(args,(d,stage)->new GuiWorkdayRoutes(d).run(stage));}
    private void run(String stage)throws Exception{
        switch(stage){
            case "grade-start" -> gradeStart();
            case "grade-reopen" -> gradeReopen();
            case "language" -> language();
            case "language-reopen" -> languageReopen();
            case "offer-conflict" -> offerConflict();
            case "sale-recovery" -> saleRecovery();
            case "payment-lookup" -> GuiPaymentLookup.manual(d);
            case "refund-lost" -> GuiPaymentLookup.refundLost(d);
            case "audit-cancel-before" -> cancelRolledBack();
            case "audit-cancel-reopen" -> sellAfterCancellation();
            default -> {
                if(stage.startsWith("fault-"))fault(stage.substring(6));
                else if(stage.startsWith("recover-"))recover(stage.substring(8));
                else throw new IllegalArgumentException(stage);
            }
        }
    }
    private void remember(String name,String value)throws Exception{
        Files.writeString(d.db.resolveSibling(d.db.getFileName()+"-"+name+".txt"),value);
    }
    private String remembered(String name)throws Exception{return Files.readString(d.db.resolveSibling(d.db.getFileName()+"-"+name+".txt"));}
    private <T>T read(Store.Jdbc<T> work){return d.ui.store().transaction(Connection.TRANSACTION_SERIALIZABLE,work);}
    private long ordinal(){return read(c->count(c,"select last_ordinal from commit_counter"));}
    private String ws(String product){return read(c->balance(c,product,"W")+"/"+balance(c,product,"S"));}
    private List<Map<String,Object>> money(String doc){return read(c->rows(c,"select document_id,amount_signed,request_key from money_entry where document_id=?",doc));}
    private void gradeStart()throws Exception{
        d.check(d.read("login").equals("Sign in"),"Default startup in English");
        d.login("manager.demo");d.click("nav.inventory");d.combo("receipt.queue","PENDING_REVIEW");d.click("receipt.refresh");
        d.type("receipt.id","RCV-DEMO-01");d.click("receipt.open");
        String receiving=d.read("receipt.id");
        d.check(d.sourceId(receiving).equals("RCV-DEMO-01"),"Legacy and displayed receipt resolve to RCV-DEMO-01: "+receiving);
        d.type("receipt.id",receiving);d.click("receipt.open");
        d.check(d.read("receipt.state").contains("Pending")&&ws("82000002").equals("2/0"),"RCV-DEMO-01 pending, delivered "+d.table("receipt.lines").getValueAt(0,2)+" W/S 2/0");
        d.shot("receipt-pending-wide");d.edt(()->{d.ui.setSize(755,670);return null;});for(int tick=0;tick<40&&!d.edt(()->GuiDriver.find(d.ui,"receipt.narrow")!=null);tick++)Thread.sleep(50);
        d.tab("receipt.narrow",1);d.shot("receipt-pending-narrow");d.tab("receipt.narrow",0);
        d.edt(()->{d.ui.setSize(1160,780);return null;});d.type("receipt.reviewOpinion","Verified four pieces");d.click("receipt.approve");
        d.check(ws("82000002").equals("6/0"),"Cloth approved under original receipt. W/S 6/0");
        d.click("logout");d.type("username","clerk.a");d.type("password","Wrong");d.click("login");
        d.check(d.read("status").contains("Incorrect"),"Wrong password refused, login remains available");d.login("clerk.a");
        d.click("nav.checkout");
        d.type("sale.search","82000001");d.click("sale.find");d.type("sale.qty","2");
        d.check(d.table("sale.lines").getValueAt(0,0).toString().equalsIgnoreCase("Qinghe tissues") &&
                d.read("sale.confirm").contains("8.00"),"English product name, unit, amount and payment action");
        d.shot("checkout-before-payment-en");d.click("language");
        d.check(d.table("sale.lines").getValueAt(0,0).equals("青禾纸巾")&&d.read("sale.confirm").contains("8.00"),
                "Changing language preserves the basket and updates displayed product and payment action");
        d.check(d.read("sale.amount").contains("8.00")&&d.table("sale.lines").getValueAt(0,1).toString().contains("2"),"Awaiting payment for two packs; due 8.00; W/S "+ws("82000001"));
        d.shot("checkout-before-payment");d.click("sale.confirm");d.shot("checkout-completed");
        String sale=d.sourceId(d.read("sale.document").split("   ·")[0]);
        d.check(sale.startsWith("SALE-")&&d.read("sale.amountLabel").contains("实收")&&ws("82000001").equals("10/3"),"Completed "+sale+" W/S 10/3 "+money(sale));
        remember("sale",sale);remember("salePublic",d.read("sale.document"));
        remember("date",read(c->one(c,"select created_at from document where document_id='SALE-DEMO-01'").get("CREATED_AT").toString()));
    }
    private void gradeReopen()throws Exception{
        d.check(d.read("login").equals("Sign in"),"New JVM reopened same database in English");
        d.login("clerk.a");String sale=remembered("sale");
        d.click("nav.history");d.type("history.query",sale);d.click("history.find");d.row("history.list",0);d.click("history.open");
        String history=d.read("history.detail");d.check(history.contains(sale)&&history.contains("clerk.a")&&history.contains("8.00"),
                "Own original "+sale+" clerk.a +8.00 "+money(sale));
        d.check(remembered("date").equals(read(c->one(c,"select created_at from document where document_id='SALE-DEMO-01'").get("CREATED_AT").toString())),
                "Initial business date retained for SALE-DEMO-01");
        d.click("history.back");d.type("history.query",remembered("salePublic"));d.click("history.find");d.click("history.open");
        d.check(history.equals(d.read("history.detail")),"Copied Chinese sale number and original number reopen the same receipt in English");
        d.shot("checkout-reopened-history");d.click("nav.checkout");d.type("sale.search","82000001");d.click("sale.find");
        long before=ordinal();d.type("sale.qty","4");
        d.check(d.read("sale.validation").contains("Only 3")&&ws("82000001").equals("10/3")&&before==ordinal(),"Rejected four packs · "+d.read("sale.validation")+" · ordinal "+before);
        d.shot("checkout-shortage");d.confirm("sale.cancel");
        String id=exchange(true,true);d.click("after.confirm");d.shot("grading-exchange-complete");
        d.check(d.read("after.application.facts").contains("Completed"),"Exchange completed · "+id);
        String postedEn=d.read("status");
        d.check(postedEn.equals("Completed · "+d.visibleId(id))&&d.visibleId(id).startsWith("Aftersales-"),
                "English settlement notice identifies the posted exchange: "+postedEn);
        d.click("language.zh");
        d.check(d.read("status").equals("已完成 · "+d.visibleId(id))&&d.visibleId(id).startsWith("售后-"),
                "Chinese settlement notice identifies the same posted exchange: "+d.read("status"));
        d.click("language.en");
        d.check(d.read("status").equals(postedEn),"English settlement notice and reference restored");
        exchangeFacts(id,true);
        d.click("nav.history");d.type("history.query",id);d.click("history.find");d.row("history.list",0);d.click("history.open");
        String exchangeDetail=d.read("history.detail");
        d.click("history.back");d.type("history.query",d.visibleId(id));d.click("history.open");
        d.check(exchangeDetail.equals(d.read("history.detail")),"Exchange public and original numbers reopen the same posting");
        d.check(d.read("history.detail").contains("交值班店长暂存"),"Actual surrendered-item disposition is retrievable");
    }
    private String exchange(boolean wholeSale,boolean claim)throws Exception{
        d.click("nav.after");d.type("after.voucher",wholeSale?"SALE-DEMO-01":"SL-DEMO-01");d.click("after.read");
        d.check(d.table("after.scope").getRowCount()==1,"Authorized line SL-DEMO-01, original units/value "+d.table("after.scope").getValueAt(0,8)+"/"+d.table("after.scope").getValueAt(0,9));
        d.click("after.process");d.type("after.qty","1");d.type("after.reason","顾客希望换随行杯");d.type("after.disposition","交值班店长暂存");
        d.type("after.replacement","82000004");d.type("after.outQty","1");d.click("after.add");d.click("after.save");d.click("after.preview");
        d.check(d.read("after.settlement").contains("2.00"),"Reviewed additional collection 2.00 on saved draft "+d.read("after.id"));
        String id=d.sourceId(d.read("after.id"));
        if(claim)GuiAfterSaleHandoff.approveAndClaim(d,id);
        return id;
    }
    private void exchangeFacts(String id,boolean posted)throws Exception{
        var m=money(id);var summary=read(c->one(c,"select count(*) as used, coalesce(sum(amount),0) as val from redemption where original_sale_line_id='SL-DEMO-01' and aftersale_id=?",id));
        int used=((Number)summary.get("USED")).intValue();String val=summary.get("VAL").toString();
        long losses=read(c->count(c,"select count(*) from loss_record z join doc_line l on l.line_id=z.source_line_id where l.document_id=?",id));
        long traces=read(c->count(c,"select count(*) from read_trace where draft_id=?",id));
        var intent=read(c->rows(c,"select i.request_key,r.commit_ordinal from op_intent i left join op_result r on r.request_key=i.request_key where i.kind='AFTERSALE_CONFIRM' and i.target_id=?",id));
        d.check(traces==1 && used==(posted?1:0)&&losses==(posted?1:0)&&m.size()==(posted?1:0)&&
                (posted?ws("82000004").equals("0/2")&&m.get(0).get("AMOUNT_SIGNED").toString().equals("2.00")&&val.equals("8.00"):ws("82000004").equals("0/3")),
                "Document "+id+" · SL-DEMO-01 · traces="+traces+" allocated="+used+"/"+val+" loss="+losses+
                        " travel cup W/S="+ws("82000004")+" surrendered cup W/S="+ws("82000003")+" money="+m+" intent/result="+intent+" ordinal="+ordinal());
    }
    private void fault(String branch)throws Exception{
        boolean legacy=List.of("changed","legacy-cancel").contains(branch);
        d.login("clerk.a");String id=exchange(false,!legacy);remember("draft",id);
        exchangeFacts(id,false);
        if(legacy){
            var draft=d.ui.after.draft(d.ui.session(),id);
            String key=Store.key();
            AfterSaleFixture.legacyIntent(d.ui.store(),d.ui.session(),id,draft.version(),draft.input(),key);
            var original=d.ui.finance.reconcile(d.ui.session(),"AFTERSALE_CONFIRM",id,key);
            d.ui.store().faults(point->{if("PARTIAL".equals(point))throw new IllegalStateException("Injected legacy rollback");});
            try{
                d.ui.after.retry(d.ui.session(),original.input(),key);
                throw new AssertionError("Expected a partial-write rollback on the restored legacy request");
            }catch(IllegalStateException failure){
                d.check("Injected legacy rollback".equals(failure.getMessage()),"Legacy partial business write rolled back: "+failure.getMessage());
            }finally{d.ui.store().faults(null);}
            d.log("Legacy DRAFT with a durable pre-approval payment intent; original request "+key);
            d.click("nav.recovery");d.click("recovery.scan");
            d.check(d.read("recovery.state").equals("This transaction has not been posted"),"Original legacy request is reliably unposted");
            return;
        }
        d.log("Customer handed over 2.00; explicit Confirm transaction follows. Fault "+branch+" target "+id);d.shot("ac04-prepared-"+branch);
        d.ui.store().faults(point->{
            if(branch.equals("no-intent")&&point.equals("BEFORE_INTENT_COMMIT"))Runtime.getRuntime().halt(43);
            if((branch.equals("rollback")||branch.equals("pending")||branch.equals("changed"))&&point.equals("PARTIAL")
                    ||branch.equals("lost")&&point.equals("AFTER_COMMIT")
                    ||branch.equals("pending")&&point.equals("RECONCILE_READ"))
                throw new IllegalStateException("Injected "+point);
        });
        d.click("after.confirm");
        String visible=d.read("recovery.state");
        d.check(visible.equals(branch.equals("lost")?"Posted":branch.equals("pending")?"Posting result awaiting confirmation":"This transaction has not been posted"),
                "Automatic recovery on interrupted response · "+visible);
        d.shot("ac04-result-"+branch);
        if(branch.equals("pending")){
            long o=ordinal();d.click("nav.checkout");d.check(d.read("recovery.state").contains("awaiting")&&o==ordinal(),"Pending recovery keeps only verification actions; ordinal "+o);
            d.click("notice.dismiss");
            d.check(d.read("recovery.state").contains("awaiting") && d.edt(()->GuiDriver.find(d.ui,"recovery.retry")==null
                    && GuiDriver.find(d.ui,"recovery.resume")==null && d.component("recovery.check").isEnabled()),
                    "Dismissing the navigation notice leaves the unresolved state and original-result query available");
            d.click("recovery.check");d.click("recovery.check");
            d.check(o==ordinal() && d.read("recovery.state").contains("awaiting") && money(id).isEmpty(),
                    "Repeated failed original-result queries leave no payment or successful commit");
            d.shot("ac04-pending-after-dismissal");
            GuiPaymentLookup.whilePending(d,id);
        }
        exchangeFacts(id,branch.equals("lost"));
    }
    private String originalKey(String target){
        return read(c->(String)one(c,"select request_key from op_intent where target_id=? and kind in ('AFTERSALE_CONFIRM','SALE_CONFIRM') and superseded_by is null",target).get("REQUEST_KEY"));
    }
    private void cancelRolledBack()throws Exception{
        fault("legacy-cancel");
        String id=remembered("draft"),payment=originalKey(id);remember("payment",payment);
        d.ui.store().faults(null);
        d.click("recovery.verified");d.click("recovery.resume");
        long before=ordinal();
        d.confirm("after.cancel");
        d.check(d.read("status").contains("Draft cancelled") && ordinal()==before+1,
                "Original clerk cancelled after checking actual payment; single cancellation at D2 "+ordinal());
        checkCancellation(id,payment);
        remember("cancelOrdinal",""+ordinal());
    }
    private void checkCancellation(String id,String payment)throws Exception {
        var check=d.ui.finance.reconcile(d.ui.session(),"AFTERSALE_CONFIRM",id,payment);
        d.check(check.state().equals("CANCELLED") && payment.equals(check.key()),"Terminal "+check.state()+" for "+id+" / "+payment);
        exchangeFacts(id,false);
        var scope=read(c->one(c,"SELECT e.actor_id,e.detail_snapshot FROM read_trace t JOIN doc_event e ON e.event_id=t.event_id WHERE t.draft_id=?",id));
        var fields=Store.JSON.readTree((String)scope.get("DETAIL_SNAPSHOT"));
        d.check("clerk.a".equals(scope.get("ACTOR_ID")) && fields.path("returned_sale_line_ids").size()==1
                && "SL-DEMO-01".equals(fields.path("returned_sale_line_ids").get(0).asText()),
                "Retained original voucher event by clerk.a, authorized set "+fields.path("returned_sale_line_ids"));
        d.check(read(c->count(c,"SELECT COUNT(*) FROM doc_line WHERE document_id=?",id))==0
                && read(c->count(c,"SELECT COUNT(*) FROM op_result WHERE request_key=?",payment))==0,
                "No posting result, stock, surrender or replacement line for the cancelled financial request");
    }
    private void sellAfterCancellation()throws Exception{
        String id=remembered("draft"),payment=remembered("payment");
        long before=Long.parseLong(remembered("cancelOrdinal"));
        d.login("clerk.a");d.click("nav.recovery");
        d.check(d.read("recovery.state").equals("After-sales draft cancelled"),"Login reconciliation recognized original cancellation");
        d.click("recovery.check");d.click("recovery.check");
        d.check(d.read("recovery.target").equals(d.visibleId(id)) && d.read("recovery.state").equals("After-sales draft cancelled")
                && d.edt(()->GuiDriver.find(d.ui,"recovery.retry")==null) && ordinal()==before,
                "Repeat queries show final cancellation with no posting control or additional successful ordinal");
        d.shot("cancelled-payment-reopened");
        checkCancellation(id,payment);
        d.click("nav.checkout");d.type("sale.search","82000001");d.click("sale.find");d.type("sale.qty","2");d.click("sale.confirm");
        String sale=d.sourceId(d.read("sale.document").split("   ·")[0]);
        var settlement=money(sale);
        d.check(!sale.equals(id) && ws("82000001").equals("10/3") && ordinal()==before+1 && settlement.size()==1
                && "8.00".equals(settlement.get(0).get("AMOUNT_SIGNED").toString()),
                "Unrelated checkout completed "+sale+" by clerk.a; tissue W/S 10/3, SQL "+settlement+" at D2 "+ordinal());
        d.click("nav.history");d.type("history.query",sale);d.click("history.find");d.row("history.list",0);d.click("history.open");
        d.check(d.read("history.detail").contains(sale) && d.read("history.detail").contains("8.00")
                && d.read("history.detail").contains("clerk.a"),"Read back unrelated completed sale from own history");
        d.shot("checkout-after-cancellation");
    }
    private void recover(String branch)throws Exception{
        String id=remembered("draft");long before=ordinal();
        d.login("clerk.a");d.click("nav.recovery");
        String visible=d.read("recovery.state");
        d.check(before==ordinal()&&d.read("recovery.target").equals(d.visibleId(id)),"Automatic login lookup is read-only on original target · "+visible+" · ordinal "+before);
        exchangeFacts(id,branch.equals("lost"));
        if(branch.equals("no-intent")){
            d.check(visible.contains("No local posting"),"No committed preparation at original process exit");
            d.click("recovery.verified");d.confirm("recovery.retry");
            d.check(d.read("recovery.state").equals("Posted"),"Fresh approved preview and explicit new request recorded the prior handoff");
        }else if(branch.equals("changed")){
            String old=originalKey(id);
            d.click("recovery.verified");d.click("recovery.resume");d.tab("after.tabs",1);
            d.row("after.items",1);d.click("after.remove");d.row("after.items",0);d.click("after.remove");
            d.type("after.disposition","交回收处登记处理");d.type("after.reason","顾客希望换随行杯");d.type("after.replacement","82000004");d.type("after.outQty","1");
            d.click("after.add");d.click("after.save");d.click("after.preview");
            GuiAfterSaleHandoff.approveAndClaim(d,id);
            d.click("after.confirm");
            d.check(d.read("after.application.facts").contains("Completed"),"Approved replacement completed with revised disposition");
            var link=read(c->one(c,"select superseded_by from op_intent where request_key=?",old)).get("SUPERSEDED_BY");
            d.check(link!=null && !link.equals(old),"Sealed "+old+" points to replacement "+link);
            d.click("nav.recovery");d.click("recovery.scan");
            JTable checks=d.table("recovery.results");
            for(int row=0;row<checks.getRowCount();row++)if(String.valueOf(checks.getValueAt(row,2)).contains("Replaced"))d.row("recovery.results",row);
            d.click("recovery.check");d.check(d.read("recovery.state").contains("Replaced"),"Original payment is marked as replaced without exposing a request key");
            d.check(d.edt(()->{
                JLabel state=(JLabel)d.component("recovery.state");
                return state.getWidth()>state.getPreferredSize().width && state.getWidth()==state.getParent().getWidth();
            }),"The revised-payment heading uses its summary width with room for its final glyph");
            d.shot("ac04-replaced-heading");
            d.click("recovery.scan");
        }else if(!branch.equals("lost")){
            d.check(visible.contains("has not been posted"),"Original request persisted; business write rolled back");
            String key=originalKey(id);d.click("recovery.verified");d.click("recovery.retry");
            d.check(d.read("recovery.state").equals("Posted")&&originalKey(id).equals(key),"Explicit post reused original request "+key);
        }else{
            d.check(visible.equals("Posted")&&d.read("recovery.evidence").contains("2.00"),"Lost response resolves to original payment and disposition");
        }
        exchangeFacts(id,true);
        d.click("nav.recovery");d.type("recovery.target",id);d.click("recovery.check");long settled=ordinal();
        d.click("recovery.check");d.check(settled==ordinal(),"Second read returns posted result at unchanged ordinal "+settled);
        d.shot("ac04-reopened-"+branch);
    }
    private void language()throws Exception{
        d.shot("login-english");d.check(d.read("language.en").equals("English") && d.read("language.zh").equals("中文"),"Both language choices appear on English sign-in");
        d.click("language.zh");d.shot("login-chinese");d.check(d.read("login").equals("登录"),"Sign-in translated");d.login("manager.demo");d.click("nav.inventory");d.tab("inventory.tabs",2);
        d.click("product.new");d.type("product.barcode","82000907");d.type("product.name","青禾方巾");d.type("product.unit","件");d.type("product.price","5.00");
        long before=ordinal();d.click("language");d.click("language");
        d.check(d.read("product.name").equals("青禾方巾")&&d.read("product.price").equals("5.00")&&d.read("identity").contains("manager.demo")&&ordinal()==before,
                "Form, original text and session retained across two language changes; ordinal "+before);
        d.click("product.save");d.check(ordinal()==before+1,"Exactly one save after language changes");d.shot("product-language");
        d.click("logout");d.check(d.read("login").equals("登录"),"Sign-out preserves Chinese");
    }
    private void languageReopen()throws Exception{
        d.check(d.read("login").equals("Sign in"),"Default process restarts in English");d.login("manager.demo");d.tab("inventory.tabs",2);
        d.type("product.search","82000907");d.click("product.find");d.row("product.results",0);d.click("product.load");
        d.check(d.read("product.name").equals("青禾方巾")&&d.read("product.unit").equals("件")&&d.read("product.price").equals("5.00"),
                "Original text and price retrieved by 82000907 in English");
    }
    private void saleRecovery()throws Exception{
        d.login("clerk.a");d.type("sale.search","82000001");d.click("sale.find");
        String waitProperty="derby.locks.waitTimeout";
        try(Connection blocker=Startup.connect(d.db,false)){
            update(blocker,"call syscs_util.syscs_set_database_property(?,?)",waitProperty,"1");
            blocker.setAutoCommit(false);
            try{
                update(blocker,"update product set name=name where barcode='82000001'");
                d.type("sale.qty","1");
                d.check(d.read("sale.validation").startsWith("Could not check this basket"),"Failed JDBC quote gives a readable English message");
                d.click("language.zh");d.check(d.read("sale.validation").contains("暂时无法核对购物篮"),"No Derby exception appears in the Chinese inline message");
                d.check(d.read("sale.amount").equals("—"),"An unavailable quote has no payable amount");
                d.shot("sale-quote-unavailable");d.click("language.en");
            }finally{
                blocker.rollback();blocker.setAutoCommit(true);
                update(blocker,"call syscs_util.syscs_set_database_property(?,?)",waitProperty,null);
            }
        }
        d.type("sale.qty","2");
        d.ui.store().faults(point->{if(point.equals("PARTIAL"))throw new IllegalStateException("Injected rollback");});
        d.click("sale.confirm");d.ui.store().faults(null);
        String original=d.sourceId(d.read("recovery.target")),key=originalKey(original);long before=ordinal();
        d.check(d.read("recovery.state").contains("has not been posted")&&money(original).isEmpty(),"Sale was not posted; original key "+key);
        d.click("recovery.verified");d.click("recovery.resume");
        d.check(d.table("sale.lines").getRowCount()==1&&d.read("sale.amount").contains("8.00")&&ordinal()==before,
                "Saved basket restored under original sale number; quote has zero writes");
        d.click("nav.recovery");d.click("recovery.verified");d.click("recovery.retry");
        d.check(d.read("recovery.state").equals("Posted")&&money(original).size()==1&&ws("82000001").equals("10/3"),
                "Original-sale retry posted +8.00 exactly once "+money(original));
    }
    private void offerConflict()throws Exception{
        d.login("manager.demo");d.click("nav.offers");d.type("offer.id","OFFER-AC07");d.type("offer.scope","82000001");d.click("offer.save");
        d.click("nav.checkout");d.type("sale.search","82000001");d.click("sale.find");d.type("sale.qty","1");
        d.check(d.read("sale.amount").contains("3.60"),"Original quote at 90% for tissues");d.click("sale.confirm");
        String sale=d.sourceId(d.read("sale.document").split("   ·")[0]);d.click("nav.offers");
        Desktop manager=d.ui;
        Desktop.main(new String[]{"--db",d.db.toString()});
        d.ui=d.edt(()->{for(Frame f:Frame.getFrames())if(f instanceof Desktop other&&other!=manager&&other.isShowing())return other;throw new AssertionError("second window");});
        Desktop admin=d.ui;
        try{
            d.login("admin.demo");d.click("nav.offers");d.type("offer.id","OFFER-AC07");d.click("offer.load");d.type("offer.scope","82000002");
            d.ui=manager;d.type("offer.percent","80");d.click("offer.save");long o=ordinal();
            d.ui=admin;d.click("offer.save");d.check(ordinal()==o&&d.read("status").toLowerCase(Locale.ROOT).contains("chang"),"Old promotion form rejected with no ordinal: "+d.read("status"));
            d.shot("promotion-stale");d.click("offer.load");
            d.check(new java.math.BigDecimal(d.read("offer.percent")).intValueExact()==80&&d.read("offer.scope").equals("82000001"),
                    "Whole saved configuration at 80% for original scope");
            d.type("offer.scope","82000002");d.click("offer.save");
            d.check(ordinal()==o+1,"Reviewed replacement scope posted as one version");
            d.click("nav.history");d.type("history.query",sale);d.click("history.find");d.row("history.list",0);d.click("history.open");
            d.check(d.read("history.detail").contains("3.60")&&d.read("history.detail").contains("90"),"Original sale retains its 90% snapshot, paid 3.60 · "+sale+" "+money(sale));
        }finally{d.edt(()->{admin.dispatchEvent(new WindowEvent(admin,WindowEvent.WINDOW_CLOSING));return null;});d.ui=manager;}
    }
}
