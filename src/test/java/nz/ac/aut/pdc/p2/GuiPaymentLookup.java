package nz.ac.aut.pdc.p2;

import java.sql.Connection;
import java.util.List;
import java.util.Map;
import javax.swing.JTextField;

/** Manual searches on the payment desk, including searches during a real interrupted confirmation. */
final class GuiPaymentLookup {
    private static final String SALE="SALE_CONFIRM", AFTERSALE="AFTERSALE_CONFIRM";

    static void manual(GuiDriver d) throws Exception {
        d.click("language.zh");
        d.login("manager.demo");
        go(d,"recovery","recovery.target");
        var initial=ledger(d);
        d.check(rowCount(d)==0 && d.read("recovery.state").equals("暂无本人经办的收退款记录。"),
                "Fresh grading account shows the personal empty state without a placeholder payment");
        for(String language:List.of("zh","en")) {
            d.click("language."+language);
            boolean chinese=language.equals("zh");
            for(String kind:List.of(AFTERSALE,SALE)) {
                d.combo("recovery.kind",kind);
                for(String input:List.of("","   ")) {
                    for(boolean enter:List.of(false,true)) {
                        lookup(d,input,enter);
                        String notice=d.read("status");
                        String guidance=chinese?"请输入小票或草稿号，或从列表选择一笔办理记录。":
                                "Enter a receipt or draft number, or choose a payment in the list.";
                        d.check(notice.equals(guidance),
                                kind+" "+(enter?"Enter":"click")+" with "+input.length()+" characters gives input guidance: "+notice);
                        d.check(rowCount(d)==0 && !d.read("recovery.state").equals(chinese?"入账结果待确认":"Posting result awaiting confirmation"),
                                "No pending result for an empty or spaces-only number");
                    }
                }
            }
            d.shot("empty-"+language);
        }
        go(d,"history","history.tabs");
        d.check(d.edt(()->GuiDriver.find(d.ui,"status")==null),
                "The payment lookup prompt is cleared on entering history");
        go(d,"checkout","sale.search");
        go(d,"after","after.application.queue");
        go(d,"inventory","inventory.tabs");
        go(d,"offers","offer.new");
        go(d,"recovery","recovery.target");
        d.click("recovery.scan");
        go(d,"checkout","sale.search");
        go(d,"recovery","recovery.target");
        d.combo("recovery.kind",AFTERSALE);
        lookup(d,"AS-999999",false);
        String missing=d.read("status");
        d.check(!missing.isBlank() && rowCount(d)==0,"Missing after-sales number gives lookup feedback and no row: "+missing);
        d.shot("missing-number");
        d.click("recovery.scan");
        go(d,"checkout","sale.search");
        sameLedger(d,initial,"Empty numbers, an unknown number, navigation and refresh");

        d.type("sale.search","82000001");d.click("sale.find");
        d.type("sale.qty","2");d.click("sale.confirm");
        String sale=d.sourceId(d.read("sale.document").split("   ·")[0]);
        String publicNumber=d.visibleId(sale);
        var afterPayment=ledger(d);
        Map<String,Object> posted=postedReceipt(d,sale);
        d.check("8.00".equals(String.valueOf(posted.get("AMOUNT_SIGNED"))),"Own posted sale "+sale+" original request and receipt "+posted);
        go(d,"recovery","recovery.target");
        d.check(rowCount(d)==1 && d.read("recovery.target").equals(publicNumber)
                && d.read("recovery.evidence").contains("8.00"),
                "Entering the payment desk after this sale loads the new personal payment automatically");
        d.combo("recovery.kind",SALE);
        lookup(d,publicNumber,true);
        d.check(d.read("recovery.state").equals("Posted") && d.read("recovery.evidence").contains("8.00")
                && rowCount(d)==1,"Typed public number returns the original 8.00 payment");
        d.row("recovery.results",0);d.click("recovery.check");d.click("recovery.scan");
        d.check(rowCount(d)==1 && d.read("recovery.target").equals(publicNumber) && d.read("recovery.state").equals("Posted"),
                "Row selection, repeated lookup and refresh retain the single posted payment");
        d.combo("recovery.kind",AFTERSALE);lookup(d,publicNumber,false);
        d.check(d.read("status").equals(missing) && rowCount(d)==1,"Wrong business type gets the same neutral feedback; no pending row");
        go(d,"checkout","sale.document");
        d.check(d.read("sale.document").equals(publicNumber),"Checkout still shows the receipt for the completed sale");
        sameLedger(d,afterPayment,"Looking up and refreshing a posted payment");

        d.click("logout");d.login("clerk.a");go(d,"recovery","recovery.target");
        d.combo("recovery.kind",SALE);lookup(d,"SALE-999999",true);
        String unknownSale=d.read("status");
        lookup(d,publicNumber,false);
        d.check(d.read("status").equals(unknownSale) && rowCount(d)==0
                && d.edt(()->GuiDriver.find(d.ui,"recovery.evidence")==null),
                "Another operator's posted sale and an unknown sale give the same feedback with no amount or row: "+unknownSale);
        go(d,"checkout","sale.search");
        d.check(postedReceipt(d,sale).equals(posted),"Original money entry, request key and receipt ordinal still match");
        sameLedger(d,afterPayment,"Other operator and unknown sale lookups");

        go(d,"after","after.voucher");
        d.type("after.voucher","SL-DEMO-01");d.click("after.read");
        String draft=d.sourceId(d.read("after.id"));
        var withDraft=ledger(d);
        go(d,"recovery","recovery.target");d.combo("recovery.kind",AFTERSALE);lookup(d,draft,false);
        d.check("After-sales draft".equals(d.read("recovery.state")) && d.edt(()->GuiDriver.find(d.ui,"recovery.verified")==null
                && GuiDriver.find(d.ui,"recovery.retry")==null && GuiDriver.find(d.ui,"recovery.evidence")==null),
                "The owned draft has no local payment and offers no cash handoff or financial recovery action");
        go(d,"checkout","sale.search");
        sameLedger(d,withDraft,"Opening an ordinary draft by number and returning to the checkout");

        d.click("logout");d.login("clerk.b");go(d,"recovery","recovery.target");
        d.click("recovery.scan");
        d.check(rowCount(d)==1 && d.read("recovery.evidence").contains("Collected") && d.read("recovery.evidence").contains("16.00"),
                "Clerk B's list contains the posted 16.00 opening sale");
        d.combo("recovery.kind",SALE);lookup(d,"SALE-DEMO-01",true);
        var seeded=postedReceipt(d,"SALE-DEMO-01");
        d.check("Posted".equals(d.read("recovery.state")) && d.read("recovery.evidence").contains("16.00")
                && "9f3242fe-af26-30b1-ad92-71c6e033d4e7".equals(seeded.get("REQUEST_KEY"))
                && ((Number)seeded.get("COMMIT_ORDINAL")).longValue()==2,
                "Exact seed sale number returns clerk B's original request and receipt: "+seeded);
        d.shot("seed-sale-original-payment");
        go(d,"checkout","sale.search");
        sameLedger(d,withDraft,"Seed sale list, original number and checkout navigation");
    }

