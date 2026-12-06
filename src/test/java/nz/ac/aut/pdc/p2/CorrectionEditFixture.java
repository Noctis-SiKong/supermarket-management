package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import javax.imageio.ImageIO;
import javax.swing.*;

/** An independently returned three-piece receipt. Only explicit staff actions post the recount. */
final class CorrectionEditFixture {
    static final String CODE="82000002";
    static final String NOTE="已逐件复点，实到 2 件";
    static final String ORIGINAL_NOTE="已按送货票逐项登记";
    static final String MISSING="RCV-000000";
    final GuiDriver g;
    final String id,line,slot,round;
    final byte[] alpha,beta,gamma;
    final Path betaPath,gammaPath;
    final Receipt service;

    record Checkpoint(String id,String line,String round,String slot,long writerPid,String savedLedger) {}

    private CorrectionEditFixture(GuiDriver driver,boolean extraImage,Checkpoint original)throws Exception {
        g=driver;
        service=new Receipt(g.ui.store());
        Path alphaPath=g.output.resolve("delivery-alpha.png");
        betaPath=g.output.resolve("delivery-beta.png");gammaPath=g.output.resolve("delivery-gamma.png");
        if(original==null){
            ticket("alpha","甲",3,new Color(31,106,151));
            ticket("beta","乙",2,new Color(26,127,80));
            ticket("gamma","丙",1,new Color(155,77,46));
        }
        alpha=Files.readAllBytes(alphaPath);beta=Files.readAllBytes(betaPath);gamma=Files.readAllBytes(gammaPath);
        if(original==null){
            var s=g.ui.store().login("manager.demo","DemoManager26");
            try {
                g.ui.inventory.opening(s,Store.key(),g.ui.store().number("OPEN"),new Inventory.StockForm(CODE,"W",3,"交接清单"));
                id=createReturned(s,"clerk.a",CODE,3,ORIGINAL_NOTE,alphaPath,extraImage);
                var submitted=service.open(s,id);
                line=submitted.form().lines().get(0).id();slot=submitted.form().images().get(0).id();round=submitted.round();
            } finally { g.ui.store().logout(s); }
        } else {
            id=original.id();line=original.line();slot=original.slot();round=original.round();
            g.check(ProcessHandle.current().pid()!=original.writerPid(),"Saved in JVM "+original.writerPid()
                    +"; reopened the original Derby store in JVM "+ProcessHandle.current().pid());
            g.check(Store.json(ledger("after process restart")).equals(original.savedLedger()),
                    "Reopened accounts match the independent ledger recorded immediately after saving");
        }
        g.click("language.zh");g.login("clerk.a");g.click("nav.inventory");open(id);g.row("receipt.lines",0);
        g.log("Fixture account clerk.a, original "+id+", round "+round+", line "+line+", barcode "+CODE+", slot "+slot
                +", image A SHA-256 "+ReceiptImage.hash(alpha)+", B "+ReceiptImage.hash(beta)+", C "+ReceiptImage.hash(gamma));
    }
    static CorrectionEditFixture create(GuiDriver g,boolean extraImage)throws Exception{return new CorrectionEditFixture(g,extraImage,null);}

    void recordCheckpoint(CorrectionEditLedger saved)throws Exception {
        var checkpoint=new Checkpoint(id,line,round,slot,ProcessHandle.current().pid(),Store.json(saved));
        Files.writeString(g.output.resolve("saved-receipt.json"),Store.json(checkpoint));
    }
    static CorrectionEditFixture reopen(GuiDriver g)throws Exception {
        var saved=Store.JSON.readValue(Files.readString(g.output.resolve("saved-receipt.json")),Checkpoint.class);
        return new CorrectionEditFixture(g,false,saved);
    }

    Path ticket(String file,String label,int quantity,Color marker)throws Exception {
        var img=new BufferedImage(420,172,BufferedImage.TYPE_INT_RGB);
        Graphics2D p=img.createGraphics();
        try {
            p.setColor(Color.WHITE);p.fillRect(0,0,img.getWidth(),img.getHeight());
            p.setColor(marker);p.fillRect(0,0,img.getWidth(),29);
            p.setColor(Color.BLACK);p.setFont(new Font("Dialog",Font.BOLD,23));p.drawString("送货核对票 "+label,22,74);
            p.setFont(new Font("Dialog",Font.PLAIN,20));p.drawString("青禾棉布       到货 "+quantity+" 件",22,124);
        } finally { p.dispose(); }
        Path target=g.output.resolve("delivery-"+file+".png");
        ImageIO.write(img,"png",target.toFile());return target;
    }

