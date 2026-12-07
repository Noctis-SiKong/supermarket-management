package nz.ac.aut.pdc.p2;

import java.sql.Connection;
import java.util.Map;

/** Sends the current preview for approval and has the original operator claim it at the counter. */
final class GuiAfterSaleHandoff {
    private GuiAfterSaleHandoff() {}

    static void approveAndClaim(GuiDriver d,String id) throws Exception {
        var before=settlements(d);
        d.click("after.submit");
        check(d,id,"IN_REVIEW",before);
        openAs(d,id,"manager.demo");
        d.click("after.application.approve");
        check(d,id,"APPROVED",before);
        openAs(d,id,"clerk.a");
        d.click("after.application.begin");
        awaitClaim(d);
        check(d,id,"HANDOFF",before);
    }
    static void awaitClaim(GuiDriver d) throws Exception {
        long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(20);
        while(System.nanoTime()<deadline){
            if(d.edt(()->GuiDriver.find(d.ui,"after.confirm")!=null))return;
            Thread.sleep(25);
        }
        throw new AssertionError("Counter handover unavailable: "+d.read("status"));
    }

    private static void openAs(GuiDriver d,String id,String actor) throws Exception {
        d.click("logout");d.login(actor);
        d.click("nav.after");d.tab("after.tabs",2);
        d.type("after.application.number",id);d.click("after.application.open");
    }

    private static Map<String,Object> settlements(GuiDriver d) throws Exception {
        try(Connection c=Startup.connect(d.db,false)){
            return Sql.one(c,"""
                    select (select count(*) from op_result r join op_intent i on r.request_key=i.request_key
                            where i.kind='AFTERSALE_CONFIRM') as settlements,
                           (select count(*) from money_entry) as payments,
                           (select count(*) from redemption) as allocations,
                           (select count(*) from stock_entry) as movements,
                           (select count(*) from loss_record) as losses
                    from commit_counter
                    """);
        }
    }

    private static void check(GuiDriver d,String id,String status,Map<String,Object> before) throws Exception {
        try(Connection c=Startup.connect(d.db,false)){
            var row=Sql.one(c,"select created_by,status,version from document where document_id=?",id);
            d.check("clerk.a".equals(row.get("CREATED_BY")) && status.equals(row.get("STATUS"))
                    && before.equals(settlements(d)),id+" · "+row+" · unchanged settlement ledger "+before);
        }
    }
}
