package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import javax.swing.*;

/** Compares two pending deliveries and their originals at the same desktop window coordinates. */
public final class ReceiptImageLayoutProbe {
    private final GuiDriver g;
    private final Store store;
    private final Store.Session manager;
    private final Receipt receipts;
    private final List<ReceiptEvidenceSample> samples=ReceiptEvidenceSample.create();

    private record Delivery(Receipt.View receipt,List<ReceiptEvidenceSample> images) {}
    private record Layout(Rectangle canvas,Rectangle viewOriginal,Rectangle status) {}
    private record Preview(Layout layout,Rectangle fittedImage) {}

    private ReceiptImageLayoutProbe(GuiDriver gui) {
        g=gui;
        store=g.ui.store();
        manager=g.ui.session();
        receipts=new Receipt(store);
    }

    public static void main(String[] args) {
        GuiDriver.launch(args,(gui,stage)->{
            gui.login("manager.demo");
            new ReceiptImageLayoutProbe(gui).run();
        });
    }

    private void run() throws Exception {
        List<Receipt.Line> lines=ReceiptDrinks.register(store,manager);
        var shortImages=ReceiptEvidenceSample.create(true);
        Delivery shortReceipt=prepare(lines.subList(0,1),List.of(shortImages.get(0),shortImages.get(2)));
        Delivery longReceipt=prepare(lines,samples);
        var goods=ReceiptDrinks.GOODS;
        Delivery five=prepare(lines.subList(0,5),List.of(
                ReceiptEvidenceSample.make("五款饮品到货",1000,600,goods.subList(0,5))));
        Delivery six=prepare(lines.subList(0,6),List.of(
                ReceiptEvidenceSample.make("六款饮品到货",1000,600,goods.subList(0,3)),
                ReceiptEvidenceSample.make("六款饮品续页",600,1000,goods.subList(3,6))));
        g.click("language.zh");g.click("nav.inventory");g.tab("inventory.tabs",0);
        var ledger=ledger(manager,longReceipt.receipt().id());
        for(boolean narrow:List.of(false,true)){
            resize(narrow);
            String size=narrow?"narrow":"wide";
            Preview oneLine=measure(shortReceipt,narrow,"one-line");
            Preview fiveLines=measure(five,narrow,"five-lines");
            Preview sixLines=measure(six,narrow,null);
            Preview manyLines=measure(longReceipt,narrow,"long");
            g.check(fiveLines.fittedImage.width>oneLine.fittedImage.width
                            && fiveLines.fittedImage.height>oneLine.fittedImage.height,
                    "Five-line landscape has more visible image pixels than the single-line landscape: "
                            +oneLine.fittedImage.getSize()+" to "+fiveLines.fittedImage.getSize()+" ("+size+")");
            Layout shortLayout=oneLine.layout,mediumLayout=fiveLines.layout;
            g.check(mediumLayout.viewOriginal.y-mediumLayout.canvas.y > shortLayout.viewOriginal.y-shortLayout.canvas.y
                            && mediumLayout.status.y-mediumLayout.canvas.y > shortLayout.status.y-shortLayout.canvas.y,
                    "Original-image action and saved status follow the larger preview, "+size);
            g.check(fiveLines.layout.canvas.height<=sixLines.layout.canvas.height
                            && sixLines.layout.canvas.height<=manyLines.layout.canvas.height,
                    "Preview can grow until the visible table or window reaches capacity, "+size);
            g.check(manyLines.fittedImage.width>oneLine.fittedImage.width
                            && manyLines.fittedImage.height>oneLine.fittedImage.height,
                    "Actual landscape pixels increase from "+oneLine.fittedImage.getSize()+" to "+manyLines.fittedImage.getSize());
            if(narrow)g.tab("receipt.narrow",0);
            JTable table=g.table("receipt.lines");
            int row=table.getRowCount()-1;
            g.edt(()->{table.setRowSelectionInterval(row,row);table.scrollRectToVisible(table.getCellRect(row,0,true));return null;});
            String product=g.edt(()->table.getValueAt(row,0).toString());
            if(narrow)g.tab("receipt.narrow",1);
            selectImage(1);
            var port=g.edt(()->(JViewport)SwingUtilities.getAncestorOfClass(JViewport.class,table));
            Point linePosition=g.edt(port::getViewPosition);
            ReceiptOriginalViewerProbe.check(g,samples,size);
            if(narrow)g.check(g.edt(()->((JTabbedPane)g.component("receipt.narrow")).getSelectedIndex()==0),
                    "Closing the viewer returns directly to the selected delivery line");
            g.check(g.edt(()->table.getSelectedRow()==row && product.equals(table.getValueAt(row,0))
                    && table.getCellRect(row,0,true).intersects(port.getViewRect())
                    && Math.abs(linePosition.y-port.getViewPosition().y)<table.getRowHeight()),
                    "Viewer returned to "+longReceipt.receipt.id()+" / "+product+" at prior line scroll "+linePosition);
            g.shot("receipt-viewer-return-"+size+"-zh");
            if(narrow)g.tab("receipt.narrow",1);
            g.check(g.edt(()->((JComboBox<?>)g.component("receipt.images")).getSelectedIndex()==1),
                    "Page retains the second image after closing the viewer");
            g.click("language.en");
            g.shot("receipt-image-"+size+"-long-en");
            ReceiptOriginalViewerProbe.englishControls(g,samples.get(1),size);
            resize(!narrow);
            if(!narrow)g.tab("receipt.narrow",1);
            g.check(g.edt(()->table.getSelectedRow()==row && ((JComboBox<?>)g.component("receipt.images")).getSelectedIndex()==1),
                    "Changing window width retains selected product and ticket");
            open(shortReceipt.receipt().id(),narrow);
            g.shot("receipt-image-"+size+"-one-line-en");
            g.click("language.zh");
        }
        for(Delivery delivery:List.of(shortReceipt,longReceipt)){
            open(delivery.receipt.id(),false);
            ReceiptReviewAlignment.checkLayouts(g,"receipt-review-"+delivery.receipt.form().lines().size());
        }
        var after=ledger(manager,longReceipt.receipt().id());
        g.check(ledger.equals(after),"View, page, zoom, resize, language and close leave ledger unchanged: "+after);
        open("RCV-DEMO-01",true);
        g.check(g.edt(()->!((JButton)g.component("receipt.viewImage")).isEnabled()),"No original viewer for a receipt without images");
        open(five.receipt.id(),true);
        var single=g.openReceiptOriginal();
        try{g.check(g.edt(()->GuiDriver.find(single,"receipt.original.previous")==null
                &&GuiDriver.find(single,"receipt.original.next")==null),"Single image has no visible paging arrows");}
        finally{g.edt(()->{single.dispose();return null;});}
        checkRevokedRound(six);
    }

