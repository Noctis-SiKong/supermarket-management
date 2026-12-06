package nz.ac.aut.pdc.p2;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Frame;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.event.InputEvent;
import java.sql.DriverManager;
import java.util.List;
import java.util.Map;
import javax.swing.*;

/** Drives the four inventory forms while the operator resizes the live Windows frame. */
public final class InventoryReflowProbe {
    private static final String ITEM="82000001";
    private final GuiDriver g;
    private final boolean baseline;
    private final Robot mouse;

    private InventoryReflowProbe(GuiDriver g, boolean baseline) throws Exception {
        this.g=g;
        this.baseline=baseline;
        mouse=new Robot(g.ui.getGraphicsConfiguration().getDevice());
        mouse.setAutoDelay(35);
    }

    public static void main(String[] args) {
        GuiDriver.launch(args,(g,stage)->new InventoryReflowProbe(g,stage.endsWith("-before")).run());
    }

    private void run() throws Exception {
        var before=accounts();
        g.login("manager.demo");g.click("language.zh");g.click("nav.inventory");
        g.edt(()->{g.ui.setExtendedState(Frame.NORMAL);g.ui.setBounds(100,70,1160,780);g.ui.toFront();return null;});
        double scale=g.edt(()->g.ui.getGraphicsConfiguration().getDefaultTransform().getScaleX());
        g.check(scale==1.25,"Windows display scale "+scale);
        g.tab("inventory.tabs",1);
        stock(false);
        g.combo("stock.mode","OPENING");
        stock(true);
        g.tab("inventory.tabs",2);
        if(!baseline)g.edt(()->{
            JTable table=g.table("product.results");
            JViewport list=(JViewport)table.getParent();
            int regularRows=list.getExtentSize().height/table.getRowHeight();
            g.log("Catalog browse viewport capacity: "+regularRows+" regular rows (design comparison: 8)");
            g.check(regularRows>=3,"Browse viewport retains room for at least three regular product rows");
            g.check(GuiDriver.find(g.ui,"product.barcode")==null,"Product editor only opens on request");
            return null;
        });
        g.type("product.search",ITEM);g.click("product.find");g.row("product.results",0);
        g.click("product.load");g.click("product.translations");
        String brand=g.read("product.name");
        resizeCase("catalog",List.of("product.barcode","product.name","product.unit","product.price","product.zeroNote",
                "product.translations","product.enName","product.enUnit","product.zhName","product.zhUnit","product.save","product.cancel"));
        g.check(g.read("product.barcode").equals(ITEM) && g.read("product.name").equals(brand),
                "Open catalog product and translations remain available after resizing");
        if(!baseline){
            g.click("product.back");
            g.check(g.read("product.search").equals(ITEM) && g.edt(()->g.table("product.results").getSelectedRow()==0),
                    "Returning to the catalog restores the filter and selected product");
        }
        g.tab("inventory.tabs",3);
        g.click("loss.new");g.type("loss.barcode",ITEM);g.type("loss.quantity","2");
        g.type("loss.reason","Transport damage");g.type("loss.disposition","Returned to supplier");
        g.click("loss.preview");
        String loss=g.read("loss.result");
        resizeCase("loss",List.of("loss.document","loss.open","loss.new","loss.barcode","loss.quantity","loss.position",
                "loss.reason","loss.disposition","loss.pending","loss.preview","loss.confirm","loss.dispose","loss.recent","loss.lookup"));
        g.check(g.read("loss.reason").equals("Transport damage") && g.read("loss.disposition").equals("Returned to supplier")
                && g.read("loss.quantity").equals("2") && g.read("loss.result").equals(loss) && enabled("loss.confirm"),
                "Loss data and unsubmitted preview survive both widths");
        g.tab("inventory.tabs",4);
        g.type("reverse.document","OPEN-DEMO-01");g.type("reverse.reason","Check delivery count");
        g.click("reverse.preview");
        String reversal=g.read("reverse.details");
        String document=g.read("reverse.document");
        g.check(!reversal.isEmpty(),"Read the reversal plan");
        resizeCase("reversal",List.of("reverse.document","reverse.reason","reverse.preview","reverse.confirm","reverse.cancel","reverse.details"));
        g.check(g.read("reverse.reason").equals("Check delivery count") && g.read("reverse.document").equals(document)
                && g.read("reverse.details").equals(reversal),"Reversal source, reason and plan survive both widths");
        g.click("reverse.cancel");
        var after=accounts();
        g.check(before.equals(after),"Independent JDBC before/after all previews, edits, resizes and cancellations: "+after);
    }

