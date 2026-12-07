package nz.ac.aut.pdc.p2;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import javax.swing.JCheckBox;

/** Exercises the audit's two-entry-path counterexample and the immutable closing balance in the delivered GUI. */
public final class AfterSaleAuditProbe {
    private static final String CUP="82000003", ORIGINAL="SL-DEMO-01", TISSUE="82000001", TRAVEL="82000004";
    private static final String DISPOSITION="Keep at the counter", REASON="Cracked rim";
    private final GuiDriver d;
    private final Store store;

    private AfterSaleAuditProbe(GuiDriver driver){d=driver;store=d.ui.store();}

    public static void main(String[] args){
        GuiDriver.launch(args,(driver,stage)->{
            var test=new AfterSaleAuditProbe(driver);
            driver.login("clerk.a");
            switch(stage){
                case "quality-direct" -> test.quality(false,false);
                case "quality-split" -> test.quality(true,false);
                case "quality-draft-save" -> test.quality(true,true);
                case "quality-draft-reopen" -> test.completeSaved();
                case "quality-history-reopen" -> test.historicalAccess();
                case "quality-mixed" -> test.mixed();
                default -> throw new IllegalArgumentException(stage);
            }
        });
    }
    private long count(String sql,Object... args){return store.read(d.ui.session(),(c,a)->Sql.count(c,sql,args));}
    private long shelf(String sku){return store.read(d.ui.session(),(c,a)->Sql.balance(c,sku,"S"));}
    private long ordinal(){return count("select last_ordinal from commit_counter");}
    private boolean checked(String key)throws Exception{return d.edt(()->((JCheckBox)d.component(key)).isSelected());}
    private void select(String key,boolean value)throws Exception{if(checked(key)!=value)d.click(key);}
    private String cell(int row,int col)throws Exception{return d.edt(()->d.table("after.items").getValueAt(row,col).toString());}
    private void price(){
        var manager=store.login("manager.demo","DemoManager26");
        try {
            Inventory inventory=new Inventory(store);var product=inventory.products(manager,CUP).get(0);
            inventory.saveProduct(manager,Store.key(),new Inventory.ProductEdit(CUP,product.name(),product.unit(),
                    new BigDecimal("10.00"),null,product.version()));
        } finally {store.logout(manager);}
    }
    private void voucher(String original)throws Exception{
        d.tab("after.tabs",0);d.type("after.voucher",original);d.click("after.read");
        d.check(d.table("after.scope").getRowCount()==1,"Voucher "+original+" disclosed exactly one original line");
        d.click("after.process");
    }
    private void surrender(boolean quality,String destination,String issue)throws Exception{
        d.combo("after.kind","EXCHANGE");d.type("after.qty","1");select("after.opened",quality);select("after.quality",quality);
        d.type("after.reason",quality?REASON:"Requested another product");d.type("after.disposition",destination);
        d.type("after.replacement",issue);d.type("after.outQty","1");d.click("after.add");
    }
    private void append(String code)throws Exception{
        d.type("after.replacement",code);d.type("after.outQty","1");d.click("after.more");
    }
    private void quality(boolean split,boolean leaveSaved)throws Exception{
        price();d.check(shelf(CUP)==2,"Seeded replacement shelf 2 at current price 10.00");
        if(split&&!leaveSaved)legacyDraft();
        d.click("nav.after");String id=d.sourceId(d.read("after.id"));voucher(ORIGINAL);surrender(true,DISPOSITION,split?"":CUP);
        if(leaveSaved){
            d.click("after.save");
            Files.writeString(d.output.resolve("quality-draft-id.txt"),id);
            long seq=ordinal();checkSavedFacts(id);
            d.click("language.zh");
            d.check(cell(0,3).contains("已开封")&&cell(0,3).contains("质量问题")&&cell(0,4).equals(DISPOSITION),
                    "Language switch retains the saved line, qualification and operator's disposition");
            d.click("language.en");d.check(ordinal()==seq,"Language switches do not advance D2 "+seq);
            return;
        }
        if(split)append(CUP);
        postEven(id);
        d.tab("after.tabs",0);d.click("after.new");voucher(ORIGINAL);
        d.check(!checked("after.opened")&&!checked("after.quality")&&d.read("after.reason").isEmpty()
                        &&d.read("after.disposition").isEmpty()&&d.read("after.replacement").isEmpty()
                        &&d.read("after.qty").equals("1")&&d.read("after.outQty").equals("1"),
                "New customer has fresh opened/quality, reason, disposition, replacement and quantities");
        d.combo("after.kind","REFUND");d.click("after.opened");d.type("after.reason","Changed mind");d.type("after.disposition","Counter");
        d.click("after.add");long seq=ordinal();d.click("after.preview");
        d.check(d.read("status").contains("Opened goods require a quality issue")&&ordinal()==seq&&shelf(CUP)==1,
                "Opened item with no quality problem refused; D2 "+seq+", S1");
    }
    private void legacyDraft()throws Exception{
        String id=store.number("AS");var service=d.ui.after;
        service.readOriginal(d.ui.session(),id,ORIGINAL,List.of(),Store.key());
        var item=new AfterSale.Surrender("AL-LEGACY",ORIGINAL,"EXCHANGE",1,true,true,REASON,DISPOSITION);
        var input=new AfterSale.Input(List.of(item),List.of(new AfterSale.Outgoing("OUT-LEGACY",CUP,1,null)));
        service.saveDraft(d.ui.session(),id,1,input,Store.key());
        long before=ordinal();
        try{service.preview(d.ui.session(),id,2,input);throw new AssertionError("Unpaired quality issue was priced as an ordinary exchange");}
        catch(IllegalArgumentException expected){d.check(expected.getMessage().contains("matching quality return"),"Unlinked same-product quality issue cannot charge a difference");}
        d.click("nav.after");d.type("after.id",id);d.click("after.open");d.tab("after.tabs",1);d.click("after.preview");
        d.check(d.read("after.settlement").contains("Zero difference")&&ordinal()==before,"Unique missing link recovered in form with no write");
        d.click("after.edit");d.click("after.save");
        var restored=service.draft(d.ui.session(),id).input().outgoing().get(0);
        d.check(restored.lineId().equals("OUT-LEGACY")&&restored.qualityLineId().equals(item.lineId()),"Explicit save retains original issue ID and recovered pair "+restored);
        d.confirm("after.cancel");d.check(shelf(CUP)==2,"Unused legacy draft cancellation leaves shelf 2");
    }
    private void checkSavedFacts(String id)throws Exception{
        var saved=d.ui.after.draft(d.ui.session(),id);
        var line=saved.input().surrenders().get(0);
        d.check(saved.input().outgoing().isEmpty()&&line.originalLineId().equals(ORIGINAL)&&line.quality()&&line.opened()
                &&line.disposition().equals(DISPOSITION)&&line.reason().equals(REASON),
                "Draft "+id+" v"+saved.version()+" preserves line "+line.lineId()+", opened / quality and actual disposition");
    }
    private void postEven(String id)throws Exception{
        d.click("after.save");d.click("after.preview");String settlement=d.read("after.settlement");
        d.check(settlement.contains("Zero difference")&&settlement.contains("0.00"),"GUI settlement for "+id+" is "+settlement);
        GuiAfterSaleHandoff.approveAndClaim(d,id);
        long before=ordinal();d.click("after.confirm");
        d.check(d.read("after.application.facts").contains("Completed")&&ordinal()==before+1,"GUI confirmed "+id+" D2 "+before+" -> "+ordinal());
        var facts=store.read(d.ui.session(),(c,a)->Sql.one(c,"""
            select r.source_line_id,r.original_sale_line_id,r.request_key,r.amount,r.opened,r.quality_problem,
                   p.quality_redemption_id,p.exchange_kind,k.disposition,l.quantity,op.commit_ordinal
            from redemption r join replacement p on p.quality_redemption_id=r.redemption_id
            join loss_record k on k.source_line_id=r.source_line_id join doc_line l on l.line_id=r.source_line_id
            join op_result op on op.request_key=r.request_key where r.aftersale_id=?
            """,id));
        d.check(ORIGINAL.equals(facts.get("ORIGINAL_SALE_LINE_ID"))&&facts.get("SOURCE_LINE_ID").equals(facts.get("QUALITY_REDEMPTION_ID"))
                        &&"QUALITY".equals(facts.get("EXCHANGE_KIND"))&&"8.00".equals(facts.get("AMOUNT").toString())
                        &&number(facts,"QUANTITY")==1&&number(facts,"OPENED")==1&&number(facts,"QUALITY_PROBLEM")==1
                        &&DISPOSITION.equals(facts.get("DISPOSITION")),
                "Original, unique quality pair, entitlement and disposition "+Store.json(facts));
        d.check(count("select count(*) from money_entry where document_id=? and amount_signed=0",id)==1
                        &&count("select count(*) from stock_entry where commit_ordinal=? and position='S' and quantity_delta=-1",ordinal())==1
                        &&count("select count(*) from stock_entry where commit_ordinal=?",ordinal())==1&&shelf(CUP)==1,
                "One zero settlement, one S-1, no returned stock, replacement S1");
        closing(id,ORIGINAL,1,"8.00");
    }
    private static int number(Map<String,Object> row,String key){return ((Number)row.get(key)).intValue();}
    private void closing(String id,String original,int qty,String amount)throws Exception{
        var rows=d.ui.history.detail(d.ui.session(),id).lines().stream().filter(l->original.equals(l.get("ORIGINAL_SALE_LINE_ID"))).toList();
        d.check(!rows.isEmpty()&&rows.stream().allMatch(l->number(l,"CLOSING_UNITS")==qty&&((BigDecimal)l.get("CLOSING_AMOUNT")).compareTo(new BigDecimal(amount))==0),
                id+" closing entitlement of "+original+" = "+qty+" / "+amount);
    }
    private String savedId()throws Exception{return Files.readString(d.output.resolve("quality-draft-id.txt")).trim();}
    private void completeSaved()throws Exception{
        String id=savedId();d.click("nav.after");d.type("after.id",id);d.click("after.open");checkSavedFacts(id);
        d.tab("after.tabs",1);
        d.check(cell(0,3).contains("Opened")&&cell(0,3).contains("Quality issue")&&cell(0,4).equals(DISPOSITION),
                "Reopened form retained visible facts and disposition");
        append(CUP);postEven(id);history(id);checkHistory(id);
        d.click("nav.after");d.tab("after.tabs",0);d.click("after.new");String later=d.sourceId(d.read("after.id"));voucher(ORIGINAL);
        d.combo("after.kind","REFUND");d.type("after.reason","Unused");d.type("after.disposition","Return to manager");
        d.click("after.add");d.click("after.save");d.click("after.preview");GuiAfterSaleHandoff.approveAndClaim(d,later);d.click("after.confirm");
        d.check(d.read("after.application.facts").contains("Completed")&&count("select count(*) from money_entry where document_id=? and amount_signed=-8",later)==1,
                "Later return "+later+" used the last unit and refunded 8.00");closing(later,ORIGINAL,0,"0.00");
    }
    private void history(String id)throws Exception{
        d.click("nav.history");d.type("history.query",id);d.click("history.find");d.row("history.list",0);d.click("history.open");
    }
    private void checkHistory(String id)throws Exception{
        String facts=d.read("history.detail");
        String regex=d.ui.isChinese()?"(?s).*该单办结时剩余\\s+1\\s+件\\s+/\\s+¥ 8\\.00.*":"(?s).*Remaining when this case closed\\s+1\\s+piece\\s+/\\s+¥ 8\\.00.*";
        d.check(facts.contains(id)&&facts.contains(ORIGINAL)&&facts.matches(regex)&&facts.contains(DISPOSITION),
                "Visible "+(d.ui.isChinese()?"Chinese":"English")+" original "+ORIGINAL+" at close 1 / 8.00 for "+id);
    }
    private void historicalAccess()throws Exception{
        String id=savedId();long before=ordinal();history(id);checkHistory(id);d.shot("closed-entitlement-en");
        d.click("language.zh");checkHistory(id);d.shot("closed-entitlement-zh");
        var manager=store.login("manager.demo","DemoManager26");var other=store.login("clerk.b","DemoClerkB26");
        try{
            var sale=d.ui.history.detail(manager,"SALE-DEMO-01").lines().get(0);
            d.check(number(sale,"REMAINING_UNITS")==0&&((BigDecimal)sale.get("REMAINING_AMOUNT")).signum()==0,"Current original entitlement 0 / 0.00");
            d.check(!d.ui.history.detail(manager,id).lines().isEmpty(),"Manager may read the after-sale");
            try{d.ui.history.detail(other,id);throw new AssertionError("Another clerk opened "+id);}
            catch(SecurityException expected){d.log("Other clerk denied after-sale details");}
            d.check(ordinal()==before,"Reading original and after-sale history is read-only at D2 "+before);
        }finally{store.logout(manager);store.logout(other);}
    }
    private void mixed()throws Exception{
        price();var other=store.login("clerk.b","DemoClerkB26");
        try {
            var basket=List.of(new Sales.Item("SL-TISSUE-AUDIT",TISSUE,2));
            d.ui.sales.confirm(other,"SALE-TISSUE-AUDIT",basket,d.ui.sales.quote(other,basket),true,Store.key());
        }finally{store.logout(other);}
        d.click("nav.after");String id=d.sourceId(d.read("after.id"));voucher(ORIGINAL);
        surrender(true,"Tray A","");surrender(true,"Tray B","");
        append(CUP);
        d.check(d.read("status").contains("Select the matching returned item")&&d.table("after.items").getRowCount()==2,
                "Two quality candidates require the clerk to choose a row");
        d.row("after.items",1);append(CUP);append(CUP);
        voucher("SL-TISSUE-AUDIT");surrender(false,"Bag C",TRAVEL);d.click("after.save");
        var saved=d.ui.after.draft(d.ui.session(),id).input();
        d.check(saved.outgoing().get(0).qualityLineId().equals(saved.surrenders().get(1).lineId())
                        &&saved.outgoing().get(1).qualityLineId().equals(saved.surrenders().get(0).lineId())
                        &&saved.outgoing().get(2).qualityLineId()==null,"Saved explicit pair to selected second line, then first; ordinary line separate");
        d.click("after.preview");d.check(d.read("after.settlement").contains("6.00"),"Only ordinary replacement 10 less tissue credit 4 is due");
        GuiAfterSaleHandoff.approveAndClaim(d,id);
        d.click("after.confirm");d.check(d.read("after.application.facts").contains("Completed"),"GUI completed mixed "+id);
        d.check(count("select count(*) from replacement where aftersale_id=? and quality_redemption_id is not null",id)==2
                        &&count("select count(*) from replacement where aftersale_id=? and quality_redemption_id is null",id)==1
                        &&count("select count(*) from money_entry where document_id=? and amount_signed=6",id)==1
                        &&shelf(CUP)==0&&shelf(TRAVEL)==2,"Two quality pairs at zero difference, one ordinary pair +6, cup S0 / travel S2");
        closing(id,ORIGINAL,0,"0.00");closing(id,"SL-TISSUE-AUDIT",1,"4.00");
        d.log("Mixed receipt "+id+" request/ordinal "+store.read(d.ui.session(),(c,a)->Sql.one(c,
                "select m.request_key,r.commit_ordinal from money_entry m join op_result r on r.request_key=m.request_key where m.document_id=?",id)));
    }
}
