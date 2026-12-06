package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.plaf.basic.ComboPopup;

/** Select by the visible receipt clues first, then compare the exact number and authorized evidence. */
public final class DocumentChoiceProbe {
    private static final String BRAND_EN="Amberhill Orchard Cooperative Reserve Mango juice",
            BRAND_ZH="琥珀山果园合作社典藏系列芒果汁", BARCODE="08260031";
    private final GuiDriver g;
    private final Store store;
    private final Receipt receipts;
    private DocumentChoiceProbe(GuiDriver g){this.g=g;store=g.ui.store();receipts=new Receipt(store);}
    public static void main(String[] args){
        GuiDriver.launch(args,(g,stage)->{
            var probe=new DocumentChoiceProbe(g);
            switch(stage){
                case "choice-after-denied" -> {
                    g.login("clerk.a");g.click("nav.after");String other=g.read("after.id");
                    g.type("after.voucher","SL-DEMO-01");g.click("after.read");
                    g.click("logout");g.login("clerk.b");g.click("nav.after");probe.deniedDraft(other);
                }
                case "choice-loss-unavailable" -> {
                    g.login("manager.demo");
                    String id=probe.pendingLoss(g.ui.session());
                    g.click("nav.inventory");g.tab("inventory.tabs",3);probe.missingLoss(id);
                }
                case "document-choices" -> probe.run();
                default -> throw new IllegalArgumentException("Unknown stage "+stage);
            }
        });
    }
    private void run()throws Exception{
        g.login("manager.demo");
        var manager=g.ui.session();
        g.ui.inventory.saveProduct(manager,Store.key(),new Inventory.ProductEdit(BARCODE,BRAND_ZH,"瓶",
                new BigDecimal("4.00"),"",0,BRAND_EN,"bottle",BRAND_ZH,"瓶"));
        String id=receipt(manager,BARCODE,6,0x20c15b);
        String second=receipt(manager,"82000001",3,0x264763);
        var original=receipts.open(manager,id);
        g.check(original.registrationDay().equals(receipts.open(manager,second).registrationDay()),
                "Independent same-day pending receipts "+id+" and "+second+" registered on "+original.registrationDay());
        String digest=ReceiptImage.hash(receipts.readImage(manager,id,original.version(),1));
        var beforeSelection=ledger();
        g.click("nav.inventory");g.click("receipt.refresh");
        for(boolean chinese:new boolean[]{false,true}){
            g.click(chinese?"language.zh":"language.en");
            for(int width:new int[]{1160,740}){
                g.edt(()->{g.ui.setSize(width,width==1160?780:690);g.ui.validate();return null;});
                var labels=popup("receipt.documents","receipts-"+(chinese?"zh":"en")+"-"+width);
                String clue=chinese?BRAND_ZH:BRAND_EN;
                var found=labels.stream().filter(x->x.contains(original.registrationDay().toString())&&x.contains(clue)).toList();
                g.check(found.size()==1&&found.get(0).contains(chinese?"待审核":"Pending review"),
                        "One visible date/product match before opening: "+found);
                choose("receipt.documents",labels.indexOf(found.get(0)));g.click("receipt.open");
                g.check(g.read("receipt.id").equals(g.visibleId(id))&&g.table("receipt.lines").getValueAt(0,0).equals(clue),
                        "Chosen receipt matches first visible product and full original number "+id);
            }
        }
        g.type("receipt.id",second);g.click("receipt.open");
        g.type("receipt.id",id);g.click("receipt.open");
        var page=g.edt(()->(ReceiptPage)SwingUtilities.getAncestorOfClass(ReceiptPage.class,g.component("receipt.id")));
        g.check(original.equals(page.view)&&digest.equals(ReceiptImage.hash(receipts.readImage(manager,id,page.view.version(),1))),
                "Exact original and clue selection agree on "+id+", registrar "+original.registrar()+", version "+original.version()+", SHA-256 "+digest);
        g.check(beforeSelection.equals(ledger()),"Choosing, switching language, and opening by number preserved "+beforeSelection);
        g.click("language.en");g.edt(()->{g.ui.setSize(1160,780);g.ui.validate();return null;});
        returnedSubmission(manager,second);
        String opening=store.number("OPEN");
        g.ui.inventory.opening(manager,Store.key(),opening,new Inventory.StockForm("82000001","W",4,"Handover"));
        String loss=pendingLoss(manager);
        g.tab("inventory.tabs",1);g.combo("stock.mode","OPENING");
        var entries=popup("stock.recent","opening-entries");
        g.check(entries.stream().anyMatch(s->s.contains("4 packs")&&s.contains(g.visibleId(opening))&&s.contains("Opening stock")),"Opening list has registered date, item and units: "+entries);
        g.tab("inventory.tabs",3);
        var losses=popup("loss.recent","loss-entries");
        g.check(losses.stream().anyMatch(s->s.contains("2 packs")&&s.contains(g.visibleId(loss))&&s.contains("Goods lost")),"Loss list distinguishes the stock write: "+losses);
        missingLoss(loss);
        var a=store.login("clerk.a","DemoClerkA26");var b=store.login("clerk.b","DemoClerkB26");
        String mine=store.number("TR"),other=store.number("TR");
        g.ui.inventory.confirmTransfer(a,Store.key(),mine,new Inventory.StockForm("82000001","W",1));
        g.ui.inventory.confirmTransfer(b,Store.key(),other,new Inventory.StockForm("82000001","W",1));
        var sale=new Sales(store);
        var basket=List.of(new Sales.Item(store.number("SL"),"82000001",1),new Sales.Item(store.number("SL"),"82000004",1));
        String theirSale=store.number("SALE"),mySale=store.number("SALE");
        sale.confirm(b,theirSale,basket,sale.quote(b,basket),true,Store.key());
        var ownBasket=List.of(new Sales.Item(store.number("SL"),"82000001",1));
        sale.confirm(a,mySale,ownBasket,sale.quote(a,ownBasket),true,Store.key());
        store.logout(a);store.logout(b);
        g.click("logout");g.login("clerk.a");g.click("nav.inventory");g.tab("inventory.tabs",1);
        var transfers=popup("stock.recent","my-transfers");
        g.check(transfers.stream().anyMatch(s->s.contains(g.visibleId(mine))&&s.contains("1 pack"))&&transfers.stream().noneMatch(s->s.contains(g.visibleId(other))),
                "Own transfer is identifiable; other clerk's transfer absent: "+transfers);
        g.type("stock.target",other);g.click("stock.lookup");
        g.check(g.read("status").contains("unavailable") && g.edt(()->GuiDriver.find(g.ui,"stock.previewText")==null),
                "Exact foreign transfer has no accessible result or visible preview");
        g.click("nav.history");g.type("history.query",mySale);g.click("history.find");
        g.check(g.table("history.list").getRowCount()==1,"Own sale visible by its number "+mySale);
        g.type("history.query",theirSale);g.click("history.find");
        g.check(g.table("history.list").getRowCount()==0,"Other clerk's sale absent from ordinary history "+theirSale);
        g.click("history.open");g.check(g.read("status").contains("unavailable"),"Exact foreign history open denied");
        g.click("nav.recovery");g.click("recovery.scan");
        JTable money=g.table("recovery.results");
        boolean hasOwn=false;
        for(int row=0;row<money.getRowCount();row++){
            g.check(!g.visibleId(theirSale).equals(money.getValueAt(row,0)),"Reconciliation list excludes foreign sale");
            if(g.visibleId(mySale).equals(money.getValueAt(row,0)))hasOwn="Posted".equals(money.getValueAt(row,2))&&"+4.00".equals(money.getValueAt(row,3));
        }
        g.check(hasOwn,"Reconciled sale shows posted status and supported +4.00 before choosing");g.shot("my-reconciliation");
        g.combo("recovery.kind","SALE_CONFIRM");g.type("recovery.target",theirSale);g.click("recovery.check");
        g.check(g.read("status").contains("unavailable") && g.edt(()->GuiDriver.find(g.ui,"recovery.evidence")==null),
                "Exact foreign payment lookup returned no amount");
        g.click("nav.after");String draft=g.read("after.id");long before=traces(draft);
        g.type("after.voucher",basket.get(1).lineId());g.click("after.read");
        g.check(g.table("after.scope").getRowCount()==1&&g.table("after.scope").getValueAt(0,0).equals(basket.get(1).lineId())
                &&traces(draft)==before+1,"Second-line voucher disclosed only its traced line "+basket.get(1).lineId());
        var draftChoices=popup("after.drafts","my-drafts");
        g.check(draftChoices.stream().anyMatch(s->s.contains(draft)&&s.contains("Draft")&&s.contains("Voucher read"))
                &&draftChoices.stream().noneMatch(s->s.contains(g.visibleId(theirSale))||s.contains(basket.get(1).lineId()))
                &&traces(draft)==before+1,"Draft selector shows owned state without redisclosing the other clerk's original");
        g.type("after.voucher",theirSale);g.click("after.read");
        g.check(g.table("after.scope").getRowCount()==2&&traces(draft)==before+2,"Whole-sale voucher produced its own trace and authorized two lines");
        g.shot("authorized-voucher-scope");g.click("logout");g.login("clerk.b");g.click("nav.after");
        var theirs=popup("after.drafts",null);g.check(theirs.stream().noneMatch(s->s.contains(draft)),"Different clerk cannot enumerate the draft");
        g.type("after.id",draft);g.click("after.open");
        g.check(g.table("after.scope").getRowCount()==0&&g.read("status").contains("unavailable"),"Different clerk denied exact draft reopen without disclosing lines");
        deniedDraft(draft);
    }
    private String pendingLoss(Store.Session manager){
        String id=store.number("LOSS");
        new Loss(store).record(manager,Store.key(),id,new Loss.Form("82000001","W",2,"Damaged","Held for collection",true));
        return id;
    }
    private void missingLoss(String loss)throws Exception{
        g.type("loss.document",loss);g.click("loss.open");
        g.type("loss.disposition","Collection at the loading bay");
        var before=ledger();g.type("loss.document","LOSS-000000");g.click("loss.open");
        String number=g.read("loss.document"),status=g.read("status");
        g.log("Rejected loss lookup. Expected active "+loss+", field "+number+", message "+status+", facts "+ledger());
        g.check(number.equals(g.visibleId(loss))&&status.contains(g.visibleId(loss)),"The original loss is identified when another number cannot be opened");
        g.check(g.read("loss.current").contains(g.visibleId(loss))&&g.read("loss.disposition").equals("Collection at the loading bay")
                &&g.edt(()->g.component("loss.dispose").isEnabled()),"Current loss and unsubmitted disposition remain available");
        g.check(before.equals(ledger())&&new Loss(store).open(g.ui.session(),loss).state().equals("PENDING"),"Lookup did not record disposition, money or stock: "+before);
        g.shot("unavailable-loss-original-form");
    }
    private void deniedDraft(String foreign)throws Exception{
        String own=g.read("after.id");g.type("after.voucher","SL-DEMO-01");g.click("after.read");
        g.click("after.process");g.combo("after.kind","REFUND");g.type("after.reason","Unopened return");
        g.type("after.disposition","Inspection bench");g.click("after.add");g.click("after.preview");
        String quote=g.read("after.settlement");var saved=g.ui.after.draft(g.ui.session(),g.sourceId(own));
        g.check(quote.contains("8.00")&&saved.input().surrenders().isEmpty(),"Current clerk has a priced, unsaved return on "+own+", quote "+quote);
        var before=ledger();g.type("after.id",foreign);g.click("after.open");
        String number=g.read("after.id"),status=g.read("status");
        g.log("Rejected draft "+foreign+". Expected active "+own+", field "+number+", message "+status+", facts "+ledger());
        g.check(number.equals(own)&&status.contains("unavailable")&&status.contains(own),"Rejected number restored to the current clerk's original draft");
        g.check(g.read("after.current").contains(own)&&g.read("after.settlement").equals(quote)
                &&g.table("after.items").getRowCount()==1&&"Inspection bench".equals(g.table("after.items").getValueAt(0,4)),
                "Original draft, unsubmitted line, disposition and settlement stay together");
        g.shot("denied-draft-original-form");g.tab("after.tabs",0);
        g.check(g.table("after.scope").getRowCount()==1&&"SL-DEMO-01".equals(g.table("after.scope").getValueAt(0,0)),
                "Only the previous authorized line remains visible");
        g.check(before.equals(ledger())&&saved.equals(g.ui.after.draft(g.ui.session(),g.sourceId(own))),"Refusal preserved receipts, stock, money, traces, draft and commit sequence: "+before);
    }
    private void returnedSubmission(Store.Session manager,String target)throws Exception{
        g.type("receipt.id",target);g.click("receipt.open");var original=receipts.open(manager,target);
        g.type("receipt.reviewOpinion","Check quantity");g.combo("receipt.assignee","clerk.a");g.click("receipt.return");
        g.check(g.read("status").contains("Returned for correction"),"Successful return acknowledged on original number "+target);
        var a=store.login("clerk.a","DemoClerkA26");
        try{
            var assigned=receipts.open(a,target);var line=assigned.form().lines().get(0);var slot=assigned.form().images().get(0);
            var replacement=image(0xf7cd23);
            var updated=new Receipt.Form(List.of(new Receipt.Line(line.id(),line.barcode(),2)),"Second count",
                    List.of(Receipt.Slot.selected(slot.id(),2,replacement)));
            receipts.save(a,Store.key(),target,assigned.version(),assigned.round(),updated,Map.of(slot.id(),replacement));
            g.type("receipt.id",target);g.click("receipt.open");
            var page=g.edt(()->(ReceiptPage)SwingUtilities.getAncestorOfClass(ReceiptPage.class,g.component("receipt.id")));
            g.check(g.table("receipt.lines").getValueAt(0,2).toString().startsWith("3") && original.form().equals(page.view.form())
                    && g.read("receipt.returnReason").contains("Check quantity") && g.read("receipt.returnReason").contains("Clerk A")
                    && ReceiptImage.hash(page.image(0)).equals(slot.digest()),
                    "Reviewer still sees 3 / original image "+slot.digest()+", return opinion and assigned clerk");
            g.shot("reviewer-submitted-form");
            var clerkView=receipts.open(a,target);
            g.check(clerkView.form().equals(updated)&&ReceiptImage.hash(receipts.readImage(a,target,clerkView.formVersion(),1)).equals(replacement.digest()),
                    "Assigned clerk's saved 2 / replacement "+replacement.digest()+" remains in this round");
            receipts.submit(a,Store.key(),target,clerkView.version(),clerkView.round());
            g.click("receipt.open");
            g.check(g.table("receipt.lines").getValueAt(0,2).toString().startsWith("2") && ReceiptImage.hash(page.image(0)).equals(replacement.digest()),
                    "Reviewer receives 2 / replacement only on the new submission");
        }finally{store.logout(a);}
    }