    private String createReturned(Store.Session manager,String clerk,String code,int units,String note,Path initial,boolean extra)throws Exception {
        var store=g.ui.store();
        String target=store.number("RCV");
        var first=ReceiptImage.select(initial);String slotId=Store.id("IMG");
        var inputs=new LinkedHashMap<String,ReceiptImage>();inputs.put(slotId,first);
        if(extra)inputs.put(Store.id("IMG"),ReceiptImage.select(gammaPath));
        var slots=inputs.entrySet().stream().map(v->Receipt.Slot.selected(v.getKey(),1,v.getValue())).toList();
        var form=new Receipt.Form(List.of(new Receipt.Line(store.number("RL"),code,units)),note,slots);
        service.save(manager,Store.key(),target,0,null,form,inputs);
        service.submit(manager,Store.key(),target,1,null);
        service.returnForCorrection(manager,Store.key(),target,2,"请核对票据及实物数量",clerk);
        return target;
    }

    String foreign()throws Exception {
        var manager=g.ui.store().login("manager.demo","DemoManager26");
        try{return createReturned(manager,"clerk.b","82000001",8,"B private delivery",gammaPath,false);}
        finally{g.ui.store().logout(manager);}
    }
    void open(String target)throws Exception{g.type("receipt.id",target);g.click("receipt.open");}
    ReceiptPage page()throws Exception{
        return g.edt(()->(ReceiptPage)SwingUtilities.getAncestorOfClass(ReceiptPage.class,g.component("receipt.lines")));
    }
    void edit()throws Exception{edit(2,NOTE,betaPath);}
    void edit(int quantity,String note,Path file)throws Exception{
        g.row("receipt.lines",0);g.type("receipt.quantity",Integer.toString(quantity));g.click("receipt.edit");
        g.type("receipt.note",note);InventoryGuiProbe.selectImage(g,"receipt.replaceImage",file);
    }
    CorrectionEditLedger ledger(String label)throws Exception{
        var data=CorrectionEditLedger.read(g.db,id,CODE);
        g.log("JDBC "+label+" "+Store.json(data));return data;
    }
    void showForm(int expected,String explanation,byte[] bytes,boolean dirty)throws Exception {
        var page=page();
        boolean matched=g.edt(()->{
            var t=page.table;int row=t.getSelectedRow(),image=page.images.getSelectedIndex();
            if(row<0||image<0)return false;
            var identity=page.lines.get(row);
            return id.equals(page.number)&&g.visibleId(id).equals(page.target.getText())&&line.equals(identity.id())&&identity.quantity()==expected
                    &&CODE.equals(t.getValueAt(row,1))&&t.getValueAt(row,2).toString().matches(expected+"\\s*\\D+")
                    &&page.note.getText().equals(explanation)&&slot.equals(page.slots.get(image).id())
                    &&page.newBytes.containsKey(slot)==dirty&&Arrays.equals(page.image(image),bytes);
        });
        g.check(matched,"Displayed original "+id+" line "+line+" selected barcode "+CODE+", quantity "+expected+", note ["+explanation
                +"], slot "+slot+", "+(dirty?"awaiting save":"saved")+" SHA-256 "+ReceiptImage.hash(bytes));
        String manifest=g.read("receipt.manifest");
        g.check(manifest.equals(g.ui.isChinese()?(dirty?"已选择，待暂存":"已保存原图"):(dirty?"Selected · awaiting save":"Saved original")),
                "Visible thumbnail marker "+manifest);
        Color expectedMarker=new Color(ImageIO.read(new ByteArrayInputStream(bytes)).getRGB(10,10));
        int thumbnailColor=g.edt(()->{
            ImageIcon icon=(ImageIcon)page.picture.getIcon();
            BufferedImage raster=new BufferedImage(icon.getIconWidth(),icon.getIconHeight(),BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics=raster.createGraphics();try{icon.paintIcon(page.picture,graphics,0,0);}finally{graphics.dispose();}
            return raster.getRGB(raster.getWidth()/8,raster.getHeight()/12);
        });
        g.check(new Color(thumbnailColor).equals(expectedMarker),"Thumbnail has the original's identifying print color "+expectedMarker);
    }
    void verifyOriginal(byte[] expected)throws Exception {
        var dialog=g.openReceiptOriginal();
        try{
            var source=ImageIO.read(new ByteArrayInputStream(expected));
            int color=g.edt(()->{
                var canvas=(ReceiptImageViewer.ImageCanvas)GuiDriver.find(dialog,"receipt.originalView");
                var box=canvas.imageBounds();
                var buffer=new BufferedImage(canvas.getWidth(),canvas.getHeight(),BufferedImage.TYPE_INT_RGB);
                Graphics2D pen=buffer.createGraphics();try{canvas.paint(pen);}finally{pen.dispose();}
                return buffer.getRGB(box.x+box.width/8,box.y+box.height/12);
            });
            g.check(color==source.getRGB(source.getWidth()/8,source.getHeight()/12),"Opened original viewer matches expected printed ticket "+ReceiptImage.hash(expected));
        }finally{g.edt(()->{dialog.dispose();return null;});}
    }
}
