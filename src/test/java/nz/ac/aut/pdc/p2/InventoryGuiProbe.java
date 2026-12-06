package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.math.BigDecimal;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import javax.imageio.ImageIO;
import javax.swing.*;

/** Reproducible assessor routes through the delivered Swing application. Each invocation opens a new process. */
public final class InventoryGuiProbe {
    private final GuiDriver g;
    private final String cloth="82000902",first="82000911",second="82000912";
    private InventoryGuiProbe(GuiDriver g){this.g=g;}
    public static void main(String[] args){GuiDriver.launch(args,(g,stage)->new InventoryGuiProbe(g).run(stage));}
    private void run(String stage)throws Exception{
        switch(stage){
            case "cloth-save","cloth-zh-save"->saveCloth();case "cloth-review","cloth-zh-review"->reviewCloth();case "cloth-no-image"->noImage();
            case "reversal-start"->reversalStart();case "reversal-reopen"->reversalFinish();case "discrepancy"->discrepancy();case "shortage"->shortage();case "receipt-faults"->receiptFaults();case "catalog-labels"->catalogLabels();case "product-language"->language();case "product-reopen"->productReopen();
            case "image-prepare"->prepareImage();case "image-resume"->resumeImage(false,false);case "image-change"->resumeImage(true,false);case "image-unknown"->resumeImage(false,true);
            default->throw new IllegalArgumentException(stage);
        }
    }
    void login(String who)throws Exception{g.login(who);g.click("nav.inventory");}
    void relog(String who)throws Exception{g.click("logout");login(who);}
    void tab(int n)throws Exception{g.tab("inventory.tabs",n);}
    void addProduct(String b,String name,String price)throws Exception{
        tab(2);g.click("product.new");g.type("product.barcode",b);g.type("product.name",name);g.type("product.unit","件");g.type("product.price",price);
        if(b.equals(cloth)){g.click("product.translations");g.type("product.enName","Qinghe cleaning cloth");g.type("product.enUnit","piece");}
        g.click("product.save");
        g.check(g.read("status").contains(b),"Product saved: "+b);
    }
    void opening(String b,int q)throws Exception{
        tab(1);g.combo("stock.mode","OPENING");g.type("stock.barcode",b);g.type("stock.quantity",""+q);g.type("stock.source","开店交接清单");g.click("stock.preview");g.click("stock.confirm");
        g.check(g.read("status").contains(g.read("stock.target"))&&g.sourceId(g.read("stock.target")).startsWith("OPEN-"),"Opening posted: "+g.read("status"));}
    void balances(String b,int w,int s)throws Exception{
        var p=g.ui.inventory.products(g.ui.session(),b).get(0);
        g.check(w==p.warehouse()&&s==p.shelf(),b+" W/S="+p.warehouse()+"/"+p.shelf());}
    String newDelivery(String b,int q)throws Exception{
        tab(0);g.click("receipt.new");String id=g.sourceId(g.read("receipt.id"));addLine(b,q);return id;}
    void addLine(String b,int q)throws Exception{g.type("receipt.barcode",b);g.type("receipt.quantity",""+q);g.click("receipt.add");}
    void open(String id)throws Exception{tab(0);g.type("receipt.id",id);g.click("receipt.open");}
    void saveId(String name,String value)throws Exception{Files.writeString(g.output.resolve(name+".txt"),value);}
    String savedId(String name)throws Exception{return Files.readString(g.output.resolve(name+".txt")).trim();}
    Path source(){return g.output.resolve("delivery.png");}
    boolean chineseCloth(){return g.stage.startsWith("cloth-zh-");}
    String recountNote(){return chineseCloth()?"已逐件复点，实到 2 件":"Recounted each piece. 2 received.";}
    void scan(String label,Color color)throws Exception{
        BufferedImage img=new BufferedImage(390,160,BufferedImage.TYPE_INT_RGB);Graphics2D graphics=img.createGraphics();
        graphics.setColor(Color.WHITE);graphics.fillRect(0,0,390,160);graphics.setColor(color);graphics.fillRect(0,0,10,160);graphics.setColor(Color.BLACK);
        boolean chinese=chineseCloth(),firstNote=label.equals("A");
        graphics.setFont(new Font("Dialog",Font.BOLD,24));
        graphics.drawString(chinese?"送货单 "+(firstNote?"甲":"乙"):"Delivery note "+label,24,42);
        graphics.setFont(new Font("Dialog",Font.PLAIN,19));
        graphics.drawString(chinese?"青禾抹布     "+(firstNote?"3":"2")+" 件":"Qinghe cleaning cloths     "+(firstNote?"3":"2")+" pcs",24,90);
        graphics.drawString(chinese?"门店练习票据":"Fictional grading fixture",24,132);
        graphics.dispose();ImageIO.write(img,"png",source().toFile());
        if(chinese&&!firstNote)Files.copy(source(),g.output.resolve("original-note-b.png"),StandardCopyOption.REPLACE_EXISTING);
    }
    private static JFileChooser chooser(Component parent){if(parent instanceof JFileChooser ch)return ch;if(parent instanceof Container c)for(Component child:c.getComponents()){var found=chooser(child);if(found!=null)return found;}return null;}
    void selectImage(String id)throws Exception{selectImage(g,id,source());}
    static void selectImage(GuiDriver g,String id,Path source)throws Exception{
        g.edt(()->{javax.swing.Timer timer=new javax.swing.Timer(60,null);timer.addActionListener(e->{
            for(var win:Window.getWindows())if(win instanceof JDialog&&win.isShowing()){
                var chooser=chooser(win);if(chooser!=null){timer.stop();chooser.setSelectedFile(source.toFile());chooser.approveSelection();return;}}
        });timer.start();try{g.click(id);}finally{timer.stop();}return null;});
    }
    void audit(String id)throws Exception{
        var rows=g.ui.store().read(g.ui.session(),(c,a)->Sql.rows(c,"SELECT I.REQUEST_KEY,I.KIND,I.ACTOR_ID,R.COMMIT_ORDINAL,I.EXPECTED_VERSION,I.SUPERSEDED_BY FROM OP_INTENT I LEFT JOIN OP_RESULT R ON R.REQUEST_KEY=I.REQUEST_KEY WHERE I.TARGET_ID=? ORDER BY I.CREATED_AT",id));
        for(var r:rows)g.log("  "+id+" "+r);
        var lines=g.ui.store().read(g.ui.session(),(c,a)->Sql.rows(c,"SELECT L.LINE_ID,L.BARCODE,S.POSITION,S.QUANTITY_DELTA,S.REVERSE_OF_ID FROM DOC_LINE L LEFT JOIN STOCK_ENTRY S ON S.SOURCE_LINE_ID=L.LINE_ID WHERE L.DOCUMENT_ID=?",id));for(var l:lines)g.log("  "+l);
    }
    void saveCloth()throws Exception{
        login("manager.demo");addProduct(cloth,"青禾抹布","4.00");opening(cloth,5);String id=newDelivery(cloth,3);saveId("cloth-id",id);
        scan("A",Color.ORANGE);selectImage("receipt.addImage");g.click("receipt.save");g.check(g.read("status").contains("saved"),"Image A saved to draft "+id);
        g.click("receipt.submit");balances(cloth,5,0);g.type("receipt.reviewOpinion",chineseCloth()?"请核实到货数量":"Please verify the delivered quantity.");g.combo("receipt.assignee","clerk.a");g.click("receipt.return");
        relog("clerk.b");open(id);g.check(g.read("status").contains("cannot view"),"Clerk B direct link denied");
        relog("clerk.a");open(id);g.row("receipt.lines",0);g.type("receipt.quantity","2");g.click("receipt.edit");g.type("receipt.note",recountNote());
        scan("B",new Color(0,100,80));selectImage("receipt.replaceImage");g.click("receipt.save");g.check(g.read("status").contains("saved"),"A saved 2/B at v4");
        scan("A",Color.ORANGE);balances(cloth,5,0);audit(id);g.shot("ac02-saved-correction");
    }
    void reviewCloth()throws Exception{
        String id=savedId("cloth-id");login("clerk.a");open(id);g.row("receipt.lines",0);g.check(g.read("receipt.quantity").equals("2"),"New JVM restored 2 units");
        g.type("receipt.quantity","1");g.click("receipt.edit");g.confirm("receipt.cancelEdit");g.row("receipt.lines",0);g.check(g.read("receipt.quantity").equals("2"),"Cancel restored 2/B");
        g.click("receipt.submit");balances(cloth,5,0);g.check(g.edt(()->GuiDriver.find(g.ui,"receipt.approve")==null),"Clerk has no approval action");
        relog("manager.demo");open(id);
        g.check(g.read("receipt.state").contains("Pending review"),"Pending submission v5");
        g.check(g.read("receipt.note").equals(recountNote())
                &&new Receipt(g.ui.store()).open(g.ui.session(),id).form().note().equals(recountNote()),
                "Reopened correction matches the staff entry: "+recountNote());
        g.row("receipt.lines",0);
        g.check(g.read("receipt.warehouse").equals("5") && g.read("receipt.shelf").equals("0"),
                "Selected delivery line has warehouse 5 and available shelf 0 in the balance group");
        g.shot("ac02-review-wide");
        if(g.stage.equals("cloth-zh-review"))chineseReceiptScreens(id);
        g.edt(()->{g.ui.setSize(740,690);g.ui.validate();return null;});
        g.tab("receipt.narrow",1);
        boolean statusFits=g.edt(()->{
            var badge=(JLabel)g.component("receipt.imageState");
            return badge.getVisibleRect().width>=badge.getPreferredSize().width;
        });
        g.check(statusFits && g.read("receipt.imageState").equals("Pending review"),
                "The narrow image view retains the fully visible pending review status");
        g.shot("ac02-review-narrow-image");
        g.tab("receipt.narrow",0);
        g.check(g.edt(()->{
            var value=(JLabel)g.component("receipt.warehouse");
            return value.getVisibleRect().height==value.getHeight();
        }),"Warehouse balance stays fully readable after switching back");
        g.shot("ac02-review-narrow-lines");
        g.check(g.table("receipt.lines").getSelectedRow()==0,"Narrow image tab returns to the same selected line");
        g.edt(()->{g.ui.setSize(1160,780);g.ui.validate();return null;});g.type("receipt.reviewOpinion",chineseCloth()?"已逐件核实":"Count verified.");g.click("receipt.approve");balances(cloth,7,0);g.click("receipt.lookup");balances(cloth,7,0);
        var svc=new Receipt(g.ui.store());byte[] original=svc.readImage(g.ui.session(),id,2,1),updated=svc.readImage(g.ui.session(),id,5,1);
        g.check(Arrays.equals(Files.readAllBytes(source()),original)&&!Arrays.equals(original,updated),"Same-name source replaced, original and corrected BLOBs differ; approved="+ReceiptImage.hash(updated));
        audit(id);
    }
    void chineseReceiptScreens(String id)throws Exception{
        Receipt service=new Receipt(g.ui.store());
        var before=service.open(g.ui.session(),id);
        var line=before.form().lines().get(0);
        long ordinal=counter();
        byte[] image=service.readImage(g.ui.session(),id,before.version(),1);
        g.check(Arrays.equals(image,Files.readAllBytes(g.output.resolve("original-note-b.png"))),
                "Submitted image matches the originally selected Chinese delivery note");
        g.click("language.zh");
        var table=g.table("receipt.lines");
        g.check(table.getSelectedRow()==0 && table.getValueAt(0,0).equals("青禾抹布")
                && table.getValueAt(0,1).equals(cloth) && table.getValueAt(0,2).equals("2件")
                && g.read("receipt.state").equals("待审核"),"Chinese wide view shows the selected original line, 2 件 and pending review");
        g.check(g.read("receipt.warehouse").equals("5")&&g.read("receipt.shelf").equals("0"),"Warehouse 5 / shelf 0");
        g.shot("receipt-wide-zh");
        g.edt(()->{g.ui.setSize(740,690);g.ui.validate();return null;});
        g.tab("receipt.narrow",1);
        g.check(g.read("receipt.imageState").equals("待审核"),"Chinese narrow image keeps the pending review state");
        g.shot("receipt-narrow-image-zh");
        g.tab("receipt.narrow",0);
        g.check(g.table("receipt.lines").getSelectedRow()==0,"Chinese narrow lines retain the selected row");
        g.shot("receipt-narrow-lines-zh");
        ReceiptReviewAlignment.checkLayouts(g);
        g.click("language.en");
        var after=service.open(g.ui.session(),id);
        g.check(before.equals(after) && ordinal==counter()
                && Arrays.equals(image,service.readImage(g.ui.session(),id,after.version(),1)),
                "Same database, document "+id+", version "+after.version()+", line "+line.id()
                +", barcode "+line.barcode()+", D2 "+ordinal+", original SHA-256 "+ReceiptImage.hash(image));
    }

