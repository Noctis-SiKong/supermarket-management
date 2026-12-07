package nz.ac.aut.pdc.p2;

import java.math.BigDecimal;
import java.util.*;
import nz.ac.aut.pdc.supermarket.promotion.Promotion;

/** Drives visible Swing checkout, promotion, original-voucher and after-sales actions and checks the same Derby file. */
public final class GuiSalesRoutes {
    private final GuiDriver d;
    private final Store store;
    private GuiSalesRoutes(GuiDriver d){this.d=d;this.store=d.ui.store();}
    public static void main(String[] args){GuiDriver.launch(args,GuiSalesRoutes::run);}
    static void run(GuiDriver driver,String stage)throws Exception{
        var route=new GuiSalesRoutes(driver);
        switch(stage){
            case "ac03-offers" -> route.offers();
            case "ac03-exchange-first" -> route.mixed(false);
            case "ac03-refund-first" -> route.mixed(true);
            case "ac05" -> route.vouchers();
            case "ac05-reopen" -> route.reopen();
            default -> throw new IllegalArgumentException("Unknown sales route "+stage);
        }
    }
    private static String key(){return Store.key();}
    private static BigDecimal money(String s){return new BigDecimal(s);}
    private void product(Store.Session manager,String code,String name,String englishName,String price,int count){
        var inv=new Inventory(store);
        inv.saveProduct(manager,key(),new Inventory.ProductEdit(code,name,"件",money(price),null,0,englishName,"item",name,"件"));
        inv.opening(manager,key(),Store.id("OPEN"),new Inventory.StockForm(code,"S",count,"Counted sealed display units"));
    }
    private long count(String sql,Object...args){
        return store.read(d.ui.session(),(c,a)->Sql.count(c,sql,args));
    }
    private long ordinal(){return count("select last_ordinal from commit_counter");}
    private int size(String table)throws Exception{return d.edt(()->d.table(table).getRowCount());}
    private String cell(String table,int r,int c)throws Exception{return d.edt(()->String.valueOf(d.table(table).getValueAt(r,c)));}
    private void sign(String user)throws Exception{d.click("logout");d.login(user);}
    private void history(String target)throws Exception{
        d.click("nav.history");d.type("history.query",target);d.click("history.find");
    }
    private void historyDetail(String target)throws Exception{
        history(target);d.row("history.list",0);d.click("history.open");
    }
    private void captureRows(String target)throws Exception{
        var result=store.read(d.ui.session(),(c,a)->Sql.rows(c,"select i.kind,i.request_key,r.commit_ordinal,r.receipt_snapshot from op_intent i left join op_result r on i.request_key=r.request_key where i.target_id=? order by r.commit_ordinal",target));
        d.log("target="+target+" | requests/posted effects="+Store.json(result));
        var traces=store.read(d.ui.session(),(c,a)->Sql.rows(c,"select t.draft_id,t.event_id,e.version,t.reader_id,t.sale_id,t.request_key,e.detail_snapshot from read_trace t join doc_event e on e.event_id=t.event_id where t.draft_id=? order by e.version",target));
        if(!traces.isEmpty())d.log("Controlled-read audit "+Store.json(traces));
    }
    private void stockBoxes(Store.Session manager){
        String[] names={"青禾方盒","晴湾方盒","林溪方盒"};
        String[] english={"Qinghe square box","Qingwan square box","Linxi square box"};
        for(int i=0;i<3;i++)product(manager,"8200030"+(i+1),names[i],english[i],"10.00",1);
    }
    private void putOffer(String id,Promotion.Kind kind)throws Exception{
        d.click("offer.new");d.type("offer.id",id);
        d.type("offer.scope","82000301,82000302,82000303");d.combo("offer.kind",kind);
        if(kind==Promotion.Kind.REDUCTION){d.type("offer.threshold","30.00");d.type("offer.reduction","10.00");}
        else d.type("offer.percent","90");
        d.click("offer.save");d.check(d.read("status").contains(id),"Saved promotion via GUI "+id);
    }
    private void offers()throws Exception{
        d.login("manager.demo");stockBoxes(d.ui.session());
        d.click("nav.offers");putOffer("REDUCE-10",Promotion.Kind.REDUCTION);putOffer("PAY-90",Promotion.Kind.PERCENT);
        d.check(size("offer.list")==2 && d.edt(()->GuiDriver.find(d.ui,"offer.threshold")==null),
                "Two saved promotions; percentage editor shows its own parameters");
        d.shot("ac03-promotion-editor");
        var wide=d.edt(()->d.ui.getSize());
        d.edt(()->{d.ui.setSize(820,700);d.ui.validate();return null;});
        d.row("offer.list",1);
        d.check(d.read("offer.id").equals("REDUCE-10") && d.read("offer.threshold").equals("30.00"),
                "Narrow editor loads the selected spend-and-save promotion");
        d.shot("ac03-promotion-editor-narrow");
        d.edt(()->{d.ui.setSize(wide);d.ui.validate();return null;});
        sign("clerk.a");d.click("nav.checkout");
        for(int n=1;n<=3;n++){
            d.type("sale.search","8200030"+n);d.click("sale.find");d.type("sale.qty","1");d.click("sale.add");
        }
        d.check(d.read("sale.amount").contains("20.00") && size("sale.lines")==3,"Three lines, winning checkout payable 20.00");
        List<String> discounts=new ArrayList<>();for(int i=0;i<3;i++)discounts.add(cell("sale.lines",i,4));
        Collections.sort(discounts);d.check(discounts.equals(List.of("3.33","3.33","3.34")),"Displayed discounts "+discounts);
        d.check(cell("sale.lines",0,0).equals("Qinghe square box") && cell("sale.lines",0,1).contains("item"),"English product and package unit");
        long languageOrdinal=ordinal();
        d.click("language");
        d.check(cell("sale.lines",0,0).equals("青禾方盒") && cell("sale.lines",0,1).contains("件"),"Chinese product and package unit");
        d.click("language");
        d.check(ordinal()==languageOrdinal && d.read("sale.amount").contains("20.00"),"Language changes retain basket and price without a write");
        d.shot("ac03-offer-comparison");long seq=ordinal();
        d.click("sale.confirm");
        String target=d.sourceId(d.read("sale.document").split(" +")[0]);d.check(ordinal()==seq+1,"Sale confirmation D2 "+seq+" -> "+ordinal());
        historyDetail(target);d.shot("ac03-offer-history");
        var snapshots=store.read(d.ui.session(),(c,a)->Sql.rows(c,"select s.line_id,s.discount_amount,s.paid_amount from sale_line s join doc_line l on s.line_id=l.line_id where l.document_id=? order by s.line_id",target));
        d.check(snapshots.stream().map(r->r.get("DISCOUNT_AMOUNT")).toList().equals(List.of(money("3.34"),money("3.33"),money("3.33"))),"Stable-line order "+snapshots);
        d.check(count("select count(*) from money_entry where document_id=? and amount_signed=20.00",target)==1,"Derby one +20.00 payment");
        captureRows(target);
        long beforeCheck=ordinal();d.click("nav.recovery");d.combo("recovery.kind","SALE_CONFIRM");
        d.type("recovery.target",target);d.click("recovery.check");
        d.check(d.read("recovery.state").equals("Posted") && d.read("recovery.evidence").contains("20.00")
                && ordinal()==beforeCheck,"Read-only payment check reports the collected 20.00 against the original receipt");
        d.shot("ac03-payment-check");
    }
    private void useVoucher(String exact)throws Exception{d.type("after.voucher",exact);d.click("after.read");}
    private void add(boolean exchange,int quantity)throws Exception{
        d.combo("after.kind",exchange?"EXCHANGE":"REFUND");d.type("after.qty",Integer.toString(quantity));
        d.type("after.reason","Changed selection");d.type("after.disposition","柜台留存，待交店长");
        if(exchange){d.type("after.replacement","82000402");d.type("after.outQty","1");}
        d.click("after.add");
    }
    private void mixed(boolean refundFirst)throws Exception{
        d.login("manager.demo");var manager=d.ui.session();
        product(manager,"82000401","混合结算原商品","Original item","4.00",3);
        product(manager,"82000402","替换商品","Replacement item","3.33",1);
        var sales=new Sales(store);
        sales.savePromotion(manager,new Promotion("REDUCE-2",Promotion.Kind.REDUCTION,null,money("12.00"),money("2.00"),null,
                "2000-01-01","2099-12-31",Set.of("82000401")),0,key());
        var b=store.login("clerk.b","DemoClerkB26");var items=List.of(new Sales.Item("SL-THREE","82000401",3));
        sales.confirm(b,"SALE-THREE",items,sales.quote(b,items),true,key());store.logout(b);
        sign("clerk.a");d.click("nav.after");String id=d.sourceId(d.read("after.id"));
        useVoucher("SL-THREE");d.check(cell("after.scope",0,8).equals("3") && cell("after.scope",0,9).equals("10.00"),"Initial original line 3 units / 10.00");
        d.click("after.process");add(!refundFirst,refundFirst?2:1);add(refundFirst,refundFirst?1:2);
        d.click("after.save");d.click("after.preview");d.check(d.read("after.settlement").contains("6.67"),"Net refund 6.67");
        d.check(cell("after.items",refundFirst?1:0,5).equals("3.33"),"Exchange credit 3.33 regardless of entered order");
        if(refundFirst){
            long beforeEdit=ordinal();d.click("after.edit");
            d.check(size("after.items")==3 && d.edt(()->GuiDriver.find(d.ui,"after.confirm")==null),
                    "Edit items retains all three lines and requires another preview");
            d.click("after.preview");
            d.check(ordinal()==beforeEdit && d.read("after.settlement").contains("6.67"),
                    "Editing and re-previewing preserves the original refund without a business write");
        }
        d.check(d.edt(()->{
            var table=d.table("after.items");
            return table.getRowCount()==3 && table.getVisibleRect().height>=3*table.getRowHeight();
        }),"The checkout-size window shows both surrendered lines and the replacement in the preview");
        d.shot(d.stage+"-preview");
        GuiAfterSaleHandoff.approveAndClaim(d,id);
        long seq=ordinal();
        d.click("after.confirm");d.check(d.read("after.application.facts").contains("Completed"),"After-sale completed in GUI "+id);
        d.check(ordinal()==seq+1,"Completed exactly once D2 "+seq+" -> "+ordinal());
        d.check(count("select count(*) from money_entry where document_id=? and amount_signed=-6.67",id)==1,"Exactly one -6.67");
        d.check(count("select count(*) from loss_record k join doc_line l on l.line_id=k.source_line_id where l.document_id=?",id)==2,"Two surrendered lines record disposition");
        d.check(store.read(d.ui.session(),(c,a)->Sql.balance(c,"82000402","S"))==0,"Issued last replacement from shelf");
        captureRows(id);d.tab("after.tabs",0);d.click("after.new");useVoucher("SL-THREE");
        d.check(cell("after.scope",0,8).equals("0") && cell("after.scope",0,9).equals("0.00"),"Current original line 0 units / 0.00");
        d.click("after.process");add(false,1);long before=ordinal();d.click("after.preview");
        d.check(d.read("status").toLowerCase(Locale.ROOT).contains("entitlement") && ordinal()==before,"Exhausted original refused, no new effects");
        d.shot(d.stage+"-exhausted");
    }
    private void seedThree()throws Exception{
        var manager=store.login("manager.demo","DemoManager26");stockBoxes(manager);store.logout(manager);
        var b=store.login("clerk.b","DemoClerkB26");var sales=new Sales(store);var items=new ArrayList<Sales.Item>();
        for(int i=1;i<=3;i++)items.add(new Sales.Item("SL-BOX-"+i,"8200030"+i,1));
        sales.confirm(b,"SALE-BOX",items,sales.quote(b,items),true,key());store.logout(b);
        var a=store.login("clerk.a","DemoClerkA26");var tissues=List.of(new Sales.Item("SL-MINE","82000001",1));
        sales.confirm(a,"SALE-MINE",tissues,sales.quote(a,tissues),true,key());store.logout(a);
    }
    private void vouchers()throws Exception{
        seedThree();d.login("clerk.a");history("SALE-BOX");d.check(size("history.list")==0,"Clerk A ordinary list excludes B's sale");
        history("SALE-MINE");d.check(size("history.list")==1,"Own history includes A's sale");
        d.click("nav.after");String first=d.sourceId(d.read("after.id"));useVoucher("SL-BOX-2");long seq=ordinal();
        d.check(size("after.scope")==1 && cell("after.scope",0,0).equals("SL-BOX-2"),"Line voucher returned only second line");
        d.click("after.replay");d.check(size("after.scope")==1 && ordinal()==seq,"Original read replay remains one event");
        d.shot("ac05-single-line");useVoucher("SL-BOX-2");d.check(ordinal()==seq+1,"Independent second read has its own trace");
        captureRows(first);d.confirm("after.cancel");d.check(count("select count(*) from read_trace where draft_id=?",first)==2,"Two immutable traces retained on cancelled draft");
        String whole=d.sourceId(d.read("after.id"));useVoucher("SALE-BOX");d.check(size("after.scope")==3,"Exact sale voucher returns three rows");
        seq=ordinal();d.click("after.replay");d.check(ordinal()==seq,"Whole-voucher replay reuses trace");
        d.shot("ac05-whole-sale");captureRows(whole);d.confirm("after.cancel");
        String empty=d.sourceId(d.read("after.id"));d.tab("after.tabs",1);d.click("after.save");d.confirm("after.cancel");
        d.check(count("select count(*) from document where document_id=?",empty)==0,"Saved, untraced empty draft deleted");
        String failed=d.sourceId(d.read("after.id"));seq=ordinal();
        store.faults(point->{if(point.equals("TRACE"))throw new IllegalStateException("Injected trace rollback");});
        try{useVoucher("SALE-BOX");}finally{store.faults(null);}
        d.check(size("after.scope")==0 && d.read("status").contains("Read incomplete") && ordinal()==seq,"Trace failure discloses zero lines and commits zero events");
        d.check(count("select count(*) from read_trace where draft_id=?",failed)==0,"Failed read has no saved scope");
        d.shot("ac05-trace-failed");
        String lost=d.sourceId(d.read("after.id"));store.faults(point->{if(point.equals("AFTER_COMMIT"))throw new IllegalStateException("Dropped read reply");});
        try{useVoucher("SL-BOX-2");}finally{store.faults(null);}
        d.check(size("after.scope")==0 && count("select count(*) from read_trace where draft_id=?",lost)==1,"Dropped read response has one trace and zero disclosed rows");
        d.log("Lost read awaits reopen, draft="+lost);
        for(String role:List.of("manager.demo","admin.demo")){
            sign(role);history("SALE-BOX");d.check(size("history.list")==1,role+" sees B's original sale in store history");
            history("SALE-MINE");d.check(size("history.list")==1,role+" sees A's sale in store history");
        }
    }
    private void reopen()throws Exception{
        d.login("clerk.a");
        var row=store.read(d.ui.session(),(c,a)->Sql.one(c,"select t.draft_id,t.request_key,r.receipt_snapshot from read_trace t join document d on d.document_id=t.draft_id join op_result r on r.request_key=t.request_key where d.status='DRAFT' and t.reader_id='clerk.a' and t.sale_id='SALE-BOX'"));
        String draft=(String)row.get("DRAFT_ID");String snapshot=(String)row.get("RECEIPT_SNAPSHOT");
        d.check(!snapshot.contains("SL-BOX") && !snapshot.contains("paid"),"Generic operation receipt contains no original-sale line projection");
        d.click("nav.after");d.type("after.id",draft);d.click("after.open");d.click("after.replay");
        d.check(size("after.scope")==1 && cell("after.scope",0,0).equals("SL-BOX-2"),"Reauthorized post-restart replay returns original single line");
        d.check(count("select count(*) from read_trace where draft_id=?",draft)==1,"No duplicate trace after restart at "+row.get("REQUEST_KEY"));
        d.shot("ac05-reopened-trace");d.confirm("after.cancel");captureRows(draft);
    }
}
