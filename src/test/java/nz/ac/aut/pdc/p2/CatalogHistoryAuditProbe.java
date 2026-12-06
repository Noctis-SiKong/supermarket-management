package nz.ac.aut.pdc.p2;

import java.nio.file.Files;
import java.util.LinkedHashSet;
import java.util.Set;
import javax.swing.JTable;

/** Repeat the two audit observations on the bilingual workbench and its actual store. */
public final class CatalogHistoryAuditProbe {
    private static final String TOWEL="82000907", ORIGINAL="青禾方巾", ENGLISH="Qinghe square towel";
    private final GuiDriver g;
    private CatalogHistoryAuditProbe(GuiDriver gui){g=gui;}

    public static void main(String[] args){
        GuiDriver.launch(args,(gui,stage)->{
            var probe=new CatalogHistoryAuditProbe(gui);
            switch(stage){
                case "catalog-original"->probe.newProduct();
                case "catalog-original-reopen"->probe.translateAfterRestart();
                case "history-localized"->probe.history();
                default->throw new IllegalArgumentException(stage);
            }
        });
    }

    private long ordinal(){
        return g.ui.store().read(g.ui.session(),(c,a)->Sql.count(c,"SELECT last_ordinal FROM commit_counter"));
    }
    private void catalog()throws Exception{g.click("nav.inventory");g.tab("inventory.tabs",2);}
    private void expectProduct(String name,String unit)throws Exception{
        g.type("product.search",TOWEL);g.click("product.find");
        JTable results=g.table("product.results");
        g.check(results.getRowCount()==1 && TOWEL.equals(results.getValueAt(0,0))
                && name.equals(results.getValueAt(0,1)) && unit.equals(results.getValueAt(0,2)),
                "Catalog "+TOWEL+" = "+name+" / "+unit);
    }
    private String sell(String code)throws Exception{
        g.click("nav.checkout");g.type("sale.search",code);g.click("sale.find");g.type("sale.qty","1");g.click("sale.confirm");
        String number=g.sourceId(g.read("sale.document").split("   ·")[0]);
        g.check(number.startsWith("SALE-"),"Completed sale "+number+" for "+code);
        return number;
    }
    private void newProduct()throws Exception{
        g.login("manager.demo");catalog();g.click("product.new");
        g.type("product.barcode",TOWEL);g.type("product.name",ORIGINAL);g.type("product.unit","件");g.type("product.price","5.00");
        long before=ordinal();g.click("language.zh");g.click("language.en");
        g.check(g.read("product.name").equals(ORIGINAL)&&g.read("identity").contains("manager.demo")&&ordinal()==before,
                "Two language switches retained operator and original input at D2 "+before);
        g.click("product.save");g.check(ordinal()==before+1,"One product save at "+ordinal());expectProduct(ORIGINAL,"piece");
        g.shot("original-name-english");g.click("language.zh");expectProduct(ORIGINAL,"件");g.click("language.en");
        g.check(ordinal()==before+1,"Searching and switching did not post");
        g.ui.inventory.opening(g.ui.session(),Store.key(),g.ui.store().number("OPEN"),new Inventory.StockForm(TOWEL,"S",1,"Shelf opening"));
        String sale=sell(TOWEL);Files.writeString(g.output.resolve("sale-number.txt"),sale);
        checkSnapshot(sale);
    }
    private void checkSnapshot(String number)throws Exception{
        g.click("nav.history");g.type("history.query",number);g.click("history.find");g.row("history.list",0);g.click("history.open");
        String shown=g.read("history.detail");
        g.check(shown.contains(ORIGINAL) && shown.contains("5.00") && !shown.contains(ENGLISH),"History "+number+" shows "+ORIGINAL+" / 5.00");
        var line=g.ui.history.detail(g.ui.session(),number).lines().get(0);
        g.check(ORIGINAL.equals(line.get("PRODUCT_NAME_SNAPSHOT"))&&ORIGINAL.equals(line.get("PRODUCT_NAME_EN_SNAPSHOT")),
                "Original sale line "+line.get("LINE_ID")+" retains original and English sale-time text "+ORIGINAL);
        g.click("history.back");
    }
    private void translateAfterRestart()throws Exception{
        g.login("manager.demo");catalog();
        long before=ordinal();expectProduct(ORIGINAL,"piece");g.click("language.zh");expectProduct(ORIGINAL,"件");g.click("language.en");
        g.check(ordinal()==before,"Both reopened presentations kept D2 "+before);
        g.row("product.results",0);g.click("product.load");g.click("product.translations");
        g.type("product.enName",ENGLISH);g.type("product.enUnit","towel");g.click("product.save");
        expectProduct(ENGLISH,"towel");g.click("language.zh");expectProduct(ORIGINAL,"件");
        g.row("product.results",0);g.click("product.load");
        g.check(ORIGINAL.equals(g.read("product.name"))&&ordinal()==before+1,"One translation save. Original field still "+ORIGINAL);
        g.click("product.back");
        String sale=Files.readString(g.output.resolve("sale-number.txt"));
        checkSnapshot(sale);g.click("language.en");checkSnapshot(sale);
        g.check(ordinal()==before+1,"Both historic views are read only");
    }