    private Map<String,Object> ledger(){
        return store.read(g.ui.session(),(c,actor)->Sql.one(c,"SELECT last_ordinal,"
                +"(SELECT COUNT(*) FROM stock_entry) AS movements,(SELECT COUNT(*) FROM money_entry) AS payments,"
                +"(SELECT COALESCE(SUM(amount_signed),0) FROM money_entry) AS net_money,"
                +"(SELECT COUNT(*) FROM read_trace) AS traces,(SELECT COUNT(*) FROM op_result) AS results,"
                +"(SELECT COUNT(*) FROM doc_event) AS events FROM commit_counter"));
    }
    private long traces(String draft){
        return store.read(g.ui.session(),(c,actor)->Sql.count(c,"SELECT COUNT(*) FROM read_trace WHERE draft_id=?",store.internalNumber(draft)));
    }
    private String receipt(Store.Session manager,String barcode,int units,int color)throws Exception{
        String id=store.number("RCV");
        var image=image(color);
        var slot=Receipt.Slot.selected(store.number("IMG"),1,image);
        var form=new Receipt.Form(List.of(new Receipt.Line(store.number("RL"),barcode,units)),"",List.of(slot));
        receipts.save(manager,Store.key(),id,0,null,form,Map.of(slot.id(),image));
        receipts.submit(manager,Store.key(),id,1,null);
        return id;
    }
    private ReceiptImage image(int color)throws Exception{
        var ticket=new BufferedImage(40,25,BufferedImage.TYPE_INT_RGB);
        Graphics2D ink=ticket.createGraphics();
        try{ink.setColor(new Color(color));ink.fillRect(0,0,ticket.getWidth(),ticket.getHeight());}
        finally{ink.dispose();}
        var bytes=new java.io.ByteArrayOutputStream();ImageIO.write(ticket,"png",bytes);
        return new ReceiptImage("note.png",bytes.toByteArray());
    }
    private void choose(String name,int index)throws Exception{
        g.edt(()->{var picker=(DocumentPicker)g.component(name);picker.showPopup();picker.setSelectedIndex(index);picker.hidePopup();return null;});
    }
    @SuppressWarnings({"unchecked","rawtypes"})
    private List<String> popup(String name,String shot)throws Exception{
        return g.edt(()->{
            DocumentPicker picker=(DocumentPicker)g.component(name);picker.showPopup();
            try{
                if(picker.getItemCount()==0)return List.of();
                var popup=(ComboPopup)picker.getAccessibleContext().getAccessibleChild(0);
                JList list=popup.getList();
                var labels=new ArrayList<String>();
                for(int i=0;i<picker.getItemCount();i++){
                    var text=(JTextArea)list.getCellRenderer().getListCellRendererComponent(list,picker.getItemAt(i),i,false,false);
                    String label=text.getText();
                    Rectangle cell=list.getCellBounds(i,i);text.setSize(cell.width,cell.height);
                    var end=text.modelToView2D(label.length());
                    g.check(end!=null&&end.getMaxY()<=cell.height+1,"Chooser text fits cell "+cell.width+"x"+cell.height+": "+label.replace('\n',' '));
                    labels.add(label);
                }
                if(shot!=null){
                    var window=new BufferedImage(g.ui.getWidth(),g.ui.getHeight(),BufferedImage.TYPE_INT_RGB);
                    Graphics2D ink=window.createGraphics();
                    try{
                        g.ui.paint(ink);
                        var component=(JComponent)popup;
                        Point pos=component.getLocationOnScreen(),base=g.ui.getLocationOnScreen();
                        ink.translate(pos.x-base.x,pos.y-base.y);component.paint(ink);
                    }finally{ink.dispose();}
                    ImageIO.write(window,"png",g.output.resolve(shot+".png").toFile());
                }
                return labels;
            }finally{picker.hidePopup();}
        });
    }
}
