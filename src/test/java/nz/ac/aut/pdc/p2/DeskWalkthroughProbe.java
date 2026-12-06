package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.List;
import javax.swing.*;

/** Visits each permitted work area on the packaged desktop, measuring actual control borders. */
public final class DeskWalkthroughProbe {
    private final GuiDriver g;
    private final boolean baseline;
    private String operator = "signed-out";

    private DeskWalkthroughProbe(GuiDriver g) {
        this.g = g;
        baseline = g.stage.startsWith("before-");
    }

    public static void main(String[] args) {
        GuiDriver.launch(args, (g, stage) -> new DeskWalkthroughProbe(g).run(stage));
    }

    private void run(String stage) throws Exception {
        for (String lang : List.of("en","zh")) {
            g.click("language."+lang);
            capture("sign-in", "Username, password, language and sign-in action");
        }
        g.type("username","clerk.a");
        g.type("password","incorrect");
        g.click("login");
        capture("login-retry","Error beside sign-in; login still enabled");
        g.check(g.edt(()->g.component("login").isEnabled()),"Wrong password allows retry");
        if(g.edt(()->GuiDriver.find(g.ui,"notice.dismiss")!=null)){
            g.click("notice.dismiss");
            g.check(g.edt(()->GuiDriver.find(g.ui,"notice.dismiss")==null),"Dismissed ordinary feedback");
        }
        operator = stage.endsWith("admin") ? "admin.demo" : stage.endsWith("clerk") ? "clerk.a" : "manager.demo";
        g.login(operator);
        for (String lang : List.of("zh","en")) {
            g.click("language."+lang);
            for (int width : List.of(1160,740)) {
                g.edt(()->{g.ui.setSize(width,width==740?690:780);g.ui.validate();return null;});
                g.edt(()->{g.ui.validate();return null;});
                walk(width);
            }
        }
        if(!baseline && operator.equals("admin.demo")) adminCorrection();
        g.click("logout");
        g.check(g.edt(()->GuiDriver.find(g.ui,"username")!=null),"Signed out to login");
    }

    private void adminCorrection() throws Exception {
        g.click("logout");g.login("manager.demo");g.click("nav.inventory");g.tab("inventory.tabs",3);
        g.click("loss.new");g.type("loss.barcode","82000001");g.type("loss.quantity","2");
        g.type("loss.reason","Two broken packs");g.type("loss.disposition","Recycled");
        g.click("loss.preview");g.click("loss.confirm");
        String displayed=g.read("loss.document");
        g.check(!displayed.isBlank(),"Manager's posted loss has a public number");
        g.click("logout");g.login("admin.demo");g.click("language.zh");
        g.click("nav.inventory");g.tab("inventory.tabs",3);g.type("loss.document",displayed);g.click("loss.open");
        g.type("loss.quantity","1");g.type("loss.reason","现场复核，一包破损");g.click("loss.preview");
        g.check(g.read("loss.result").contains("W → 9"),"Correction preview returns one unit to the warehouse");
        capture("admin-loss-correction-preview","Original loss, adjusted quantity and expected warehouse balance");
        g.click("loss.confirm");
        g.check(g.read("status").contains("已入账"),"Administrator confirmed the correction");
        capture("admin-loss-corrected","Confirmed correction and original loss number");
    }