    private void resize(boolean narrow) throws Exception {
        g.edt(()->{g.ui.setSize(narrow?740:1160,narrow?690:780);g.ui.validate();return null;});
    }

    private void open(String id,boolean narrow) throws Exception {
        resize(narrow);
        g.type("receipt.id",id);g.click("receipt.open");
        if(narrow){g.tab("receipt.narrow",0);g.tab("receipt.narrow",1);}
    }

    private void selectImage(int index) throws Exception {
        g.edt(()->{((JComboBox<?>)g.component("receipt.images")).setSelectedIndex(index);g.ui.validate();return null;});
    }

    private Preview measure(Delivery delivery,boolean narrow,String capture) throws Exception {
        String id=delivery.receipt().id();
        open(id,narrow);
        Preview baseline=null;
        for(int slot=0;slot<delivery.images().size();slot++){
            if(delivery.images().size()>1)selectImage(slot);
            var sample=delivery.images().get(slot);
            // Bring the full figure into the page viewport at this scroll position.
            g.edt(()->{
                var action=(JButton)g.component("receipt.viewImage");
                ReceiptPage page=(ReceiptPage)SwingUtilities.getAncestorOfClass(ReceiptPage.class,action);
                page.imagePanel.scrollRectToVisible(new Rectangle(page.imagePanel.getSize()));
                if(!narrow){
                    Rectangle left=SwingUtilities.convertRectangle(page.linePanel,new Rectangle(page.linePanel.getSize()),g.ui);
                    Rectangle right=SwingUtilities.convertRectangle(page.imagePanel,new Rectangle(page.imagePanel.getSize()),g.ui);
                    g.check(left.y==right.y&&left.height==right.height,
                            "Opened receipt "+id+" shares card top and bottom edges: "+left+" / "+right);
                }
                return null;
            });
            Preview preview=checkPreview(sample);
            g.log(id+" · "+delivery.receipt().form().lines().size()+" lines · slot "+(slot+1)+" · "+sample.title()
                    +" · canvas "+preview.layout.canvas+" · action "+preview.layout.viewOriginal);
            if(baseline==null)baseline=preview;
            g.check(baseline.layout.equals(preview.layout),"Preview canvas and original action stay in place within a receipt");
            if(sample.width()>sample.height())
                g.check(baseline.fittedImage.equals(preview.fittedImage),"Landscape notes of either resolution fill the same rectangle");
            g.check(Arrays.equals(sample.original().bytes(),receipts.readImage(manager,id,delivery.receipt().version(),slot+1)),
                    "Authorized original v"+delivery.receipt.version()+" slot "+(slot+1)+" matches SHA-256 "+sample.original().digest());
            String size=narrow?"narrow":"wide";
            if("long".equals(capture))g.shot("receipt-image-"+size+"-"+List.of("landscape","small","portrait").get(slot)+"-zh");
            else if(capture!=null&&slot==0)g.shot("receipt-image-"+size+"-"+capture+"-zh");
        }
        return baseline;
    }

