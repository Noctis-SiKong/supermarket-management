package nz.ac.aut.pdc.p2;

import java.math.BigDecimal;
import java.nio.file.*;
import java.util.*;
import static org.junit.Assert.*;

public final class StoreJourneyProbe {
    private static final String CODE="0912736458",SALE="SALE-W01",LINE="SL-W01";
    private StoreJourneyProbe() {}
    public static void main(String[] args) {
        Path db=Path.of(args[0]);String action=args[1];
        if(action.equals("crashCatalog")) Startup.checkpoint=stage->{if(stage.equals("CATALOG"))Runtime.getRuntime().halt(23);};
        try(var store=Store.open(db)) {
            var manager=store.login("manager.demo","DemoManager26");var clerk=store.login("clerk.a","DemoClerkA26");
            var inventory=new Inventory(store);var sales=new Sales(store);var receipts=new Receipt(store);var history=new History(store);
            System.out.println("db="+db+" pid="+ProcessHandle.current().pid()+" phase="+action);
            if(action.equals("validate")) {
                store.read(manager,(c,a)->{
                    var version=c.getMetaData();
                    System.out.println(version.getDatabaseProductVersion()+" "+version.getDriverName()+" "+version.getDriverVersion());
                    var seed=Sql.one(c,"SELECT * FROM seed_state");
                    var sale=Sql.one(c,"SELECT confirmed_at FROM document WHERE document_id='SALE-DEMO-01'");
                    var businessDate=((java.sql.Timestamp)sale.get("CONFIRMED_AT")).toInstant().atZone(Startup.BUSINESS_ZONE).toLocalDate();
                    assertEquals(((java.sql.Date)seed.get("SEED_DATE")).toLocalDate().minusDays(1),businessDate);
                    assertEquals(3L,Sql.count(c,"SELECT COUNT(*) FROM op_result"));assertEquals(2L,Sql.balance(c,"82000003","S"));
                    assertEquals(3L,Sql.balance(c,"82000004","S"));
                    System.out.println("seed="+seed+" originalSaleDate="+businessDate);return null;
                });return;
            }
            if(action.equals("workday")) {
                assertTrue(inventory.products(manager,CODE).isEmpty());
                var item=new Inventory.ProductEdit(CODE,"澄禾棉签盒","盒",new BigDecimal("4.00"),null,0);
                inventory.saveProduct(manager,Store.key(),item);
                assertThrows(IllegalArgumentException.class,()->inventory.saveProduct(manager,Store.key(),item));
                check(store,manager,0,0,0);
                var opening=new Inventory.StockForm(CODE,"W",2,"开店交接清单");
                inventory.previewOpening(manager,opening);inventory.opening(manager,Store.key(),"OPEN-W01",opening);
                check(store,manager,2,0,1);
                var form=new Receipt.Form(List.of(new Receipt.Line("RL-W01",CODE,4)),"",List.of());
                receipts.save(manager,Store.key(),"RCV-W01",0,null,form,Map.of());
                receipts.submit(manager,Store.key(),"RCV-W01",1,null);check(store,manager,2,0,1);
                receipts.approve(manager,Store.key(),"RCV-W01",2,"核实实到四盒");check(store,manager,6,0,2);
                var transfer=new Inventory.StockForm(CODE,"W",3);
                var projected=inventory.previewTransfer(clerk,transfer);assertEquals(3,projected.shelfAfter());check(store,manager,6,0,2);
                inventory.confirmTransfer(clerk,Store.key(),"TR-W01",transfer);check(store,manager,3,3,4);
                var basket=List.of(new Sales.Item(LINE,CODE,2));var quote=sales.quote(clerk,basket);
                assertEquals(new BigDecimal("8.00"),quote.paid());check(store,manager,3,3,4);
                String key=Store.key();
                System.out.println("saleKey="+key+" receipt="+sales.confirm(clerk,SALE,basket,quote,true,key));
                check(store,manager,3,1,5);
            } else if(action.equals("reopen")) {
                check(store,manager,3,1,5);
                var detail=history.detail(clerk,SALE);
                assertEquals("clerk.a",detail.header().get("CONFIRMED_BY"));assertEquals(LINE,detail.lines().get(0).get("LINE_ID"));
                assertEquals(1,detail.money().size());assertEquals(new BigDecimal("8.00"),detail.money().get(0).get("AMOUNT_SIGNED"));
                var before=store.read(manager,(c,a)->Sql.count(c,"SELECT last_ordinal FROM commit_counter"));
                assertThrows(IllegalArgumentException.class,()->inventory.previewTransfer(clerk,new Inventory.StockForm(CODE,"W",4)));
                assertThrows(IllegalArgumentException.class,()->sales.quote(clerk,List.of(new Sales.Item("SL-REFUSED",CODE,2))));
                var rows=history.movements(manager,CODE);assertEquals(5,rows.size());
                for(var row:rows) assertFalse(history.detail(manager,(String)row.get("DOCUMENT_ID")).lines().isEmpty());
                assertThrows(SecurityException.class,()->history.detail(clerk,"SALE-DEMO-01"));
                assertEquals(before,store.read(manager,(c,a)->Sql.count(c,"SELECT last_ordinal FROM commit_counter")));
                System.out.println("history="+detail.header()+" money="+detail.money()+"\nstock="+rows);
                check(store,manager,3,1,5);
            } else throw new IllegalArgumentException(action);
        }
    }
    private static void check(Store store,Store.Session manager,int w,int s,int n) {
        store.read(manager,(c,a)->{
            assertEquals(w,Sql.balance(c,CODE,"W"));assertEquals(s,Sql.balance(c,CODE,"S"));
            assertEquals(n,Sql.count(c,"SELECT COUNT(*) FROM stock_entry e JOIN doc_line l ON e.source_line_id=l.line_id WHERE l.barcode=?",CODE));
            System.out.println("barcode="+CODE+" W/S="+w+"/"+s+" movements="+n);return null;
        });
    }
}
