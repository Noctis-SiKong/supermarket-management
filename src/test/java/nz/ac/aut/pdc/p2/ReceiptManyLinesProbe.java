package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.swing.*;

/** A 24-product delivery on an independent Derby store, opened in the packaged Swing workbench. */
public final class ReceiptManyLinesProbe {
    private record Drink(String zh,String en) {}
    private static final List<Drink> DRINKS=List.of(
        new Drink("苹果汁","Apple juice"),new Drink("橙汁","Orange juice"),
        new Drink("葡萄汁","Grape juice"),new Drink("梨汁","Pear juice"),
        new Drink("芒果汁","Mango juice"),new Drink("桃汁","Peach juice"),
        new Drink("菠萝汁","Pineapple juice"),new Drink("番茄汁","Tomato juice"),
        new Drink("西柚汁","Grapefruit juice"),new Drink("蓝莓汁","Blueberry juice"),
        new Drink("石榴汁","Pomegranate juice"),new Drink("胡萝卜汁","Carrot juice"),
        new Drink("椰子水","Coconut water"),new Drink("矿泉水","Mineral water"),
        new Drink("苏打水","Soda water"),new Drink("柠檬水","Lemon water"),
        new Drink("燕麦奶","Oat milk"),new Drink("豆奶","Soy milk"),
        new Drink("牛奶","Dairy milk"),new Drink("杏仁奶","Almond milk"),
        new Drink("乌龙茶","Oolong tea"),new Drink("红茶","Black tea"),
        new Drink("绿茶","Green tea"),new Drink("茉莉花茶","Jasmine tea"));
    private static final int LAST=DRINKS.size()-1;
    private final GuiDriver g;
    private final Store store;
    private final Store.Session manager;
    private final Receipt receipt;
    private final String id;

    private ReceiptManyLinesProbe(GuiDriver gui){
        g=gui;store=g.ui.store();manager=g.ui.session();receipt=new Receipt(store);id=store.number("RCV");
    }
    public static void main(String[] args){
        GuiDriver.launch(args,(gui,stage)->{
            gui.login("manager.demo");
            new ReceiptManyLinesProbe(gui).run();
        });
    }
    private static String code(int i){return Integer.toString(82108001+i);}
    private static int units(int i){return i==LAST?12:1+i%6;}
    private long ordinal(){return store.read(manager,(c,a)->Sql.count(c,"SELECT last_ordinal FROM commit_counter"));}