    private java.util.Map<String,Object> ledger(Store.Session observer,String document) {
        return store.read(observer,(c,a)->java.util.Map.of(
                "D2",Sql.count(c,"SELECT last_ordinal FROM commit_counter"),
                "receipt",Sql.one(c,"SELECT status,version FROM document WHERE document_id=?",document),
                "stock",Sql.rows(c,"SELECT l.barcode,s.position,SUM(s.quantity_delta) AS units,COUNT(*) AS postings FROM stock_entry s JOIN doc_line l ON s.source_line_id=l.line_id GROUP BY l.barcode,s.position ORDER BY l.barcode,s.position"),
                "payments",Sql.rows(c,"SELECT document_id,amount_signed FROM money_entry ORDER BY money_entry_id"),
                "reviews",Sql.count(c,"SELECT COUNT(*) FROM receipt_review")));
    }

    private void checkRevokedRound(Delivery original) throws Exception {
        // Another connection submits this authorized clerk's round while its first image is open.
        Store.Session observer=store.login("manager.demo","DemoManager26");
        var id=original.receipt.id();
        receipts.returnForCorrection(observer,Store.key(),id,original.receipt.version(),"Verify delivered units","clerk.a");
        g.click("logout");g.login("clerk.b");g.click("nav.inventory");g.tab("inventory.tabs",0);
        open(id,false);
        g.check(g.edt(()->!((JButton)g.component("receipt.viewImage")).isEnabled()),"Unassigned clerk cannot open originals by receipt number");
        g.click("logout");g.login("clerk.a");g.click("nav.inventory");g.tab("inventory.tabs",0);open(id,false);
        selectImage(0);
        var current=receipts.open(observer,id);
        var counted=new Receipt.Form(current.form().lines(),"Delivery count verified",current.form().images());
        receipts.save(g.ui.session(),Store.key(),id,current.version(),current.round(),counted,java.util.Map.of());
        var savedLedger=ledger(observer,id);
        open(id,false);
        String feedback=g.read("status");
        g.check((feedback.contains("updated")||feedback.contains("已更新")) && g.edt(()->{
            Component originalButton=GuiDriver.find(g.ui,"receipt.viewImage");
            return originalButton==null||!originalButton.isEnabled();
        }),"Opening the outdated form reports a new version and withdraws the old original");
        g.click("receipt.open");
        g.check(counted.note().equals(g.read("receipt.note")) && savedLedger.equals(ledger(observer,id)),
                "Explicit reopen retrieves the saved correction without changing its accounts");
        var dialog=g.openReceiptOriginal();
        try{
            var saved=receipts.open(observer,id);
            receipts.submit(g.ui.session(),Store.key(),id,saved.version(),saved.round());
            var before=ledger(observer,id);
            g.edt(()->{((JButton)GuiDriver.find(dialog,"receipt.original.next")).doClick(0);return null;});
            g.edt(()->null);
            g.check(!dialog.isShowing() && g.edt(()->((JLabel)g.component("receipt.image")).getIcon()==null)
                            && (g.read("status").contains("无权")||g.read("status").contains("cannot view")),
                    "Paging rechecks current authority; closed correction round reveals no second original");
            g.check(before.equals(ledger(observer,id)),"Denied paging produced zero ledger, version or sequence delta");
        }finally{g.edt(()->{dialog.dispose();return null;});store.logout(observer);}
    }