    private Set<String> search(String query,String type)throws Exception{
        g.type("history.query",query);g.click("history.find");JTable table=g.table("history.list");
        var ids=new LinkedHashSet<String>();
        for(int row=0;row<table.getRowCount();row++){
            if(type!=null && !type.equals(table.getValueAt(row,1)))throw new AssertionError("Unexpected type "+table.getValueAt(row,1));
            ids.add(g.sourceId(table.getValueAt(row,0).toString()));
        }
        g.log("  "+g.read("identity")+" | query "+query+" -> "+ids);return ids;
    }
    private void history()throws Exception{
        g.login("clerk.a");String own=sell("82000001");g.click("logout");g.login("manager.demo");
        String aftersale=g.ui.store().number("AS");
        g.ui.after.saveDraft(g.ui.session(),aftersale,0,AfterSale.Input.empty(),Store.key());
        g.click("nav.history");long before=ordinal();
        for(boolean zh:new boolean[]{false,true}){
            g.click(zh?"language.zh":"language.en");
            String saleType=zh?"销售":"Sale",receiptType=zh?"收货":"Goods received";
            g.check(search(saleType,saleType).equals(Set.of(own,"SALE-DEMO-01")),"Manager sees both operators' sales");
            g.check(search(receiptType,receiptType).equals(Set.of("RCV-DEMO-01")),"Manager sees the seed receipt");
            String afterType=zh?"退换货":"Return or exchange";
            g.check(search(afterType,afterType).equals(Set.of(aftersale)),"After-sales and sales are distinct type filters");
        }
        g.check(search("SALE-DEMO-01",null).equals(Set.of("SALE-DEMO-01")),"Exact document number");
        String date=g.table("history.list").getValueAt(0,4).toString().substring(0,10);
        g.check(search(date,null).contains("SALE-DEMO-01"),"Displayed business date "+date+" includes the seed sale");
        g.shot("history-business-date");g.click("logout");g.login("clerk.a");g.click("nav.history");
        for(boolean zh:new boolean[]{true,false}){
            g.click(zh?"language.zh":"language.en");
            String saleType=zh?"销售":"Sale",receiptType=zh?"收货":"Goods received";
            g.check(search(saleType,saleType).equals(Set.of(own)),"Clerk sees only own sale");
            g.check(search(receiptType,receiptType).isEmpty(),"Clerk cannot list store receipts");
        }
        search(own,null);g.row("history.list",0);
        g.type("history.query","SALE-DEMO-01");g.click("history.open");
        g.check(g.read("status").contains("unavailable"),"Direct access to B's sale refused");
        g.type("history.query",own);g.click("history.open");g.check(g.read("history.detail").contains("clerk.a"),"Own detail accessible");
        g.check(ordinal()==before,"Role-scoped reads and both display languages left D2 at "+before);
    }
}
