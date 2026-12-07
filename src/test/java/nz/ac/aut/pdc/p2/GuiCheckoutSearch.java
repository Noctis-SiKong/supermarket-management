package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import javax.swing.*;

/** Run on a separate new shop store; native arrows, Enter, Escape and mouse drive the suggestions. */
public final class GuiCheckoutSearch {
    private final GuiDriver desk;
    private final Robot robot;
    private final List<Long> initialLedger;

    private GuiCheckoutSearch(GuiDriver desk) throws Exception {
        this.desk=desk;robot=new Robot();robot.setAutoDelay(35);
        initialLedger=ledger();
    }
    public static void main(String[] args) throws Exception {
        if(args.length!=3)throw new IllegalArgumentException("STAGE SHOP_DATABASE EVIDENCE_DIRECTORY");
        try(var shop=Store.open(Path.of(args[1]),"SHOP")) { /* Create the normal practice fixture before launching the desk. */ }
        GuiDriver.launch(args,(d,stage)->run(d));
    }
    static void run(GuiDriver d) throws Exception {new GuiCheckoutSearch(d).exercise();}

    private void exercise() throws Exception {
        desk.click("language.zh");desk.login("clerk.a");desk.click("nav.checkout");
        List<String> all=candidates();
        desk.check(all.containsAll(List.of("00183001","00183002","00183003","82000001")),"Practice catalog includes both brands and pack sizes");
        focus();desk.type("sale.search","82000001");await(()->visibleOptions()!=null,"exact barcode popup");key(KeyEvent.VK_DOWN);key(KeyEvent.VK_ENTER);
        desk.check("82000001".equals(selected()),"Keyboard selected the seeded Qinghe barcode 82000001");
        desk.type("sale.qty","2");desk.click("sale.add");
        var originalCart=cart();
        desk.check(originalCart.size()==1 && originalCart.get(0).get(0).contains("纸巾") && originalCart.get(0).get(1).startsWith("2"),"Two original Qinghe packs (82000001) explicitly added");
        desk.type("sale.qty","2");
        focus();desk.type("sale.search","纸");List<String> paper=candidates();
        desk.type("sale.search","纸巾");List<String> tissues=candidates();
        desk.check(tissues.containsAll(List.of("00183001","00183002","00183003")) && paper.containsAll(tissues) && paper.size()>tissues.size(),
                "Chinese typing narrows paper to tissues across two brands and distinct packs: "+tissues);
        await(()->visibleOptions()!=null,"tissue list");
        String label=renderedChoice("00183001");
        desk.check(label.contains("溪叶口袋纸巾") && label.contains("8 包装") && label.contains("00183001")
                && label.contains("4.00") && label.contains("在架 8"),"Chinese candidate shows brand, pack, complete code, price and shelf stock: "+label);
        desk.shot("checkout-search-tissues-zh");
        key(KeyEvent.VK_DOWN);key(KeyEvent.VK_ESCAPE);
        await(()->visibleOptions()==null,"Escape closed suggestions");
        desk.check(selected().equals("82000001") && desk.read("sale.qty").isEmpty() && cart().equals(originalCart),
                "Browsing and Escape leave the original row intact and detach its old quantity 2");
        // Delete a single Chinese character as a cashier would, then replace rapid successive terms.
        key(KeyEvent.VK_END);key(KeyEvent.VK_BACK_SPACE);
        desk.check(desk.read("sale.search").equals("纸") && candidates().equals(paper),"Backspace restores the wider paper matches");
        focus();desk.edt(()->{
            var field=(JTextField)desk.component("sale.search");field.setText("zz-no-such-item");field.setText("cloud");field.setText("zhijin");
            return null;
        });
        await(()->candidates().containsAll(tissues),"final pinyin query");
        desk.check(candidates().containsAll(tissues) && !candidates().contains("00183006") && selected().equals("82000001"),
                "Final pinyin term zhijin finds tissues and excludes the kitchen roll");
        desk.type("sale.search","no-such-product-913");await(()->candidates().isEmpty(),"empty results");
        desk.check(visibleOptions()==null && selected().equals("82000001") && cart().equals(originalCart),"No match leaves zero candidates and preserves the selected barcode and basket");
        desk.type("sale.search","");await(()->candidates().equals(all),"cleared search");
        desk.check(cart().equals(originalCart),"Clearing the query restores the initial list without changing the sale");
        desk.type("sale.search","00183003");
        await(()->visibleOptions()!=null && candidates().equals(List.of("00183003")),"leading-zero barcode");
        clickChoice("00183003");
        desk.check(selected().equals("00183003") && desk.read("sale.qty").isEmpty() && cart().equals(originalCart),
                "Chinese mouse selection kept the leading zeroes in 00183003 and did not reuse quantity 2");

        desk.click("language.en");var englishCart=cart();
        desk.check(englishCart.get(0).get(0).contains("Qinghe") && englishCart.get(0).get(1).startsWith("2"),"English basket has original Qinghe ×2");
        for(String term:List.of("纸巾","zhijin","00183002")){
            focus();desk.type("sale.search",term);await(()->visibleOptions()!=null,"English suggestions "+term);
            key(KeyEvent.VK_DOWN);key(KeyEvent.VK_ESCAPE);
            desk.check(selected().equals("00183003") && cart().equals(englishCart) && desk.read("sale.qty").isEmpty(),"English basket unchanged after "+term+" and Escape");
        }
        key(KeyEvent.VK_BACK_SPACE);
        desk.check(selected().equals("00183003") && cart().equals(englishCart),"English deletion preserves the selected barcode, original row and quantity");
        focus();desk.type("sale.search","Cloudmill bamboo tissues");
        await(()->visibleOptions()!=null && candidates().equals(List.of("00183003")),"English full name");
        clickChoice("00183003");
        desk.check(selected().equals("00183003") && desk.read("sale.qty").isEmpty() && cart().size()==1,
                "English mouse selection uses the Cloudmill tissue barcode without adding it");
        focus();desk.type("sale.search","Riverleaf");
        await(()->visibleOptions()!=null,"English brand suggestions");
        desk.check(candidates().containsAll(List.of("00183001","00183002")) && !candidates().contains("00183003"),
                "English Riverleaf search distinguishes both packs from the Cloudmill brand");
        String english=renderedChoice("00183002");
        desk.check(english.contains("Riverleaf soft tissues 100 sheets") && english.contains("00183002")
                && english.contains("7.50") && english.contains("On shelf 6"),"English candidate names its package, price and shelf stock: "+english);
        desk.shot("checkout-search-brand-en");
        List<String> matches=candidates();
        int at=matches.indexOf("00183002");for(int i=0;i<=at;i++)key(KeyEvent.VK_DOWN);
        key(KeyEvent.VK_ENTER);
        desk.check("00183002".equals(selected()) && desk.read("sale.qty").isBlank() && cart().size()==1,
                "English arrow keys and Enter select 00183002 while the existing basket stays at one line");
        desk.type("sale.qty","1");desk.click("sale.add");
        desk.check(cart().size()==2 && cart().stream().anyMatch(row->row.get(0).contains("Riverleaf soft tissues 100 sheets")
                        && row.get(1).startsWith("1")),
                "Explicit quantity and Add insert exactly one of the keyboard-selected pack");
        desk.check(ledger().equals(initialLedger),"Independent Derby read: documents, intents, receipts, money, stock, shelf balance and success order unchanged: "+initialLedger);
        desk.log("Windows IME composition and its physical commit Enter require a separate real-input review.");
    }
    private void focus() throws Exception {
        desk.edt(()->{desk.ui.toFront();desk.component("sale.search").requestFocusInWindow();return null;});
        await(()->desk.edt(()->desk.component("sale.search").isFocusOwner()),"search field focus");
    }
    private void key(int code){robot.keyPress(code);robot.keyRelease(code);robot.waitForIdle();}
    private List<String> candidates() throws Exception {
        return desk.edt(()->{
            var combo=(JComboBox<?>)desk.component("sale.product");
            var result=new ArrayList<String>();
            for(int i=0;i<combo.getItemCount();i++)result.add(((Inventory.Product)combo.getItemAt(i)).barcode());
            return List.copyOf(result);
        });
    }
    private String selected() throws Exception {
        return desk.edt(()->((JComboBox<?>)desk.component("sale.product")).getSelectedItem() instanceof Inventory.Product p?p.barcode():"");
    }
    @SuppressWarnings("unchecked")
    private JList<Inventory.Product> visibleOptions() throws Exception {
        return desk.edt(()->{
            for(Window window:Window.getWindows())if(window.isShowing()){
                Component found=GuiDriver.find(window,"sale.suggestions");
                if(found instanceof JList<?>)return (JList<Inventory.Product>)found;
            }
            return null;
        });
    }
    private int index(JList<Inventory.Product> options,String barcode) {
        for(int i=0;i<options.getModel().getSize();i++)if(barcode.equals(options.getModel().getElementAt(i).barcode()))return i;
        throw new AssertionError("Barcode absent from visible suggestions: "+barcode);
    }
    private String renderedChoice(String barcode) throws Exception {
        var list=visibleOptions();
        return desk.edt(()->{
            int row=index(list,barcode);var product=list.getModel().getElementAt(row);
            var label=(JLabel)list.getCellRenderer().getListCellRendererComponent(list,product,row,false,false);
            return label.getText();
        });
    }
    private void clickChoice(String barcode) throws Exception {
        var list=visibleOptions();
        Point point=desk.edt(()->{
            int row=index(list,barcode);list.ensureIndexIsVisible(row);
            var cell=list.getCellBounds(row,row);Point p=new Point(cell.x+cell.width/2,cell.y+cell.height/2);
            SwingUtilities.convertPointToScreen(p,list);return p;
        });
        robot.mouseMove(point.x,point.y);robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
        robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);robot.waitForIdle();
    }
    private List<List<String>> cart() throws Exception {
        return desk.edt(()->{
            var table=desk.table("sale.lines");var rows=new ArrayList<List<String>>();
            for(int r=0;r<table.getRowCount();r++)rows.add(List.of(table.getValueAt(r,0).toString(),
                    table.getValueAt(r,1).toString(),table.getValueAt(r,5).toString()));
            return rows;
        });
    }
    private List<Long> ledger() throws Exception {
        try(Connection c=Startup.connect(desk.db,false)){
            c.setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE);c.setAutoCommit(false);
            try {
                var facts=new ArrayList<Long>();
                for(String table:List.of("document","op_intent","op_result","money_entry","stock_entry"))
                    facts.add(Sql.count(c,"select count(*) from "+table));
                for(String code:List.of("82000001","00183002","00183003"))facts.add(Sql.balance(c,code,"S"));
                facts.add(Sql.count(c,"select last_ordinal from commit_counter"));c.commit();return List.copyOf(facts);
            }catch(Exception e){c.rollback();throw e;}
        }
    }
    private static void await(Callable<Boolean> condition,String description) throws Exception {
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(6);
        do{if(condition.call())return;Thread.sleep(25);}while(System.nanoTime()<deadline);
        throw new AssertionError("Timed out waiting for "+description);
    }
}