    private void stock(boolean opening) throws Exception {
        String name=opening?"opening":"shelving";
        g.check(!enabled("stock.confirm"),"Empty "+name+" has no confirmable preview");
        List<String> controls=new java.util.ArrayList<>(List.of("stock.mode","stock.barcode","stock.quantity","stock.preview",
                "stock.confirm","stock.cancel","stock.recent","stock.lookup"));
        if(opening){controls.add("stock.position");controls.add("stock.source");}
        else controls.addAll(List.of("stock.add","stock.update","stock.remove","stock.lines"));
        capture(name+"-empty","stock.preview",false);
        emptyStock(name);
        g.type("stock.barcode",ITEM);g.type("stock.quantity","2");
        if(opening)g.type("stock.source","Opening handover");
        else{g.click("stock.add");g.row("stock.lines",0);}
        g.click("stock.preview");
        String preview=g.read("stock.previewText");
        g.check(preview.contains("10 → "+(opening?"12":"8")) && preview.contains("5 → "+(opening?"5":"7")),
                "Both stock locations in "+name+" preview: "+preview);
        resizeCase(name,controls);
        g.check(g.read("stock.barcode").equals(ITEM) && g.read("stock.quantity").equals("2")
                        && g.read("stock.previewText").equals(preview) && enabled("stock.confirm"),
                "Entered product, units and approved preview remain available after resize");
        if(opening)g.check(g.read("stock.source").equals("Opening handover"),"Opening source retained");
        else g.check(g.edt(()->g.table("stock.lines").getSelectedRow()==0),"Selected stable shelving line retained");
        g.type("stock.quantity","3");
        capture(name+"-edited","stock.preview",false);
        if(!baseline){
            g.check(!enabled("stock.confirm"),"Changed quantity invalidated confirmation immediately");
            emptyStock(name+" edited");
        }
        g.click("stock.cancel");
        g.type("stock.barcode",ITEM);g.type("stock.quantity",opening?"0":"11");
        if(opening)g.type("stock.source","Opening handover");
        g.click("stock.preview");
        String failure=g.read("status");
        g.check(!failure.isBlank() && !enabled("stock.confirm"),"Rejected "+name+" preview has actionable feedback: "+failure);
        capture(name+"-rejected","stock.preview",false);
        g.click("stock.cancel");
        emptyStock(name+" cleared");
        capture(name+"-cleared","stock.preview",false);
    }

    private void emptyStock(String step) throws Exception {
        g.edt(()->{
            Component output=GuiDriver.find(g.ui,"stock.previewText");
            Rectangle action=bounds(g.component("stock.preview")), recent=bounds(g.component("stock.recent"));
            Component last=g.component("stock.recent");
            JViewport vp=viewport(last);
            int visible=recent.intersection(bounds(vp)).height;
            g.log(step+" result="+(output==null?"hidden":bounds(output))+" action="+action+" recent="+recent+
                    " gap="+(recent.y-action.y-action.height)+" recent visible height="+Math.max(0,visible)+"/"+recent.height);
            if(!baseline){
                g.check(output==null || output.getHeight()==0,"Empty preview reserves zero height");
                g.check(recent.y-action.y-action.height<45,"Recent entries follow the action group and field label");
            }
            return null;
        });
    }

    private void resizeCase(String name,List<String> controls) throws Exception {
        checkGeometry(name+"-wide",controls);
        drag(740,690);
        checkGeometry(name+"-narrow",controls);
        g.click("language.en");
        checkGeometry(name+"-narrow-en",controls);
        drag(1160,780);
        checkGeometry(name+"-wide-en",controls);
        g.click("language.zh");
    }

