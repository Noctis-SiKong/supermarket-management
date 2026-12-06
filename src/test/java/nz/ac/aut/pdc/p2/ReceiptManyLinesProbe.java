package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import javax.imageio.ImageIO;
import javax.swing.*;

/** A 24-product delivery on an independent Derby store, opened in the packaged Swing workbench. */
public final class ReceiptManyLinesProbe {
    private static final List<ReceiptDrinks.Good> DRINKS=ReceiptDrinks.GOODS;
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
            var probe=new ReceiptManyLinesProbe(gui);
            if(stage.equals("receipt-brand-review"))probe.brandReview();
            else if(stage.equals("receipt-many-lines"))probe.run();
            else throw new IllegalArgumentException(stage);
        });
    }
    private static String code(int i){return DRINKS.get(i).code();}
    private static int units(int i){return DRINKS.get(i).quantity();}
    private long ordinal(){return store.read(manager,(c,a)->Sql.count(c,"SELECT last_ordinal FROM commit_counter"));}

    static List<Receipt.Line> registerDrinks(Store store,Store.Session manager) {
        return ReceiptDrinks.register(store,manager);
    }
    private void registerDelivery() throws Exception {
        var lines=registerDrinks(store,manager).subList(0,LAST);
        Inventory catalog=new Inventory(store);
        catalog.opening(manager,Store.key(),store.number("OPEN"),new Inventory.StockForm(code(LAST),"W",7,"门店期初"));
        catalog.opening(manager,Store.key(),store.number("OPEN"),new Inventory.StockForm(code(LAST),"S",2,"货架期初"));
        save(id,lines,ReceiptEvidenceSample.create());
        g.log("Receipt "+id+" prepared with 23 lines before the manager adds the last product.");
    }
    private void save(String number,List<Receipt.Line> lines,List<ReceiptEvidenceSample> pages){
        var slots=new ArrayList<Receipt.Slot>();
        var originals=new LinkedHashMap<String,ReceiptImage>();
        for(var page:pages){
            var slot=Receipt.Slot.selected(Store.id("IMG"),1,page.original());
            slots.add(slot);originals.put(slot.id(),page.original());
        }
        receipt.save(manager,Store.key(),number,0,null,new Receipt.Form(lines,"",slots),originals);
    }

    private record Reading(String name,String barcode,int arrived,long warehouse,long shelf){}
    private record Ledger(String status,long version,long ordinal,long movements,long payments,List<Reading> items){}
    private Ledger facts(){
        return store.read(manager,(c,actor)->{
            var view=Receipt.load(c,id);
            var items=new ArrayList<Reading>();
            for(var line:view.form().lines()){
                String barcode=line.barcode();
                String name=(String)Sql.one(c,"SELECT name FROM product WHERE barcode=?",barcode).get("NAME");
                items.add(new Reading(name,barcode,line.quantity(),Sql.balance(c,barcode,"W"),Sql.balance(c,barcode,"S")));
            }
            return new Ledger(view.status(),view.version(),Sql.count(c,"SELECT last_ordinal FROM commit_counter"),
                    Sql.count(c,"SELECT COUNT(*) FROM stock_entry"),Sql.count(c,"SELECT COUNT(*) FROM money_entry"),List.copyOf(items));
        });
    }

    private void brandReview() throws Exception {
        var all=new ArrayList<>(registerDrinks(store,manager));
        var first=all.get(0);
        var catalog=new Inventory(store);
        String mango=code(ReceiptDrinks.MANGO_A);
        catalog.opening(manager,Store.key(),store.number("OPEN"),new Inventory.StockForm(mango,"W",4,"Opening count"));
        catalog.opening(manager,Store.key(),store.number("OPEN"),new Inventory.StockForm(mango,"S",2,"Opening count"));
        String shortId=store.number("RCV");
        var one=ReceiptEvidenceSample.create(true);
        save(shortId,List.of(new Receipt.Line(store.number("RL"),first.barcode(),first.quantity())),List.of(one.get(0),one.get(2)));
        receipt.submit(manager,Store.key(),shortId,1,null);
        // The paper delivery lists share a date. Their first products are different in the receipt picker.
        java.util.Collections.swap(all,0,ReceiptDrinks.MANGO_A);
        var pages=ReceiptEvidenceSample.create();
        save(id,all,pages);receipt.submit(manager,Store.key(),id,1,null);
        Ledger before=facts();
        var date=receipt.open(manager,id).registrationDay();
        g.check(date.equals(receipt.open(manager,shortId).registrationDay()) && pages.stream().allMatch(p->p.printedDate().equals(date))
                && one.stream().allMatch(p->p.printedDate().equals(date)),"Review fixture: short "+shortId+", long "+id+", registered and printed on "+date);
        g.log("Independent read-only JDBC baseline "+before);
        for(int i=0;i<pages.size();i++){
            var data=receipt.readImage(manager,id,before.version(),i+1);
            g.check(Arrays.equals(data,pages.get(i).original().bytes()),"Derby original "+(i+1)+" SHA-256 "+ReceiptImage.hash(data));
        }
        g.click("language.zh");g.click("nav.inventory");g.tab("inventory.tabs",2);
        g.type("product.search","芒果汁");g.click("product.find");
        g.check(g.edt(()->g.table("product.results").getRowCount()==2
                && g.table("product.results").getValueAt(0,1).equals(DRINKS.get(ReceiptDrinks.MANGO_A).zh())
                && g.table("product.results").getValueAt(1,1).equals(DRINKS.get(ReceiptDrinks.MANGO_B).zh())),
                "Catalogue search by common name lists both complete brand and product names");
        g.shot("brand-catalog-zh");
        g.tab("inventory.tabs",0);g.type("receipt.id",id);g.click("receipt.open");
        for(boolean narrow:List.of(false,true)){
            resize(narrow?740:1160,narrow?690:780);
            for(boolean chinese:List.of(true,false)){
                g.click(chinese?"language.zh":"language.en");
                String term=chinese?"芒果汁":"Mango juice";
                find(term,true);
                assertReading(ReceiptDrinks.MANGO_A,before,chinese);
                g.click("receipt.nextMatch");
                assertReading(ReceiptDrinks.MANGO_B,before,chinese);
                find(chinese?"澄屿":"Clear Isle",false);assertReading(ReceiptDrinks.MANGO_A,before,chinese);
                find(code(ReceiptDrinks.MANGO_B),false);assertReading(ReceiptDrinks.MANGO_B,before,chinese);
                checkColumns();
                checkStockLabels();
                g.shot("brand-lines-"+(narrow?"narrow":"wide")+"-"+(chinese?"zh":"en"));
            }
        }
        g.click("language.zh");find(mango,false);assertReading(ReceiptDrinks.MANGO_A,before,true);
        g.tab("receipt.narrow",1);
        g.edt(()->{((JComboBox<?>)g.component("receipt.images")).setSelectedIndex(1);return null;});
        g.shot("brand-supplier-mango-note-zh");
        JDialog original=g.openReceiptOriginal();g.edt(()->{original.dispose();return null;});
        g.tab("receipt.narrow",0);assertReading(ReceiptDrinks.MANGO_A,before,true);
        g.shot("brand-return-to-item-zh");
        g.check(facts().equals(before),"All lookup, receipt image, selection, resize and language operations preserved the pending version, movements, money, quantities and ordinal "+before.ordinal());
    }

    private void assertReading(int index,Ledger before,boolean chinese)throws Exception{
        checkSelected(index);
        var drink=DRINKS.get(index);
        Reading db=before.items().stream().filter(p->p.barcode().equals(drink.code())).findFirst().orElseThrow();
        long w=index==ReceiptDrinks.MANGO_A?4:0,s=index==ReceiptDrinks.MANGO_A?2:0;
        g.check(db.arrived()==drink.quantity()&&db.warehouse()==w&&db.shelf()==s&&db.name().equals(drink.zh()),"JDBC reading "+db);
        String name=chinese?drink.zh():drink.en();
        int row=g.edt(()->g.table("receipt.lines").getSelectedRow());
        g.check(cell(row,0).equals(name)&&g.read("receipt.selectedProduct").equals(name)
                && cell(row,2).equals(drink.quantity()+(chinese?"瓶":" bottles")),"Selected product, table name and delivered amount agree: "+name+" · "+drink.quantity());
        checkBalancesVisible(""+w,""+s);
    }

    private void checkColumns()throws Exception{
        g.edt(()->{
            JTable t=g.table("receipt.lines");
            int width=((JViewport)t.getParent()).getExtentSize().width;
            int name=t.getColumnModel().getColumn(0).getWidth();
            int barcode=t.getColumnModel().getColumn(1).getWidth();
            int quantity=t.getColumnModel().getColumn(2).getWidth();
            g.check(name+barcode+quantity==width && name>=width*45/100
                    && barcode>=width/4 && quantity>=width/5,
                    "Product, barcode and quantity widths in "+width+" px viewport: "+name+", "+barcode+", "+quantity);
            for(int col=0;col<3;col++){
                var column=t.getColumnModel().getColumn(col);
                var heading=(JLabel)t.getTableHeader().getDefaultRenderer().getTableCellRendererComponent(t,column.getHeaderValue(),false,false,-1,col);
                boolean right=col==2;
                Rectangle header=t.getTableHeader().getHeaderRect(col);
                int anchor=right?header.x+header.width-heading.getInsets().right:header.x+heading.getInsets().left;
                if(heading.getHorizontalAlignment()!=(right?SwingConstants.RIGHT:SwingConstants.LEFT)
                        ||heading.getFontMetrics(heading.getFont()).stringWidth(heading.getText())>header.width-heading.getInsets().left-heading.getInsets().right)
                    throw new AssertionError("Incorrect header alignment or clipping: "+heading.getText()+" / "+header);
                for(int row=0;row<t.getRowCount();row++){
                    JComponent value=(JComponent)t.prepareRenderer(t.getCellRenderer(row,col),row,col);
                    Rectangle cell=t.getCellRect(row,col,false);
                    int cellAnchor=right?cell.x+cell.width-value.getInsets().right:cell.x+value.getInsets().left;
                    if(anchor!=cellAnchor)throw new AssertionError("Column "+col+" heading edge "+anchor+" cell edge "+cellAnchor);
                    if(value instanceof JLabel label){
                        if(label.getHorizontalAlignment()!=(right?SwingConstants.RIGHT:SwingConstants.LEFT)
                                ||label.getFontMetrics(label.getFont()).stringWidth(label.getText())>cell.width-value.getInsets().left-value.getInsets().right)
                            throw new AssertionError("Clipped or misaligned "+label.getText()+" / "+cell);
                    }else{
                        value.setSize(cell.width,Short.MAX_VALUE);
                        if(value.getPreferredSize().height>cell.height)throw new AssertionError("Clipped name at "+row+" cell "+cell+" needs "+value.getPreferredSize());
                    }
                }
                g.log("Header "+column.getHeaderValue()+" and "+t.getRowCount()+" normal/selected cells share "+(right?"right":"left")+" edge x="+anchor+" table px, column width="+header.width);
            }
            return null;
        });
    }

    private void checkStockLabels()throws Exception{
        g.edt(()->{
            for(String key:List.of("receipt.warehouse","receipt.shelf")){
                for(String part:List.of(".quantity.caption","",".unit")){
                    var label=(JLabel)g.component(key+part);
                    Insets in=label.getInsets();
                    Rectangle area=new Rectangle(in.left,in.top,label.getWidth()-in.left-in.right,label.getHeight()-in.top-in.bottom);
                    Rectangle glyphs=new Rectangle();
                    String drawn=SwingUtilities.layoutCompoundLabel(label,label.getFontMetrics(label.getFont()),label.getText(),null,
                            label.getVerticalAlignment(),label.getHorizontalAlignment(),label.getVerticalTextPosition(),
                            label.getHorizontalTextPosition(),area,new Rectangle(),glyphs,0);
                    g.check(drawn.equals(label.getText()) && label.getVisibleRect().contains(glyphs),
                            key+part+" fully visible: "+drawn+"; glyph bounds "+glyphs+" in "+label.getVisibleRect());
                }
            }
            JTable t=g.table("receipt.lines");
            Rectangle selected=t.getCellRect(t.getSelectedRow(),0,true);
            g.check(t.getVisibleRect().contains(selected),"Full selected name visible through both receipt viewports: "+selected+" in "+t.getVisibleRect());
            return null;
        });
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
        g.check(g.read("receipt.id").equals(g.visibleId(id)) && cell(LAST,2).toString().contains("12"),
                "Closing the original returned to "+id+" with jasmine tea, 12 bottles, selected");
        checkVisibleRows(5);checkBalancesVisible("7","2");selectedScreenshot("receipt-24-narrow-zh");
        g.click("language.en");checkSelected(LAST);
        g.check(cell(LAST,0).equals(DRINKS.get(LAST).en()),"Language switch retains the selected brand and product in English");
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