    static void refundLost(GuiDriver d) throws Exception {
        d.login("clerk.a");go(d,"after","after.voucher");
        d.type("after.voucher","SL-DEMO-01");d.click("after.read");d.click("after.process");
        d.combo("after.kind","REFUND");d.type("after.qty","1");d.type("after.reason","Unopened cup returned");
        d.type("after.disposition","Held at customer returns");d.click("after.add");d.click("after.save");
        String target=d.sourceId(d.read("after.id"));
        d.click("after.preview");
        d.check(d.read("after.settlement").contains("8.00"),"Estimated refund for one unopened cup is 8.00");
        GuiAfterSaleHandoff.approveAndClaim(d,target);
        var before=ledger(d);
        var lostFeedback=new java.util.concurrent.atomic.AtomicBoolean();
        d.ui.store().faults(point->{
            if("AFTER_COMMIT".equals(point)){
                lostFeedback.set(true);
                throw new IllegalStateException("Injected lost refund response");
            }
        });
        try{d.click("after.confirm");}finally{d.ui.store().faults(null);}
        d.check(lostFeedback.get() && d.read("recovery.state").equals("Posted")
                && d.read("recovery.evidence").contains("Refunded") && d.read("recovery.evidence").contains("8.00"),
                "Lost confirmation response resolves to the posted 8.00 refund");
        var posted=postedReceipt(d,target);
        d.check("-8.00".equals(String.valueOf(posted.get("AMOUNT_SIGNED"))),"Original negative entry and matching receipt "+posted);
        var after=ledger(d);
        d.check(((Number)after.get("D2")).longValue()==((Number)before.get("D2")).longValue()+1
                && ((Number)after.get("PAYMENTS")).intValue()==((Number)before.get("PAYMENTS")).intValue()+1
                && before.get("STOCK_ENTRIES").equals(after.get("STOCK_ENTRIES")),
                "One successful commit, one payment and no stock movement; before "+before+" after "+after);
        for(boolean enter:List.of(false,true)) {
            lookup(d,d.visibleId(target),enter);d.click("recovery.scan");
            d.check(rowCount(d)==1 && d.read("recovery.target").equals(d.visibleId(target))
                    && d.read("recovery.state").equals("Posted") && d.read("recovery.evidence").contains("Refunded")
                    && d.read("recovery.evidence").contains("8.00") && d.edt(()->GuiDriver.find(d.ui,"recovery.retry")==null),
                    "Original refund remains posted and cannot be paid again after repeated lookup and refresh");
        }
        sameLedger(d,after,"Rechecking the refund after lost feedback");
        d.check(postedReceipt(d,target).equals(posted),"Repeated refund queries retained the original request, payment and receipt ordinal");
        try(Connection c=Startup.connect(d.db,false)){
            c.setReadOnly(true);
            var effect=Sql.one(c,"SELECT r.request_key,r.amount,l.quantity,z.disposition FROM redemption r "
                    +"JOIN doc_line l ON l.line_id=r.source_line_id JOIN loss_record z ON z.source_line_id=l.line_id "
                    +"WHERE r.aftersale_id=? AND r.original_sale_line_id='SL-DEMO-01' AND r.kind='REFUND' "
                    +"AND r.effect='CONSUME' AND z.origin='CUSTOMER'",target);
            var remaining=SalesDao.original(c,"SL-DEMO-01");
            d.check(posted.get("REQUEST_KEY").equals(effect.get("REQUEST_KEY")) && "8.00".equals(String.valueOf(effect.get("AMOUNT")))
                    && ((Number)effect.get("QUANTITY")).intValue()==1 && "Held at customer returns".equals(effect.get("DISPOSITION"))
                    && remaining.remaining()==1 && "8.00".equals(remaining.remainingAmount().toPlainString()),
                    "One original-line refund allocation and one customer-return record "+effect+"; remaining 1 unit and 8.00");
        }
        d.shot("original-refund-posted");
    }