    private void checkGeometry(String name,List<String> controls) throws Exception {
        g.edt(()->{
            g.ui.validate();
            JViewport vp=viewport(g.component(controls.get(0)));
            int extent=vp.getExtentSize().width,view=vp.getView().getWidth();
            g.log(name+" manager.demo "+g.ui.getSize()+" viewport="+extent+" body="+view);
            if(!baseline)g.check(view==extent,"Entire form fits viewport without horizontal scrolling");
            for(String id:controls){
                Component c=g.component(id);
                Rectangle r=SwingUtilities.convertRectangle(c.getParent(),c.getBounds(),vp.getView());
                g.log("  "+id+" "+r+" enabled="+c.isEnabled());
                if(!baseline)g.check(r.width>0 && r.height>0 && r.x>=0 && r.x+r.width<=extent && r.y>=0 && r.y+r.height<=vp.getViewSize().height,
                        id+" reachable by vertical scrolling");
            }
            if(!baseline){
                String first="stock.mode",second="stock.barcode";
                if(name.startsWith("catalog")){
                    first="product.barcode";second="product.name";
                }
                if(name.startsWith("loss")){first="loss.barcode";second="loss.position";}
                if(name.startsWith("reversal")){first="reverse.document";second="reverse.reason";}
                Rectangle a=bounds(g.component(first)),b=bounds(g.component(second));
                boolean narrow=name.contains("narrow");
                g.check(narrow?a.x==b.x && b.y>=a.y+a.height:a.y==b.y && b.x>=a.x+a.width,
                        narrow?"Fields follow a single column":"Fields return to two columns");
            }
            return null;
        });
        capture(name,controls.get(0),false);
        if(name.contains("narrow"))capture(name+"-actions",controls.get(controls.size()-1),true);
    }

    private void capture(String name,String anchor,boolean bottom) throws Exception {
        g.edt(()->{
            JViewport vp=viewport(g.component(anchor));
            vp.setViewPosition(new Point(0,bottom?Math.max(0,vp.getViewSize().height-vp.getExtentSize().height):0));
            return null;
        });
        g.shot("inventory-"+name);
    }

    private static JViewport viewport(Component child) {
        JViewport page=null;
        for(Container p=child.getParent();p!=null && !(p instanceof DeskForm);p=p.getParent())
            if(p instanceof JViewport v)page=v;
        if(page==null)throw new AssertionError("Missing form viewport");
        return page;
    }
    private Rectangle bounds(Component c){return SwingUtilities.convertRectangle(c.getParent(),c.getBounds(),g.ui);}
    private boolean enabled(String id)throws Exception{return g.edt(()->g.component(id).isEnabled());}

    private void drag(int width,int height) throws Exception {
        for(int pass=0;pass<3;pass++){
            Rectangle r=g.edt(()->{g.ui.toFront();return g.ui.getBounds();});
            if(r.width==width && r.height==height)break;
            int x=r.x+r.width-2, y=r.y+r.height-2;
            mouse.mouseMove(x,y);mouse.mousePress(InputEvent.BUTTON1_DOWN_MASK);
            try{
                for(int step=1;step<=12;step++)
                    mouse.mouseMove(x+(width-r.width)*step/12,y+(height-r.height)*step/12);
            }finally{mouse.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);}
            mouse.waitForIdle();
        }
        Dimension actual=g.edt(g.ui::getSize);
        g.check(actual.equals(new Dimension(width,height)),"Native mouse resize reached "+actual.width+" x "+actual.height);
    }

    private Map<String,Object> accounts() throws Exception {
        try(var c=DriverManager.getConnection("jdbc:derby:"+g.db)){
            c.setReadOnly(true);c.setAutoCommit(false);
            var facts=Sql.one(c,"SELECT (SELECT LAST_ORDINAL FROM COMMIT_COUNTER) AS D2,"+
                    "(SELECT COUNT(*) FROM DOCUMENT) AS DOCUMENTS,(SELECT COUNT(*) FROM STOCK_ENTRY) AS MOVEMENTS,"+
                    "(SELECT COUNT(*) FROM OP_RESULT) AS RECEIPTS,"+
                    "(SELECT COUNT(*) FROM MONEY_ENTRY) AS PAYMENTS FROM SYSIBM.SYSDUMMY1");
            facts.put("WAREHOUSE",Sql.balance(c,ITEM,"W"));
            facts.put("SHELF",Sql.balance(c,ITEM,"S"));
            c.commit();return facts;
        }
    }
}
