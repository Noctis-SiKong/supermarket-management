package nz.ac.aut.pdc.p2;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.util.*;
import javax.swing.JButton;

/** Drives the actual transfer controls and cross-checks each result on its Derby connection. */
public final class TransferAuditProbe {
    private static final String A="82000908", B="82000909", TISSUE="82000001";
    private final GuiDriver g;
    private final Store store;
    private final Store.Session manager;
    private TransferAuditProbe(GuiDriver g){
        this.g=g;store=g.ui.store();manager=store.login("manager.demo","DemoManager26");
    }
    public static void main(String[] args){
        GuiDriver.launch(args,(g,stage)->{
            g.login(stage.equals("transfer-old-response")?"manager.demo":"clerk.a");
            g.click("nav.inventory");g.tab("inventory.tabs",1);
            new TransferAuditProbe(g).run(stage);
        });
    }
    private void run(String stage)throws Exception{
        switch(stage){
            case "transfer-old-response"->lost(TISSUE,10,5,false);
            case "transfer-lost","transfer-unknown"->{seed(A,6);lost(A,6,0,stage.equals("transfer-unknown"));}
            case "transfer-reopen","multi-reopen"->reopen(stage.equals("multi-reopen"));
            case "transfer-rollback"->rollback();
            case "transfer-balances"->confirmedBalances();
            case "transfer-multi"->multi();
            default->throw new IllegalArgumentException(stage);
        }
    }
    private void seed(String code,int units){
        var inv=new Inventory(store);
        inv.saveProduct(manager,Store.key(),new Inventory.ProductEdit(code,"Transfer sample "+code,"piece",new BigDecimal("4.00"),"",0));
        inv.opening(manager,Store.key(),store.number("OPEN"),new Inventory.StockForm(code,"W",units,"Opening count"));
    }
    private void stock(String code,long w,long s)throws Exception{
        var product=new Inventory(store).products(manager,code).get(0);
        g.check(product.warehouse()==w&&product.shelf()==s,code+" W/S="+product.warehouse()+"/"+product.shelf());
    }
    private void enter(String code,int n)throws Exception{g.type("stock.barcode",code);g.type("stock.quantity",""+n);}
    private long d2(){return store.read(manager,(c,a)->Sql.count(c,"SELECT last_ordinal FROM commit_counter"));}
    private void fault(String point){
        store.faults(observed->{if(point.equals(observed))throw new IllegalStateException("Injected "+point);});
    }
    private void balances(String text,String w,String s)throws Exception{
        g.check(text.contains("Warehouse "+w)&&text.contains("Shelf "+s),"Transfer screen: "+text.replace('\n',' '));
    }
    private String key(String target){
        return store.read(manager,(c,a)->(String)Sql.one(c,"SELECT request_key FROM op_intent WHERE kind='TRANSFER' AND target_id=?",target).get("REQUEST_KEY"));
    }
    private void persist(String target)throws Exception{
        Files.writeString(g.output.resolve("original-transfer.txt"),target+"\n"+key(target)+"\n"+d2());
    }
    private void facts(String target,int count,long ordinal)throws Exception{
        var facts=store.read(manager,(c,a)->Sql.rows(c,
                "SELECT l.line_id,l.barcode,l.quantity,s.position,s.quantity_delta,s.transfer_key,r.request_key,r.commit_ordinal,"+
                "CASE WHEN r.completed_at=d.confirmed_at THEN 1 ELSE 0 END AS same_time,d.confirmed_by FROM document d "+
                "JOIN doc_line l ON d.document_id=l.document_id JOIN stock_entry s ON s.source_line_id=l.line_id "+
                "JOIN op_result r ON r.document_id=d.document_id AND r.commit_ordinal=s.commit_ordinal WHERE d.document_id=? ORDER BY l.line_id,s.position",target));
        var groups=new HashSet<List<Object>>();
        var lines=new HashSet<Object>();
        for(var r:facts){
            lines.add(r.get("LINE_ID"));groups.add(List.of(r.get("LINE_ID"),r.get("POSITION")));
            int n=((Number)r.get("QUANTITY")).intValue();
            if(!r.get("LINE_ID").equals(r.get("TRANSFER_KEY"))||((Number)r.get("COMMIT_ORDINAL")).longValue()!=ordinal||
                    ((Number)r.get("SAME_TIME")).intValue()!=1||((Number)r.get("QUANTITY_DELTA")).intValue()!=
                    (r.get("POSITION").equals("W")?-n:n))throw new AssertionError(r);
        }
        long docs=store.read(manager,(c,a)->Sql.count(c,"SELECT COUNT(*) FROM document WHERE document_id=?",target));
        long outputs=store.read(manager,(c,a)->Sql.count(c,"SELECT COUNT(*) FROM op_result WHERE document_id=?",target));
        g.check(docs==(count>0?1:0)&&outputs==docs&&lines.size()==count&&groups.size()==count*2&&facts.size()==count*2,
                "target "+target+" key "+key(target)+" documents="+docs+" receipts="+outputs+" lines="+count+" legs="+facts);
        g.check(d2()==ordinal,"D2="+ordinal);
    }
    private void lost(String code,int w,int s,boolean queryFails)throws Exception{
        stock(code,w,s);long before=d2();enter(code,3);g.click("stock.preview");
        fault("AFTER_COMMIT");g.click("stock.confirm");
        String target=g.sourceId(g.read("stock.target"));stock(code,w-3,s+3);facts(target,1,before+1);
        store.faults(null);
        if(queryFails){
            fault("TRANSFER_LOOKUP");g.click("stock.confirm");g.click("stock.lookup");
            g.check(g.read("status").contains("Outcome pending"),"Only lookup during failed reconciliation: "+g.read("status"));
            for(String id:List.of("stock.preview","stock.add","stock.cancel","stock.quantity"))
                g.check(!g.edt(()->g.component(id).isEnabled()),"Locked "+id);
            stock(code,w-3,s+3);facts(target,1,before+1);store.faults(null);
        }
        g.click("stock.confirm"); // Same button that previously created the duplicate.
        g.check(g.read("status").contains(g.visibleId(target))&&g.read("status").contains("Posted"),"Original result from the second button press: "+g.read("status"));
        g.click("stock.confirm");g.click("stock.lookup");
        balances(g.read("stock.previewText"),w+" → "+(w-3),s+" → "+(s+3));stock(code,w-3,s+3);
        facts(target,1,before+1);persist(target);g.shot(g.stage);
    }
    private void rollback()throws Exception{
        seed(A,6);long before=d2();enter(A,3);g.click("stock.preview");
        fault("TRANSFER_BEFORE_SHELF");g.click("stock.confirm");store.faults(null);
        String target=g.sourceId(g.read("stock.target")),key=key(target);g.click("stock.lookup");
        g.check(g.read("status").contains("No stock was posted")&&g.read("stock.confirm").contains("Retry"),"Reliable rollback: "+g.read("status"));
        stock(A,6,0);facts(target,0,before);
        g.check(g.table("stock.lines").getValueAt(0,0).equals(A),"Original quantity and barcode restored for active retry");
        g.click("stock.confirm");g.check(key.equals(key(target)),"Active retry kept "+key);
        stock(A,3,3);facts(target,1,before+1);g.shot("transfer-retried");
    }
    private void confirmedBalances()throws Exception{
        long before=d2();stock(TISSUE,10,5);enter(TISSUE,2);g.click("stock.preview");
        balances(g.read("stock.previewText"),"10 → 8","5 → 7");
        var inv=new Inventory(store);
        var deliveries=new Receipt(store);String delivery=store.number("RCV");
        var receipt=new Receipt.Form(List.of(new Receipt.Line(Store.id("RL"),TISSUE,3)),"",List.of());
        deliveries.save(manager,Store.key(),delivery,0,null,receipt,Map.of());
        deliveries.submit(manager,Store.key(),delivery,1,null);
        deliveries.approve(manager,Store.key(),delivery,2,"Verified three packs");
        g.log("manager.demo approved "+delivery+" after clerk.a preview");stock(TISSUE,13,5);
        g.click("stock.confirm");String target=g.sourceId(g.read("stock.target"));facts(target,1,before+4);
        balances(g.read("stock.previewText"),"13 → 11","5 → 7");stock(TISSUE,11,7);
        inv.opening(manager,Store.key(),store.number("OPEN"),new Inventory.StockForm(TISSUE,"W",2,"Later opening"));
        g.click("stock.lookup");balances(g.read("stock.previewText"),"13 → 11","5 → 7");stock(TISSUE,13,7);
        g.check(d2()==before+5,"Lookup added no successful ordinal");g.shot("transfer-committed-balances");
    }
    private void add(String code,int n)throws Exception{enter(code,n);g.click("stock.add");}
    private void multi()throws Exception{
        seed(A,3);seed(B,2);long before=d2();
        add(A,2);add(A,2);add(B,1);g.click("stock.preview");
        g.check(g.read("status").contains("4 requested, 3 available"),"Whole document rejected: "+g.read("status"));
        g.check(!g.edt(()->((JButton)g.component("stock.confirm")).isEnabled()),"Rejected form cannot post");
        stock(A,3,0);stock(B,2,0);g.check(before==d2(),"Rejected preview kept D2");
        g.row("stock.lines",1);g.type("stock.quantity","1");g.click("stock.update");
        g.click("stock.preview");g.click("stock.confirm");String target=g.sourceId(g.read("stock.target"));
        facts(target,3,before+1);stock(A,0,3);stock(B,1,1);
        g.click("stock.confirm");g.click("stock.lookup");facts(target,3,before+1);
        var check=new Transfers(store).lookup(g.ui.session(),target,null);
        new Transfers(store).confirm(g.ui.session(),check.operation());facts(target,3,before+1);
        persist(target);g.shot("transfer-three-lines");
    }
    private void reopen(boolean multi)throws Exception{
        var original=Files.readAllLines(g.output.resolve("original-transfer.txt"));
        String target=original.get(0);long ordinal=Long.parseLong(original.get(2));
        g.type("stock.target",target);g.click("stock.lookup");
        g.check(g.read("status").contains("Posted")&&g.read("status").contains(g.visibleId(target)),"Original after restart "+g.read("status"));
        g.check(original.get(1).equals(key(target)),"Same saved request "+original.get(1));g.click("stock.confirm");
        facts(target,multi?3:1,ordinal);stock(A,multi?0:3,3);if(multi)stock(B,1,1);
    }
}
