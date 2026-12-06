package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.swing.*;

/** Compares two pending deliveries and their originals at the same desktop window coordinates. */
public final class ReceiptImageLayoutProbe {
    private final GuiDriver g;
    private final Store store;
    private final Store.Session manager;
    private final Receipt receipts;
    private final List<ReceiptEvidenceSample> samples=ReceiptEvidenceSample.create();

    private record Delivery(Receipt.View receipt,List<ReceiptEvidenceSample> images) {}
    private record Layout(Rectangle canvas,Rectangle viewOriginal) {}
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
        List<Receipt.Line> lines=ReceiptManyLinesProbe.registerDrinks(store,manager);
        var first=lines.get(0);
        Delivery shortReceipt=prepare(List.of(new Receipt.Line(store.number("RL"),first.barcode(),first.quantity())),
                List.of(samples.get(0),samples.get(2)));
        Delivery longReceipt=prepare(lines,samples);
        g.click("language.zh");g.click("nav.inventory");g.tab("inventory.tabs",0);
        long before=ordinal();
        for(boolean narrow:List.of(false,true)){
            int width=narrow?740:1160,height=narrow?690:780;
            g.edt(()->{g.ui.setSize(width,height);g.ui.validate();return null;});
            g.log("Window "+width+" x "+height+"; bounds below are component rectangles in frame pixels");
            Layout baseline=null;
            Rectangle landscapeFit=null;
            for(Delivery delivery:List.of(shortReceipt,longReceipt)){
                String id=delivery.receipt().id();
                g.type("receipt.id",id);g.click("receipt.open");
                if(narrow){g.tab("receipt.narrow",0);g.tab("receipt.narrow",1);}
                for(int slot=0;slot<delivery.images().size();slot++){
                    int index=slot;
                    var sample=delivery.images().get(slot);
                    g.edt(()->{
                        var picker=(JComboBox<?>)g.component("receipt.images");
                        picker.requestFocusInWindow();picker.setSelectedIndex(index);
                        return null;
                    });
                    Preview preview=checkPreview(sample);
                    Layout current=preview.layout();
                    String detail=id+" · "+delivery.receipt().form().lines().size()+" lines · slot "+(slot+1)+" · "+sample.title();
                    g.log(detail+" · canvas "+current.canvas()+" · action "+current.viewOriginal());
                    if(baseline==null)baseline=current;
                    g.check(baseline.equals(current),"Preview canvas and original action stay in place");
                    if(sample.width()>sample.height()){
                        if(landscapeFit==null)landscapeFit=preview.fittedImage();
                        g.check(landscapeFit.equals(preview.fittedImage()),"Landscape notes of either resolution fill the same rectangle");
                    }
                    g.check(Arrays.equals(sample.original().bytes(),receipts.readImage(manager,id,delivery.receipt().version(),slot+1)),
                            "Authorized original bytes match SHA-256 "+sample.original().digest());
                    String size=narrow?"narrow":"wide";
                    if(delivery==longReceipt){
                        String shape=List.of("landscape","small","portrait").get(slot);
                        g.shot("receipt-image-"+size+"-"+shape+"-zh");
                        checkOriginalWindow(sample);
                    } else if(slot==0)g.shot("receipt-image-"+size+"-one-line-zh");
                }
            }
        }
        g.check(before==ordinal(),"Viewing all images leaves successful sequence "+before);
    }

    private long ordinal(){
        return store.read(manager,(c,a)->Sql.count(c,"SELECT last_ordinal FROM commit_counter"));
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
        receipts.save(manager,Store.key(),id,0,null,new Receipt.Form(lines,"",slots),originals);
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
            return new Preview(new Layout(preview,button),icon);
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

    private void checkOriginalWindow(ReceiptEvidenceSample sample) throws Exception {
        g.edt(()->{
            var open=(JButton)g.component("receipt.viewImage");
            SwingUtilities.invokeLater(open::doClick);
            return null;
        });
        JDialog dialog=awaitOriginal();
        try{
            g.edt(()->{
                var view=(JComponent)GuiDriver.find(dialog,"receipt.originalView");
                var scroll=(JScrollPane)GuiDriver.find(dialog,"receipt.originalScroll");
                Dimension size=new Dimension(sample.width(),sample.height());
                if(view==null||scroll==null||scroll.getViewport().getView()!=view||!size.equals(view.getPreferredSize()))
                    throw new AssertionError("Original pixel dimensions or scroll view differ from "+size);
                BufferedImage inspected=new BufferedImage(size.width,size.height,BufferedImage.TYPE_INT_RGB);
                Graphics2D graphics=inspected.createGraphics();
                try {
                    for(int x:List.of(0,size.width-1))for(int y:List.of(0,size.height-1)){
                        Rectangle edge=new Rectangle(x,y,1,1);
                        view.scrollRectToVisible(edge);
                        Rectangle visible=view.getVisibleRect();
                        if(!visible.contains(edge))throw new AssertionError("Original corner "+edge+" outside "+visible);
                        graphics.setClip(visible);
                        view.paint(graphics);
                    }
                } finally {graphics.dispose();}
                sample.checkCorners(inspected,new Rectangle(size));
                g.log("  Original-size view "+size+" with all four corners reachable");
                return null;
            });
        } finally {g.edt(()->{dialog.dispose();return null;});}
    }

    private JDialog awaitOriginal() throws Exception {
        long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(6);
        do {
            JDialog dialog=g.edt(()->{
                for(Window window:Window.getWindows())
                    if(window instanceof JDialog d&&d.isShowing()&&GuiDriver.find(d,"receipt.originalView")!=null)return d;
                return null;
            });
            if(dialog!=null)return dialog;
            Thread.sleep(25);
        } while(System.nanoTime()<until);
        throw new AssertionError("The original image did not open");
    }
}