    private Delivery prepare(List<Receipt.Line> lines,List<ReceiptEvidenceSample> images){
        var slots=new ArrayList<Receipt.Slot>();
        var originals=new HashMap<String,ReceiptImage>();
        for(var sample:images){
            String slot=Store.id("IMG");
            slots.add(Receipt.Slot.selected(slot,1,sample.original()));
            originals.put(slot,sample.original());
        }
        String id=store.number("RCV");
        var ownLines=lines.stream().map(l->new Receipt.Line(Store.id("RL"),l.barcode(),l.quantity())).toList();
        receipts.save(manager,Store.key(),id,0,null,new Receipt.Form(ownLines,"",slots),originals);
        var draft=receipts.open(manager,id);
        receipts.submit(manager,Store.key(),id,draft.version(),draft.round());
        return new Delivery(receipts.open(manager,id),images);
    }

    private Preview checkPreview(ReceiptEvidenceSample sample) throws Exception {
        return g.edt(()->{
            JLabel canvas=(JLabel)g.component("receipt.image");
            var action=(JButton)g.component("receipt.viewImage");
            Rectangle preview=frameBounds(canvas);
            Rectangle button=frameBounds(action);
            Rectangle local=new Rectangle(0,0,canvas.getWidth(),canvas.getHeight());
            Insets in=canvas.getInsets();
            Rectangle content=new Rectangle(in.left,in.top,local.width-in.left-in.right,local.height-in.top-in.bottom);
            Rectangle icon=new Rectangle();
            SwingUtilities.layoutCompoundLabel(canvas,canvas.getFontMetrics(canvas.getFont()),canvas.getText(),canvas.getIcon(),
                    canvas.getVerticalAlignment(),canvas.getHorizontalAlignment(),canvas.getVerticalTextPosition(),
                    canvas.getHorizontalTextPosition(),content,icon,new Rectangle(),canvas.getIconTextGap());
            if(!content.contains(icon))throw new AssertionError("Clipped evidence preview "+icon+" in "+content);
            if(Math.abs(icon.getCenterX()-local.getCenterX())>1||Math.abs(icon.getCenterY()-local.getCenterY())>1)
                throw new AssertionError("Image is off-center: "+icon+" in "+local);
            sample.checkCorners(paint(canvas),icon);
            g.log("  "+sample.width()+" x "+sample.height()+" fitted inside preview at "+icon);
            Rectangle status=frameBounds((JLabel)g.component("receipt.manifest"));
            g.check(button.y-preview.y-preview.height>=6,"A clear gap separates preview from original-image action");
            return new Preview(new Layout(preview,button,status),icon);
        });
    }

    private Rectangle frameBounds(JComponent control){
        Rectangle local=new Rectangle(0,0,control.getWidth(),control.getHeight());
        if(local.isEmpty()||!local.equals(control.getVisibleRect()))
            throw new AssertionError(control.getName()+" is clipped: "+control.getVisibleRect()+" / "+local);
        return SwingUtilities.convertRectangle(control,local,g.ui);
    }

    private static BufferedImage paint(JComponent component){
        BufferedImage image=new BufferedImage(component.getWidth(),component.getHeight(),BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics=image.createGraphics();
        try { component.paint(graphics); } finally { graphics.dispose(); }
        return image;
    }

}
