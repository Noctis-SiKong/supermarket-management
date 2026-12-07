package nz.ac.aut.pdc.p2;

import java.math.BigDecimal;
import java.nio.file.*;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** A language-only amendment has no monetary effect and cannot rename a completed document. */
public class SalesLanguageTest {
    @Test public void frozenLabelsAndUnitsSurviveSubsequentCatalogEditsAndLanguageSwitches()throws Exception {
        assertEquals("",Sales.presentName(Map.of(),false));
        assertEquals("",Sales.presentUnit(Map.of(),true));
        var root=Files.createDirectories(Path.of("target","p2-test-databases"));
        try(var store=Store.open(Files.createTempDirectory(root,"language-").resolve("store"))){
            var manager=store.login("manager.demo","DemoManager26");var clerk=store.login("clerk.a","DemoClerkA26");
            var inventory=new Inventory(store);var sales=new Sales(store);var after=new AfterSale(store);
            String barcode="82000907",original=" 松港绿茶 ",unit="袋";
            var price=new BigDecimal("4.00");
            inventory.saveProduct(manager,Store.key(),new Inventory.ProductEdit(barcode,original,unit,price,null,0));
            inventory.opening(manager,Store.key(),"OPEN-TEA",new Inventory.StockForm(barcode,"S",4,"Four sealed bags"));
            var basket=List.of(new Sales.Item("LINE-TEA",barcode,2));var first=sales.quote(clerk,basket);
            inventory.saveProduct(manager,Store.key(),new Inventory.ProductEdit(barcode,original,unit,price,null,1,
                    "Songgang green tea","bag","松港绿茶","袋"));
            var current=sales.quote(clerk,basket);
            assertEquals(first.basis(),current.basis());assertEquals(original,current.lines().get(0).name());
            assertEquals("Songgang green tea",current.lines().get(0).displayName(false));
            assertEquals("袋",current.lines().get(0).displayUnit(true));
            sales.confirm(clerk,"SALE-TEA",basket,first,true,Store.key());
            inventory.saveProduct(manager,Store.key(),new Inventory.ProductEdit(barcode,"新茶","盒",new BigDecimal("6.00"),null,2,
                    "New tea","box","新茶","盒"));
            var source=after.readOriginal(clerk,"AFTER-TEA","LINE-TEA",List.of(),Store.key()).get(0);
            assertEquals(original,source.name());assertEquals("Songgang green tea",source.displayName(false));
            assertEquals("松港绿茶",source.displayName(true));assertEquals("bag",source.displayUnit(false));
            assertEquals(price,source.unitPrice());assertEquals(new BigDecimal("8.00"),source.paid());
            var form=new AfterSale.Input(List.of(new AfterSale.Surrender("RETURN-TEA","LINE-TEA","EXCHANGE",1,false,false,
                    "Customer requested replacement","客服柜台留存")),List.of(new AfterSale.Outgoing("ISSUE-TEA",barcode,1,null)));
            var q=after.preview(clerk,"AFTER-TEA",1,form);
            assertEquals("New tea",q.issues().get(0).displayName(false));assertEquals("盒",q.issues().get(0).displayUnit(true));
            inventory.saveProduct(manager,Store.key(),new Inventory.ProductEdit(barcode,"新茶","盒",new BigDecimal("6.00"),null,3,
                    "Fresh tea","carton","新茶","盒"));
            assertEquals(q.basis(),after.preview(clerk,"AFTER-TEA",1,form).basis());
            AfterSaleFixture.counter(after,clerk,manager,"AFTER-TEA",1,form,Store.key()).confirm();
            inventory.saveProduct(manager,Store.key(),new Inventory.ProductEdit(barcode,"当前商品","件",BigDecimal.ONE,null,4,
                    "Current catalog text","piece","当前商品","件"));
            var row=store.read(manager,(c,a)->Sql.one(c,"select * from replacement where line_id='ISSUE-TEA'"));
            assertEquals("新茶",row.get("PRODUCT_NAME_SNAPSHOT"));assertEquals("Fresh tea",Sales.presentName(row,false));
            assertEquals("carton",Sales.presentUnit(row,false));assertEquals("盒",Sales.presentUnit(row,true));
        }
    }
}