    private void walk(int width) throws Exception {
        // At narrow widths the header uses the module selector. GuiDriver opens that selector.
        boolean clerk=operator.equals("clerk.a"), admin=operator.equals("admin.demo");
        g.click("nav.inventory");
        g.tab("inventory.tabs",0);
        checkNavigation(width);
        capture("receipts","Goods receipt chooser, line and ticket states; work area navigation");
        if(operator.equals("manager.demo")) {
            g.click("receipt.new");
            align("receipt.quantity","receipt.add");
            align("receipt.quantity","receipt.edit");
            reveal("receipt.save");
            align("receipt.note","receipt.save");
            capture("receipt-registration","Delivered units / Add or update line; note / Save correction");
        }
        g.tab("inventory.tabs",1);
        capture("shelf-opening","Action, barcode, location and quantity; preview and recent operations");
        if(!clerk) {
            g.tab("inventory.tabs",2);
            reveal("product.find");align("product.search","product.find");
            capture("catalog","Search input body / Find products");
            if(!baseline && operator.equals("manager.demo") && width==1160 && g.ui.isChinese())
                examineButton("product.find");
            if(!baseline) g.click("product.new");
            g.click("product.translations"); reveal("product.enName");
            capture("catalog-translations","English and Chinese product and unit fields");
            g.click("product.translations");
            if(!baseline) g.click("product.back");
            g.tab("inventory.tabs",3);
            reveal("loss.open");align("loss.document","loss.open");
            capture("loss","Registration number / Open registration");
            g.tab("inventory.tabs",4);
            capture("reversal","Original and reversal reason with decision controls");
        }
        if(!admin) {
            g.click("nav.checkout");
            align("sale.search","sale.find");align("sale.qty","sale.add");
            capture("checkout","Search / Find and quantity / Add to basket");
        }
        g.click("nav.after");
        g.tab("after.tabs",0);
        align("after.voucher","after.read");
        boolean readSample=!baseline&&clerk&&width==740&&!g.ui.isChinese();
        if(readSample){
            g.type("after.voucher","SL-DEMO-01");g.click("after.read");
            g.check(g.table("after.scope").getRowCount()==1,"Exact voucher authorized one displayed sale line");
        }
        capture("voucher","Exact original voucher field and read action");
        g.tab("after.tabs",1);
        if(!baseline)g.edt(()->{
            @SuppressWarnings("unchecked")
            JComboBox<String> kind=(JComboBox<String>)g.component("after.kind");
            int available=kind.getWidth()-kind.getInsets().right;
            for(Component child:kind.getComponents())if(child instanceof JButton arrow && child.isVisible())
                available=Math.min(available,arrow.getX());
            Component label=kind.getRenderer().getListCellRendererComponent(new JList<>(),
                    (String)kind.getSelectedItem(),-1,false,false);
            available-=kind.getInsets().left;
            g.check(label.getPreferredSize().width<=available,"After-sales type fits the closed selector: "+
                    label.getPreferredSize().width+" of "+available+" px");
            return null;
        });
        if(readSample){
            g.combo("after.kind","REFUND");g.type("after.reason","Unopened item");
            g.type("after.disposition","Inspection counter");g.click("after.add");
            g.shot("aftersale-return-entry-en-740");g.click("after.preview");
            JTable items=g.table("after.items");
            g.check(items.getRowCount()==1 && "1 / ¥ 8.00".equals(items.getValueAt(0,6)),
                    "One reviewed return. Units / value left: "+items.getValueAt(0,6));
        }
        capture("aftersale-lines","Returned line, reason, disposition, replacement, preview and settlement");
        if(!clerk) {
            g.click("nav.offers");
            align("offer.id","offer.load");
            capture("promotion","Existing list, promotion code / Load and new action");
            g.click("offer.new");
            capture("promotion-new","New promotion action and first field");
        }
        g.click("nav.history");
        JTabbedPane tabs=g.edt(()->(JTabbedPane)SwingUtilities.getAncestorOfClass(JTabbedPane.class,g.component("history.list")));
        align("history.query","history.find");
        capture("history-documents",clerk?"Own documents only; query field / Search":"Store documents; query field / Search");
        if(!clerk){
            g.edt(()->{tabs.setSelectedIndex(1);return null;});
            g.type("history.barcode","82000001");g.click("history.trace");align("history.barcode","history.trace");
            capture("history-movements","Product barcode / Trace; source and quantity columns");
            if(!baseline&&width==740&&!g.ui.isChinese()&&operator.equals("manager.demo")){
                var movements=g.table("history.movements");String number=movements.getValueAt(0,0).toString();
                g.row("history.movements",0);g.click("history.source");
                g.check(g.read("history.detail").contains(number),"Authorized movement opened the full detail for "+number);
                g.shot("history-movement-source-en-740");g.click("history.back");
            }
            g.edt(()->{tabs.setSelectedIndex(0);return null;});
        }
        g.click("nav.recovery");
        capture("reconcile","Operation, target, authorized records and check action");
    }

