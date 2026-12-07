package nz.ac.aut.pdc.p2;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import nz.ac.aut.pdc.supermarket.promotion.Promotion;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

/** Each case uses a grading store without overlapping demonstration offers. */
public class DynamicPromotionTest {
    @Rule public TemporaryFolder folder=new TemporaryFolder();
    private Store store;
    private Store.Session manager,clerk;
    private Inventory inventory;
    private Sales sales;
    private Path path;
    private LocalDate today;

    @Before public void start() {
        path=folder.getRoot().toPath().resolve("store");
        open();today=store.now().atZone(Startup.BUSINESS_ZONE).toLocalDate();
    }
    private void open(){
        store=Store.open(path);inventory=new Inventory(store);sales=new Sales(store);
        manager=store.login("manager.demo","DemoManager26");clerk=store.login("clerk.a","DemoClerkA26");
    }
    @After public void close(){if(store!=null)store.close();}
    private void category(String id){
        inventory.saveCategory(manager,Store.key(),new Inventory.Category(id,id,id,0));
    }
    private Inventory.ProductEdit item(String barcode,String price,long version){
        return new Inventory.ProductEdit(barcode,"Goods "+barcode,"pack",new BigDecimal(price),null,version);
    }
    private void addProduct(String barcode,String price,String category){
        inventory.saveProduct(manager,Store.key(),item(barcode,price,0),category);
        inventory.opening(manager,Store.key(),Store.id("OPEN"),new Inventory.StockForm(barcode,"S",5,"Sealed shelf packs"));
    }
    private Promotion dynamic(String id,String percent,String category,int priority){
        var scope=category==null?new Promotion.DynamicScope(Promotion.ScopeKind.STORE,null):
                new Promotion.DynamicScope(Promotion.ScopeKind.CATEGORY,category);
        return new Promotion(id,Promotion.Kind.PERCENT,new BigDecimal(percent),null,null,priority,
                today.minusDays(1).toString(),today.plusDays(1).toString(),Set.of(),scope);
    }
    private List<Sales.Item> basket(String... barcodes){
        return java.util.Arrays.stream(barcodes).map(code->new Sales.Item("SL-"+code,code,1)).toList();
    }
    private BigDecimal price(String... codes){return sales.quote(clerk,basket(codes)).paid();}
    private long count(String query,Object... args){return store.read(manager,(c,a)->Sql.count(c,query,args));}

    @Test public void mixedCategoryBasketFreezesOriginalPaymentAndRefundBasisWhileNewProductsMatch(){
        category("DAILY");category("DRINK");
        sales.savePromotion(manager,dynamic("DAILY90","90","DAILY",1),0,Store.key());
        addProduct("08322101","4.00","DAILY");addProduct("08322102","10.00","DAILY");addProduct("08322103","6.00","DRINK");
        var basket=basket("08322101","08322102","08322103");
        var quote=sales.quote(clerk,basket);
        assertEquals(new BigDecimal("18.60"),quote.paid());
        assertEquals(List.of(new BigDecimal("3.60"),new BigDecimal("9.00"),new BigDecimal("6.00")),
                quote.lines().stream().map(Sales.SaleLine::paid).toList());
        String key=Store.key();
        sales.confirm(clerk,"SALE-CATEGORY",basket,quote,true,key);
        addProduct("08322104","5.00","DAILY");assertEquals(new BigDecimal("4.50"),price("08322104"));
        inventory.saveProduct(manager,Store.key(),item("08322101","4.00",1),"DRINK");
        store.close();open();
        assertEquals(new BigDecimal("4.00"),price("08322101"));
        assertEquals(1,count("select count(*) from money_entry where document_id='SALE-CATEGORY' and request_key=? and amount_signed=18.60",key));
        var original=new AfterSale(store).readOriginal(clerk,"AS-CATEGORY","SL-08322101",List.of(),Store.key()).get(0);
        assertEquals(new BigDecimal("3.60"),original.remainingAmount());
        assertEquals(1,original.remaining());assertTrue(original.promotion().contains("DAILY90"));
    }

    @Test public void changingProductMembershipInvalidatesPreviewAndProtectsStaleConfiguration(){
        category("SNACK");category("DRINK");
        var snack=dynamic("SNACK80","80","SNACK",1);
        sales.savePromotion(manager,snack,0,Store.key());
        addProduct("08322201","5.00","SNACK");addProduct("08322202","5.00","DRINK");addProduct("08322203","6.00","DRINK");
        assertEquals(new BigDecimal("4.00"),price("08322201"));assertEquals(new BigDecimal("5.00"),price("08322202"));
        var basket=basket("08322201");var before=sales.quote(clerk,basket);
        var edit=item("08322201","5.00",1);inventory.saveProduct(manager,Store.key(),edit,"DRINK");
        assertThrows(IllegalArgumentException.class,()->inventory.saveProduct(manager,Store.key(),edit,"SNACK"));
        assertThrows(IllegalArgumentException.class,()->sales.confirm(clerk,"SALE-STALE",basket,before,true,Store.key()));
        assertEquals(0,count("select count(*) from document where document_id='SALE-STALE'"));
        inventory.saveProduct(manager,Store.key(),item("08322202","5.00",1),"SNACK");
        assertEquals(new BigDecimal("5.00"),price("08322201"));assertEquals(new BigDecimal("4.00"),price("08322202"));
        sales.savePromotion(manager,dynamic("SNACK80","90","DRINK",1),1,Store.key());
        assertThrows(IllegalArgumentException.class,()->sales.savePromotion(manager,snack,1,Store.key()));
        assertEquals(new BigDecimal("5.40"),price("08322203"));assertEquals(new BigDecimal("5.00"),price("08322202"));
    }

    @Test public void storeScopeIncludesNewUnclassifiedProductAndOverlapsUseExistingWinnerPriority(){
        category("SNACK");
        var storeOffer=dynamic("ALL90","90",null,2);
        sales.savePromotion(manager,storeOffer,0,Store.key());
        addProduct("08322301","10.00","");assertEquals(new BigDecimal("9.00"),price("08322301"));
        var categoryOffer=dynamic("SNACK90","90","SNACK",3);
        sales.savePromotion(manager,categoryOffer,0,Store.key());
        inventory.saveProduct(manager,Store.key(),item("08322301","10.00",1),"SNACK");
        var basket=basket("08322301");
        assertEquals("SNACK90",sales.quote(clerk,basket).promotion());
        inventory.saveProduct(manager,Store.key(),item("08322301","10.00",2),"");
        var expired=new Promotion("ALL90",Promotion.Kind.PERCENT,new BigDecimal("90"),null,null,2,
                today.minusDays(3).toString(),today.minusDays(1).toString(),Set.of(),storeOffer.dynamicScope());
        sales.savePromotion(manager,expired,1,Store.key());assertEquals(new BigDecimal("10.00"),price("08322301"));
        var future=new Promotion("ALL90",Promotion.Kind.PERCENT,new BigDecimal("90"),null,null,2,
                today.plusDays(1).toString(),today.plusDays(3).toString(),Set.of(),storeOffer.dynamicScope());
        sales.savePromotion(manager,future,2,Store.key());assertEquals(new BigDecimal("10.00"),price("08322301"));
    }
}