    static void whilePending(GuiDriver d,String target) throws Exception {
        var before=ledger(d);
        for(String input:List.of("","AS-999999")) {
            lookup(d,input,input.isEmpty());
            d.click("nav.checkout");
            d.check(d.edt(()->GuiDriver.find(d.ui,"recovery.target")!=null && GuiDriver.find(d.ui,"sale.search")==null),
                    "Real interrupted confirmation still prevents a second checkout after "+(input.isEmpty()?"empty Enter":"unknown-number click"));
        }
        d.click("recovery.scan");d.click("nav.checkout");
        d.check(d.edt(()->GuiDriver.find(d.ui,"recovery.target")!=null) && rowCount(d)==1
                && d.read("recovery.target").equals(d.visibleId(target)),
                "Refresh retains the one original pending operation and keeps the checkout guard");
        lookup(d,d.visibleId(target),false);
        d.check(d.read("recovery.state").equals("Posting result awaiting confirmation")
                && d.edt(()->GuiDriver.find(d.ui,"recovery.retry")==null && GuiDriver.find(d.ui,"recovery.resume")==null),
                "Original result remains lookup-only while its evidence is unavailable");
        sameLedger(d,before,"Blank, wrong and original numbers during the interrupted confirmation");
    }

    private static void lookup(GuiDriver d,String input,boolean enter) throws Exception {
        d.type("recovery.target",input);
        if(enter)d.edt(()->{((JTextField)d.component("recovery.target")).postActionEvent();return null;});
        else d.click("recovery.check");
    }
    private static void go(GuiDriver d,String page,String control) throws Exception {
        d.click("nav."+page);
        d.check(d.edt(()->GuiDriver.find(d.ui,control)!=null),"Navigation opens "+page+" with "+control+" visible");
    }
    private static int rowCount(GuiDriver d) throws Exception {
        return d.edt(()->d.table("recovery.results").getRowCount());
    }
    private static Map<String,Object> ledger(GuiDriver d) throws Exception {
        try(Connection c=Startup.connect(d.db,false)) {
            c.setReadOnly(true);
            return Sql.one(c,"SELECT last_ordinal AS d2, (SELECT COUNT(*) FROM document) AS docs, "
                    +"(SELECT COUNT(*) FROM op_intent) AS requests, (SELECT COUNT(*) FROM op_result) AS receipts, "
                    +"(SELECT COUNT(*) FROM stock_entry) AS stock_entries, (SELECT COUNT(*) FROM money_entry) AS payments, "
                    +"(SELECT SUM(amount_signed) FROM money_entry) AS net FROM commit_counter");
        }
    }
    private static Map<String,Object> postedReceipt(GuiDriver d,String sale) throws Exception {
        try(Connection c=Startup.connect(d.db,false)) {
            c.setReadOnly(true);
            return Sql.one(c,"SELECT m.money_entry_id,m.request_key,m.amount_signed,r.commit_ordinal FROM money_entry m "
                    +"JOIN op_result r ON r.request_key=m.request_key AND r.document_id=m.document_id WHERE m.document_id=?",sale);
        }
    }
    private static void sameLedger(GuiDriver d,Map<String,Object> expected,String label) throws Exception {
        var actual=ledger(d);
        d.check(actual.equals(expected),label+" | before "+expected+" | after "+actual);
    }
}