    private void checkNavigation(int width) throws Exception {
        g.edt(()->{
            if(GuiDriver.find(g.ui,"nav.inventory") instanceof JButton nav) {
                JLabel logo=findLogo(g.ui);
                if(logo==null)throw new AssertionError("Store logo is missing");
                Rectangle a=bounds(logo),b=bounds(nav);
                record("navigation logo / work area",a,b);
                if(!baseline)g.check(Math.abs(a.getCenterY()-b.getCenterY())<=1,"Logo and work-area buttons centered");
            } else g.check(GuiDriver.find(g.ui,"nav.modules")!=null,"Workspace selector available at "+width);
            return null;
        });
    }
    private static JLabel findLogo(Container parent) {
        for(Component c:parent.getComponents()) {
            if(!c.isShowing())continue;
            if(c instanceof JLabel l && l.getIcon()!=null && l.getIcon().getIconWidth()==34)return l;
            if(c instanceof Container group){JLabel found=findLogo(group);if(found!=null)return found;}
        }
        return null;
    }
    private void reveal(String id) throws Exception {
        g.edt(()->{JComponent c=(JComponent)g.component(id);c.scrollRectToVisible(new Rectangle(c.getSize()));return null;});
    }
    private void examineButton(String id) throws Exception {
        JButton button=g.edt(()->(JButton)g.component(id));
        Rectangle before=g.edt(()->bounds(button));
        g.edt(()->{g.ui.toFront();button.requestFocusInWindow();return null;});
        for(int i=0;i<20 && !g.edt(button::isFocusOwner);i++)Thread.sleep(50);
        g.check(g.edt(button::isFocusOwner),"Keyboard focus on "+id);
        capture("catalog-focus","Focused Find action and adjacent input border");
        g.edt(()->{button.getModel().setArmed(true);button.getModel().setPressed(true);return null;});
        try {
            capture("catalog-pressed","Pressed Find action and adjacent input border");
            g.check(g.edt(()->before.equals(bounds(button)) && button.getFontMetrics(button.getFont())
                    .stringWidth(button.getText())<=button.getWidth()-button.getInsets().left-button.getInsets().right+1),
                    "Button keeps its bounds and full caption in focused and pressed states");
        }finally{
            g.edt(()->{button.getModel().setArmed(false);button.getModel().setPressed(false);return null;});
        }
    }
    private Rectangle bounds(Component c) {
        return SwingUtilities.convertRectangle(c.getParent(),c.getBounds(),g.ui);
    }
    private void align(String field,String button) throws Exception {
        g.edt(()->{
            Rectangle a=bounds(g.component(field)),b=bounds(g.component(button));
            record(field+" / "+button,a,b);
            boolean overlap=a.y<b.y+b.height && b.y<a.y+a.height;
            if(!baseline && overlap)g.check(Math.abs(a.getCenterY()-b.getCenterY())<=1,
                    "Control centers align: "+field+" / "+button+" "+a+" "+b);
            if(!baseline && !overlap)g.check(b.y>=a.y+a.height,"Wrapped action follows the field: "+button);
            return null;
        });
    }
    private void record(String controls,Rectangle a,Rectangle b) throws Exception {
        g.log("GEOMETRY "+operator+" "+g.ui.getWidth()+"x"+g.ui.getHeight()+" "+(g.ui.isChinese()?"zh":"en")
                +" "+controls+" "+a+" "+b+" centerDelta="+(b.getCenterY()-a.getCenterY()));
    }
    private void capture(String state,String reference) throws Exception {
        String lang=g.ui.isChinese()?"zh":"en";
        String name=state+"-"+lang+"-"+g.ui.getWidth();
        g.shot(name);
        if(!baseline)DocumentTableChecks.onPage(g,state,name,
                operator.equals("clerk.a")&&!g.ui.isChinese()&&g.ui.getWidth()==740);
        double scale=g.edt(()->g.ui.getGraphicsConfiguration().getDefaultTransform().getScaleX());
        g.check(scale==1.25,"Windows scale "+scale);
        Files.writeString(g.output.resolve("pages.tsv"),String.join("\t",operator,state,lang,
                g.ui.getWidth()+"x"+g.ui.getHeight(),Double.toString(scale),reference,name+".png")+"\n",
                StandardCharsets.UTF_8,StandardOpenOption.CREATE,StandardOpenOption.APPEND);
    }
}