    void noImage()throws Exception{
        login("manager.demo");addProduct(cloth,"青禾抹布","4.00");opening(cloth,5);String id=newDelivery(cloth,3);
        g.click("receipt.submit");g.type("receipt.reviewOpinion","请核实到货数量");g.click("receipt.return");g.type("receipt.note","已逐件复点，实到 3 件");g.click("receipt.submit");
        g.click("receipt.approve");balances(cloth,8,0);g.click("receipt.lookup");balances(cloth,8,0);
        relog("clerk.a");transfer(cloth,2);balances(cloth,6,2);g.type("stock.quantity","7");g.click("stock.preview");
        g.check(g.read("status").contains("7 requested, 6 available"),"W shortage "+g.read("status"));g.click("stock.cancel");balances(cloth,6,2);
        g.click("nav.history");g.type("history.query",id);g.click("history.open");g.check(g.read("status").contains("unavailable"),"Source receipt detail denied to clerk: "+g.read("status"));audit(id);
    }
    String transfer(String code,int n)throws Exception{
        tab(1);g.combo("stock.mode","TRANSFER");g.type("stock.barcode",code);g.type("stock.quantity",""+n);g.click("stock.preview");g.click("stock.confirm");
        String result=g.read("status");String label=g.read("stock.target");g.check(result.contains(label)&&g.sourceId(label).startsWith("TR-"),"Transfer posted "+result);return g.sourceId(label);
    }
    void reversalStart()throws Exception{
        login("manager.demo");addProduct(first,"青禾甲","4");addProduct(second,"青禾乙","4");String id=newDelivery(first,5);addLine(second,5);g.click("receipt.submit");g.click("receipt.approve");saveId("ab-receipt",id);
        relog("clerk.a");saveId("b-transfer",transfer(second,2));balances(first,5,0);balances(second,3,2);audit(id);}
    void reverse(String id)throws Exception{g.click("nav.history");g.type("history.query",id);g.click("history.open");g.click("history.reverse");g.type("reverse.reason","已核实原单录入错误");g.click("reverse.preview");}
    void reversalFinish()throws Exception{
        String receipt=savedId("ab-receipt"),tr=savedId("b-transfer");login("manager.demo");reverse(receipt);
        g.check(g.read("reverse.details").contains(g.visibleId(tr)),"Later B/W−2 source "+tr);g.click("reverse.confirm");g.check(g.read("status").contains("blocked"),"Whole receipt reversal rejected: "+g.read("status"));g.shot("ac06-blocked");balances(first,5,0);balances(second,3,2);
        reverse(tr);g.click("reverse.confirm");balances(second,5,0);relog("clerk.a");g.check(g.edt(()->GuiDriver.find(g.ui,"reverse.confirm")==null),"No clerk authorization action");
        boolean denied=false;try{new Reversal(g.ui.store()).confirm(g.ui.session(),Store.key(),"CLERK-REFUSED",receipt,3,"Wrong delivery");}catch(SecurityException expected){denied=true;}g.check(denied,"Direct clerk authorization also rejected");
        relog("admin.demo");reverse(receipt);g.click("reverse.confirm");g.shot("ac06-reversed");balances(first,0,0);balances(second,0,0);audit(receipt);audit(tr);
    }
    void shortage()throws Exception{
        login("manager.demo");addProduct(cloth,"青禾抹布","4");String id=newDelivery(cloth,2);g.click("receipt.submit");g.click("receipt.approve");balances(cloth,2,0);
        relog("clerk.a");tab(1);g.type("stock.barcode",cloth);g.type("stock.quantity","3");long before=counter();g.click("stock.preview");
        g.check(g.read("status").contains("3 requested, 2 available"),"Deficit: "+g.read("status"));
        g.type("stock.quantity","2");g.click("stock.preview");g.click("stock.cancel");g.click("nav.history");g.type("history.query",id);g.click("history.open");
        g.check(g.read("status").contains("unavailable"),"Clerk denied source");relog("manager.demo");g.click("nav.history");g.type("history.query",id);g.click("history.open");
        g.check(g.read("history.detail").contains("manager.demo")&&counter()==before,"Manager traces original operator; reads and cancellation add no commit");balances(cloth,2,0);
    }
    void discrepancy()throws Exception{
        login("manager.demo");addProduct(cloth,"青禾抹布","4");opening(cloth,5);
        g.click("stock.new");g.type("stock.barcode",cloth);g.type("stock.source","开店交接清单");g.combo("stock.position","S");
        g.type("stock.quantity","5");g.click("stock.preview");g.click("stock.confirm");balances(cloth,5,5);
        relog("clerk.a");String tr=transfer(cloth,5);g.click("nav.checkout");g.type("sale.search",cloth);g.click("sale.find");g.type("sale.qty","2");g.click("sale.add");g.click("sale.confirm");
        String sale=g.sourceId(g.read("sale.document").split(" ")[0]);balances(cloth,0,8);relog("manager.demo");long before=counter();g.click("nav.history");
        for(String id:List.of(tr,sale)){g.type("history.query",id);g.click("history.find");g.click("history.open");g.check(g.read("history.detail").contains("clerk.a"),"Source "+id+" points to clerk.a");g.click("history.back");}
        balances(cloth,0,8);g.check(counter()==before,"Physical fixture 7; book 8 and ordinal unchanged after both source reads");audit(tr);audit(sale);
    }
    void receiptFaults()throws Exception{
        login("manager.demo");addProduct(cloth,"青禾抹布","4");opening(cloth,5);String id=newDelivery(cloth,3);scan("A",Color.ORANGE);selectImage("receipt.addImage");g.click("receipt.save");long ordinal=counter();
        g.ui.store().faults(p->{if(p.equals("BEFORE_BUSINESS_COMMIT"))throw new IllegalStateException("Injected formal submission failure");});g.click("receipt.submit");g.ui.store().faults(null);
        g.check(counter()==ordinal,"Rolled-back submission produced no ordinal");g.click("receipt.lookup");g.check(g.read("receipt.state").contains("draft"),"Reopened previous draft");
        g.check(Arrays.equals(new Receipt(g.ui.store()).readImage(g.ui.session(),id,1,1),Files.readAllBytes(source())),"Original saved image intact");balances(cloth,5,0);g.click("receipt.submit");
        g.ui.store().faults(p->{if(p.equals("AFTER_COMMIT"))throw new IllegalStateException("Injected lost approval response");});g.click("receipt.approve");g.ui.store().faults(null);g.click("receipt.lookup");
        balances(cloth,8,0);g.check(g.read("receipt.state").contains("Received into warehouse"),"Recovered effective approval");audit(id);
    }
    void catalogLabels()throws Exception{
        login("manager.demo");tab(2);g.type("product.search","82000001");g.click("product.find");
        var table=g.table("product.results");g.check("Qinghe tissues".equals(table.getValueAt(0,1))&&"pack".equals(table.getValueAt(0,2)),"Seeded English catalog shows Qinghe tissues / pack");g.shot("english-catalog");
        g.click("language");g.check("青禾纸巾".equals(table.getValueAt(0,1))&&"包".equals(table.getValueAt(0,2)),"Chinese catalog shows 青禾纸巾 / 包");
        g.shot("chinese-catalog");g.click("language");addProduct("82000977","新商品","4");
        g.type("product.search","82000977");g.click("product.find");
        g.check("新商品".equals(table.getValueAt(0,1))&&"piece".equals(table.getValueAt(0,2)),"Untranslated product shows the original name and its known package unit");
        g.row("product.results",0);g.click("product.load");g.click("product.translations");g.type("product.enName","Qinghe hand towel");g.type("product.enUnit","cloth");g.type("product.zhName","青禾方巾");g.type("product.zhUnit","件");g.click("product.save");
        g.type("product.search","towel");g.click("product.find");g.check("Qinghe hand towel".equals(table.getValueAt(0,1))&&"cloth".equals(table.getValueAt(0,2)),"Optional English name and unit are searchable and saved together");
        g.click("language");g.row("product.results",0);g.click("product.load");
        g.check("青禾方巾".equals(table.getValueAt(0,1))&&"新商品".equals(g.read("product.name")),"Chinese display changes while the entered original stays literal");
        g.click("product.back");
        g.click("language");open("RCV-DEMO-01");g.check("Qinghe cotton cloth".equals(g.table("receipt.lines").getValueAt(0,0))&&g.table("receipt.lines").getValueAt(0,2).toString().contains("piece"),"English receipt displays product and package in English");
        g.check(!g.read("receipt.state").contains("v2")&&!g.read("receipt.state").contains("manager.demo"),"Receipt shows a review state and a staff role without internal revision or account ID");g.shot("english-original-receipt");
    }
    void language()throws Exception{
        g.check(g.read("login").equals("Sign in"),"English default");g.click("language");login("manager.demo");tab(2);g.click("product.new");g.type("product.barcode","82000907");g.type("product.name","青禾方巾");g.type("product.unit","件");g.type("product.price","5.00");
        long before=counter();g.click("language");g.click("language");g.check(g.read("product.name").equals("青禾方巾")&&g.read("identity").contains("manager.demo")&&before==counter(),"Language switches retained form and identity with zero postings");
        g.click("product.save");g.check(counter()==before+1,"One product save");g.shot("ac07-product-saved");g.click("language");g.type("product.search","82000907");g.click("product.find");g.check(g.table("product.results").getRowCount()==1,"Same barcode searchable in English");
        addProduct("82000915","Initial","4");g.type("product.search","82000915");g.click("product.find");g.row("product.results",0);g.click("product.load");
        var other=g.ui.store().login("admin.demo","DemoAdmin26");g.ui.inventory.saveProduct(other,Store.key(),new Inventory.ProductEdit("82000915","Initial","件",new BigDecimal("5.00"),"",1));g.ui.store().logout(other);
        long v=counter();g.type("product.name","新名称");g.click("product.save");g.check(g.read("status").contains("changed")&&counter()==v,"Whole stale product edit rejected");g.shot("ac07-product-conflict");
        g.confirm("product.back");g.click("product.load");g.check(g.read("product.price").equals("5.00"),"Reload displayed current price");g.type("product.name","新名称");g.click("product.save");g.click("language");g.click("logout");g.check(g.read("login").equals("登录"),"Logout retains Chinese");}
    long counter(){return g.ui.store().read(g.ui.session(),(c,a)->Sql.count(c,"SELECT LAST_ORDINAL FROM COMMIT_COUNTER"));}
    void productReopen()throws Exception{g.check(g.read("login").equals("Sign in"),"New JVM restores default English");login("manager.demo");var p=g.ui.inventory.products(g.ui.session(),"82000915").get(0);g.check(p.name().equals("新名称")&&p.price().compareTo(new BigDecimal("5"))==0,"Reloaded product has new name at 5.00");}
    void prepareImage()throws Exception{
        login("manager.demo");addProduct(cloth,"青禾抹布","4");String id=newDelivery(cloth,3);scan("A",Color.ORANGE);selectImage("receipt.addImage");g.click("receipt.save");saveId("recover-id",id);
        scan("B",new Color(0,100,80));selectImage("receipt.replaceImage");g.ui.store().faults(point->{if(point.equals("AFTER_PREPARE")){
            try{g.check(new Receipt(g.ui.store()).open(g.ui.session(),id).version()==1,"Prepared replacement has no committed v2");audit(id);g.log("PASS image-prepare · halting JVM before draft business transaction");}
            catch(Exception failure){throw new IllegalStateException(failure);}Runtime.getRuntime().halt(0);
        }});g.click("receipt.save");throw new AssertionError("Expected process termination at durable preparation");
    }
    void resumeImage(boolean changed,boolean unknown)throws Exception{
        login("manager.demo");String id=savedId("recover-id");open(id);long baseline=counter();
        if(unknown){g.ui.store().faults(p->{if(p.equals("RECEIPT_LOOKUP"))throw new IllegalStateException("Injected failed read");});g.click("receipt.lookup");g.check(!g.edt(()->g.component("receipt.save").isEnabled()),"Unknown outcome disabled save");
            g.check(counter()==baseline,"No new posting while unknown");g.shot("ac02-image-unknown");g.ui.store().faults(null);return;}
        g.click("receipt.lookup");g.click("receipt.resume");if(changed)scan("C",Color.BLUE);selectImage("receipt.replaceImage");
        if(changed)g.confirm("receipt.save");else g.click("receipt.save");
        var svc=new Receipt(g.ui.store());g.check(svc.open(g.ui.session(),id).version()==2&&Arrays.equals(svc.readImage(g.ui.session(),id,2,1),Files.readAllBytes(source())),"Selected original stored in v2");
        g.check(counter()==baseline+1,"Exactly one successful replacement");var count=g.ui.store().read(g.ui.session(),(c,a)->Sql.count(c,"SELECT COUNT(*) FROM OP_INTENT WHERE TARGET_ID=? AND SUPERSEDED_BY IS NOT NULL",id));g.check(count==(changed?1:0),"Superseded original intents="+count);audit(id);
    }
}