    static List<Receipt.Line> registerDrinks(Store store,Store.Session manager) {
        Inventory catalog=new Inventory(store);
        var lines=new ArrayList<Receipt.Line>();
        for(int i=0;i<DRINKS.size();i++){
            Drink d=DRINKS.get(i);
            catalog.saveProduct(manager,Store.key(),new Inventory.ProductEdit(code(i),d.zh(),"瓶",
                new BigDecimal("4.00"),"",0,d.en(),"bottle",d.zh(),"瓶"));
            lines.add(new Receipt.Line(store.number("RL"),code(i),units(i)));
        }
        return lines;
    }
    private void registerDelivery() throws Exception {
        var lines=registerDrinks(store,manager).subList(0,LAST);
        Inventory catalog=new Inventory(store);
        catalog.opening(manager,Store.key(),store.number("OPEN"),new Inventory.StockForm(code(LAST),"W",7,"门店期初"));
        catalog.opening(manager,Store.key(),store.number("OPEN"),new Inventory.StockForm(code(LAST),"S",2,"货架期初"));
        BufferedImage note=new BufferedImage(450,200,BufferedImage.TYPE_INT_RGB);
        Graphics2D pen=note.createGraphics();
        try{
            pen.setColor(Color.WHITE);pen.fillRect(0,0,note.getWidth(),note.getHeight());
            pen.setColor(new Color(0x154438));pen.setFont(new Font("Dialog",Font.BOLD,28));pen.drawString("饮品送货单",28,57);
            pen.setFont(new Font("Dialog",Font.PLAIN,19));pen.drawString("本单共 24 种饮品",28,105);pen.drawString("茉莉花茶     12 瓶",28,150);
        }finally{pen.dispose();}
        ByteArrayOutputStream data=new ByteArrayOutputStream();ImageIO.write(note,"png",data);
        var original=new ReceiptImage("饮品送货单.png",data.toByteArray());
        var slot=Receipt.Slot.selected(Store.id("IMG"),1,original);
        receipt.save(manager,Store.key(),id,0,null,new Receipt.Form(lines,"",List.of(slot)),Map.of(slot.id(),original));
        g.log("Receipt "+id+" prepared with 23 lines; original PNG SHA-256 "+original.digest());
    }
    private void run() throws Exception {
        registerDelivery();
        g.click("language.zh");g.click("nav.inventory");g.tab("inventory.tabs",0);
        g.type("receipt.id",id);g.click("receipt.open");
        g.type("receipt.barcode",code(LAST));g.type("receipt.quantity","10");g.click("receipt.add");
        checkSelected(LAST);
        g.type("receipt.quantity","12");g.click("receipt.edit");checkSelected(LAST);
        g.click("receipt.submit");
        Receipt.View pending=receipt.open(manager,id);
        g.check(pending.status().equals("PENDING_REVIEW")&&pending.form().lines().size()==DRINKS.size(),"24 distinct drinks submitted");
        long before=ordinal();
        g.check(g.read("receipt.lineCount").contains("24"),"Wide receipt shows total 24: "+g.read("receipt.lineCount"));
        checkSelected(0);checkVisibleRows(7);checkBalancesVisible("0","0");g.shot("receipt-24-wide-zh");

        find(code(LAST),false);checkSelected(LAST);
        checkBalancesVisible("7","2");
        g.check(g.read("receipt.lineCount").contains("24"),"Last visible range: "+g.read("receipt.lineCount"));
        selectedScreenshot("receipt-24-last-zh");
        find("茶",true);checkSelected(20);
        for(int position:List.of(21,22,23,20)){g.click("receipt.nextMatch");checkSelected(position);}
        find("椰子水",true);checkSelected(12);
        find("查无此商品",false);checkSelected(12);
        g.check(g.read("status").equals("本单没有匹配的明细。"),"No match provides feedback: "+g.read("status"));
        find("JASMINE",false);checkSelected(LAST);
        find("茉莉花茶",true);checkSelected(LAST);
        resize(740,690);g.tab("receipt.narrow",1);
        g.check(g.read("receipt.imageState").equals("待审核"),"Pending review remains visible while reading the original");
        g.check(g.edt(()->((JLabel)g.component("receipt.image")).getIcon()!=null),"Narrow image tab displays the stored delivery note");
        JDialog original=g.openReceiptOriginal();
        g.edt(()->{original.dispose();return null;});
        g.tab("receipt.narrow",0);checkSelected(LAST);
        g.check(g.read("receipt.id").equals(id) && cell(LAST,2).toString().contains("12"),
                "Closing the original returned to "+id+" with jasmine tea, 12 bottles, selected");
        checkVisibleRows(5);checkBalancesVisible("7","2");selectedScreenshot("receipt-24-narrow-zh");
        g.click("language.en");checkSelected(LAST);
        g.check(cell(LAST,0).equals("Jasmine tea"),"Language switch retains the selected product in English");
        find("Jasmine tea",true);checkSelected(LAST);
        g.shot("receipt-24-narrow-en");
        find("橙汁",true);checkSelected(1);
        g.click("language.zh");find(code(LAST),false);checkSelected(LAST);
        g.check(ordinal()==before,"All scroll, search, language and image checks leave successful sequence "+before);

        resize(1160,780);String decision="逐行核对无误";
        g.type("receipt.reviewOpinion",decision);
        g.check(g.edt(()->{
            var approve=(JButton)g.component("receipt.approve");
            Rectangle bounds=new Rectangle(approve.getSize());approve.scrollRectToVisible(bounds);
            return approve.isEnabled() && approve.getVisibleRect().equals(bounds);
        }),"Manager can reach and read the complete approval action");
        g.shot("receipt-24-approval-zh");g.click("receipt.approve");
        var key=store.read(manager,(c,a)->(String)Sql.one(c,
            "SELECT i.request_key FROM op_intent i JOIN op_result r ON i.request_key=r.request_key WHERE i.target_id=? AND i.kind='RECEIPT_APPROVE'",id).get("REQUEST_KEY"));
        verifyStock(before+1);
        receipt.approve(manager,key,id,pending.version(),decision);
        g.click("receipt.lookup");verifyStock(before+1);
        g.log("Approval key "+key+" retains one commit with 24 original line postings after replay and lookup");
    }
    private void verifyStock(long expected) throws Exception {
        var approved=receipt.open(manager,id);
        g.check(approved.status().equals("APPROVED")&&ordinal()==expected,"Approved receipt "+id+" at ordinal "+expected);
        var postings=store.read(manager,(c,a)->Sql.rows(c,
            "SELECT l.line_id,l.barcode,s.position,s.quantity_delta,s.commit_ordinal FROM doc_line l JOIN stock_entry s ON s.source_line_id=l.line_id WHERE l.document_id=? ORDER BY l.barcode",id));
        g.check(postings.size()==DRINKS.size(),"24 postings for 24 submitted lines");
        for(int i=0;i<DRINKS.size();i++){
            var row=postings.get(i);
            if(!code(i).equals(row.get("BARCODE"))||!approved.form().lines().get(i).id().equals(row.get("LINE_ID"))
                    ||!"W".equals(row.get("POSITION"))||((Number)row.get("QUANTITY_DELTA")).intValue()!=units(i)
                    ||((Number)row.get("COMMIT_ORDINAL")).longValue()!=expected)throw new AssertionError("Unexpected stock row "+row);
        }
        var last=new Inventory(store).products(manager,code(LAST)).get(0);
        g.check(last.warehouse()==19&&last.shelf()==2,"Last item has W19/S2 after approval");
    }
    private void find(String query,boolean enter) throws Exception {
        g.type("receipt.findLine",query);
        if(enter)g.edt(()->{((JTextField)g.component("receipt.findLine")).postActionEvent();return null;});
        else g.click("receipt.nextMatch");
    }
    private Object cell(int row,int col) throws Exception {return g.edt(()->g.table("receipt.lines").getValueAt(row,col));}
    private void checkBalancesVisible(String warehouse,String shelf) throws Exception {
        for(String key:List.of("receipt.warehouse","receipt.shelf")){
            String expected=key.equals("receipt.warehouse")?warehouse:shelf;
            boolean visible=g.edt(()->{
                JLabel label=(JLabel)g.component(key);
                Rectangle bounds=new Rectangle(0,0,label.getWidth(),label.getHeight());
                return label.getText().equals(expected)&&!bounds.isEmpty()&&bounds.equals(label.getVisibleRect());
            });
            g.check(visible,key+" value "+expected+" is fully visible in the window");
        }
    }
    private void selectedScreenshot(String name) throws Exception {
        g.shot(name);
        BufferedImage image=ImageIO.read(g.output.resolve(name+".png").toFile());
        Point[] sample=g.edt(()->{
            JTable table=g.table("receipt.lines");Point[] positions=new Point[2];
            for(int offset=0;offset<2;offset++){
                Rectangle cell=table.getCellRect(table.getSelectedRow()-offset,0,true);
                positions[offset]=SwingUtilities.convertPoint(table,cell.x+cell.width-12,cell.y+cell.height/2,g.ui);
            }
            return positions;
        });
        g.check(image.getRGB(sample[0].x,sample[0].y)!=image.getRGB(sample[1].x,sample[1].y),
                "Selected final row has a visible highlight in "+name+".png");
    }
    private void checkSelected(int i) throws Exception {
        String mismatch=g.edt(()->{
            JTable t=g.table("receipt.lines");int row=t.getSelectedRow();
            if(row<0||!code(i).equals(t.getValueAt(row,1)))return "selected row index "+row;
            var viewport=(JViewport)t.getParent();
            Rectangle cell=t.getCellRect(row,1,true);
            return viewport.getViewRect().contains(cell)?null:"selected cell "+cell+", viewport "+viewport.getViewRect();
        });
        if(mismatch!=null){g.shot("receipt-24-selection-failure");throw new AssertionError(code(i)+": "+mismatch);}
        g.log("  Selected barcode "+code(i)+" is visible within the delivery table");
    }
    private void checkVisibleRows(int minimum) throws Exception {
        int[] visible=g.edt(()->{
            JTable t=g.table("receipt.lines");Rectangle visibleArea=t.getVisibleRect();int count=0;
            for(int row=0;row<t.getRowCount();row++)if(visibleArea.contains(t.getCellRect(row,1,true)))count++;
            return new int[]{count,t.getRowCount(),visibleArea.height};
        });
        g.check(visible[0]>=minimum&&visible[1]==DRINKS.size(),"Complete rows / total / visible height (px): "+Arrays.toString(visible));
    }
    private void resize(int width,int height) throws Exception {
        g.edt(()->{g.ui.setSize(width,height);g.ui.validate();return null;});
        g.edt(()->null);
    }
}
