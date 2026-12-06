package nz.ac.aut.pdc.p2;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class InventoryWorkflowTest {
    @Rule public TemporaryFolder folder=new TemporaryFolder();
    Store store; Store.Session mgr,a,b,admin;Inventory inv;Receipt receipts;
    Path db;
    @Before public void setup() throws Exception {
        db=folder.getRoot().toPath().resolve("store"); open();
    }
    private void open(){
        store=Store.open(db);mgr=store.login("manager.demo","DemoManager26");admin=store.login("admin.demo","DemoAdmin26");
        a=store.login("clerk.a","DemoClerkA26");b=store.login("clerk.b","DemoClerkB26");
        inv=new Inventory(store);receipts=new Receipt(store);
    }
    @After public void close(){if(store!=null)store.close();}
    String product(String code,int w){
        inv.saveProduct(mgr,Store.key(),new Inventory.ProductEdit(code,"青禾抹布","件",new BigDecimal("4.00"),"",0));
        if(w>0)inv.opening(mgr,Store.key(),Store.id("OPEN"),new Inventory.StockForm(code,"W",w,"开店交接清单"));return code;
    }
    void stock(String b,long w,long s){var p=inv.products(mgr,b).get(0);assertEquals(w,p.warehouse());assertEquals(s,p.shelf());}
    @Test public void twoBrandsShareAProductNameButACompleteLeadingZeroBarcodeIsExact() {
        var first=new Inventory.ProductEdit("01234567","澄屿芒果汁","瓶",new BigDecimal("4.00"),"",0,
                "Clear Isle Mango juice","bottle","澄屿芒果汁","瓶");
        var other=new Inventory.ProductEdit("00012345678900","雾岭芒果汁","瓶",new BigDecimal("4.00"),"",0,
                "Mistwood Mango juice","bottle","雾岭芒果汁","瓶");
        inv.saveProduct(mgr,Store.key(),first);inv.saveProduct(mgr,Store.key(),other);
        for(String genericName:List.of("芒果汁","MANGO JUICE"))
            assertEquals(Set.of(first.barcode(),other.barcode()),
                    new HashSet<>(inv.products(a,genericName).stream().map(Inventory.Product::barcode).toList()));
        assertEquals(List.of(first.barcode()),inv.products(a,first.barcode()).stream().map(Inventory.Product::barcode).toList());
        assertEquals(List.of(other.barcode()),inv.products(a,"雾岭").stream().map(Inventory.Product::barcode).toList());
    }
    @Test public void receiptCatalogLooksUpExactProductsAcrossBatchesWithBothBalancesAndLanguages(){
        String custom=product("82000902",5);
        inv.confirmTransfer(mgr,Store.key(),Store.id("TR"),new Inventory.StockForm(custom,"W",2));
        var requested=new ArrayList<>(List.of("82000001","82000001"));
        for(int i=0;i<130;i++)requested.add("97100"+String.format(Locale.ROOT,"%03d",i));
        requested.add(custom);
        requested.add("82000002");
        var expected=List.of("82000001",custom,"82000002");
        var found=inv.productsByBarcode(mgr,requested);
        assertEquals(Set.copyOf(expected),found.keySet());
        for(String code:expected)assertEquals(inv.products(mgr,code).get(0),found.get(code));
        assertTrue(inv.productsByBarcode(mgr,List.of()).isEmpty());
    }
    static byte[] png(int color) throws Exception {
        var im=new BufferedImage(10,10,BufferedImage.TYPE_INT_RGB);im.setRGB(0,0,color);
        var buf=new ByteArrayOutputStream();assertTrue(ImageIO.write(im,"png",buf));return buf.toByteArray();
    }
    static Receipt.Form form(String code,int qty,String note,List<Receipt.Slot> slots){
        return new Receipt.Form(List.of(new Receipt.Line("LINE-CLOTH",code,qty)),note,slots);
    }
    @Test public void returnedClerkSavesOriginalBytesAndApprovalReplaysAfterReopen() throws Exception {
        String code=product("82000902",5),id="RCV-CLOTH";Path source=folder.getRoot().toPath().resolve("cloth.png");
        byte[] original=png(0xaa0000),replacement=png(0xbb00);Files.write(source,original);
        var first=ReceiptImage.select(source);var image1=Receipt.Slot.selected("CLOTH-IMG",1,first);
        Files.write(source,replacement); // Source changes before the selected buffer is posted.
        receipts.save(mgr,Store.key(),id,0,null,form(code,3,"",List.of(image1)),Map.of(image1.id(),first));
        assertArrayEquals(original,receipts.readImage(mgr,id,1,1));receipts.submit(mgr,Store.key(),id,1,null);
        receipts.returnForCorrection(mgr,Store.key(),id,2,"请核实到货数量","clerk.a");
        String round=receipts.open(a,id).round();
        assertThrows(SecurityException.class,()->receipts.open(b,id));
        assertThrows(SecurityException.class,()->receipts.readImage(b,id,2,1));
        var second=ReceiptImage.select(source);var image2=Receipt.Slot.selected(image1.id(),2,second);
        receipts.save(a,Store.key(),id,3,round,form(code,2,"已逐件复点，实到 2 件",List.of(image2)),Map.of(image2.id(),second));
        store.close();open(); // GUI cancel restores the same view from the original path.
        assertEquals(2,receipts.open(a,id).form().lines().get(0).quantity());
        assertArrayEquals(replacement,receipts.readImage(a,id,4,1));assertArrayEquals(original,receipts.readImage(mgr,id,2,1));
        receipts.submit(a,Store.key(),id,4,round);stock(code,5,0);
        assertThrows(SecurityException.class,()->receipts.readImage(a,id,4,1));
        assertThrows(SecurityException.class,()->receipts.approve(a,Store.key(),id,5,"OK"));
        String approval=Store.key();String result=receipts.approve(mgr,approval,id,5,"已核实");
        assertEquals(result,receipts.approve(mgr,approval,id,5,"已核实"));stock(code,7,0);
        assertArrayEquals(replacement,receipts.readImage(mgr,id,5,1));
        assertEquals(1L,(long)store.read(mgr,(c,actor)->Sql.count(c,"SELECT COUNT(*) FROM STOCK_ENTRY WHERE RECEIPT_REVIEW_ID IS NOT NULL")));
        assertEquals(2L,(long)store.read(mgr,(c,actor)->Sql.count(c,"SELECT COUNT(*) FROM ATTACHMENT WHERE RECEIPT_ID=?",id)));
    }
    @Test public void newCorrectionRoundRestoresReturnedVersionAndRejectsExpiredGrant() throws Exception {
        String code=product("82000902",5),id="RCV-ROUND";var img=new ReceiptImage("first.png",png(55));
        var slot=Receipt.Slot.selected("IMG",1,img);var original=form(code,3,"",List.of(slot));
        receipts.save(mgr,Store.key(),id,0,null,original,Map.of(slot.id(),img));
        assertEquals(List.of(id),receipts.list(mgr,"DRAFT"));assertTrue(receipts.list(admin,"DRAFT").isEmpty());
        assertThrows(SecurityException.class,()->receipts.readImage(admin,id,1,1));
        receipts.submit(mgr,Store.key(),id,1,null);
        receipts.returnForCorrection(mgr,Store.key(),id,2,"Recount","clerk.a");String firstRound=receipts.open(a,id).round();
        assertEquals(List.of(id),receipts.list(a,"NEEDS_CORRECTION"));assertTrue(receipts.list(mgr,"NEEDS_CORRECTION").isEmpty());
        assertEquals(original,receipts.open(a,id).form());assertArrayEquals(img.bytes(),receipts.readImage(a,id,2,1));
        assertThrows(SecurityException.class,()->receipts.save(b,Store.key(),id,3,firstRound,original,Map.of()));
        receipts.save(a,Store.key(),id,3,firstRound,form(code,3,"Recounted",List.of(slot)),Map.of());
        receipts.submit(a,Store.key(),id,4,firstRound);receipts.returnForCorrection(admin,Store.key(),id,5,"Check again","clerk.b");
        assertThrows(SecurityException.class,()->receipts.readImage(a,id,5,1));
        assertThrows(IllegalArgumentException.class,()->receipts.readImage(b,id,2,1));
        assertThrows(SecurityException.class,()->receipts.save(a,Store.key(),id,6,firstRound,original,Map.of()));
        assertArrayEquals(img.bytes(),receipts.readImage(b,id,5,1));stock(code,5,0);
    }
    @Test public void explanationOnlyCorrectionApprovesWithoutImagesAndTransferConservesStock(){
        String code=product("82000902",5),id="RCV-RECOUNT";
        receipts.save(mgr,Store.key(),id,0,null,form(code,3,"",List.of()),Map.of());
        receipts.submit(mgr,Store.key(),id,1,null);
        receipts.returnForCorrection(admin,Store.key(),id,2,"请核实到货数量",null);
        var correction=receipts.open(mgr,id);receipts.save(mgr,Store.key(),id,3,correction.round(),form(code,3,"已逐件复点，实到 3 件",List.of()),Map.of());
        receipts.submit(mgr,Store.key(),id,4,correction.round());receipts.approve(mgr,Store.key(),id,5,"已核实");stock(code,8,0);
        inv.confirmTransfer(a,Store.key(),Store.id("XFER"),new Inventory.StockForm(code,"W",2));stock(code,6,2);
        assertThrows(IllegalArgumentException.class,()->inv.previewTransfer(a,new Inventory.StockForm(code,"W",7)));stock(code,6,2);
    }
    @Test public void failedSubmissionPreservesPreviousDraftAndFailedSecondImageRollsBackEntireBatch() throws Exception {
        String code=product("82000902",5),id="RCV-FAULT";var img=new ReceiptImage("cloth.png",png(44));
        var slot=Receipt.Slot.selected("I-1",1,img);
        receipts.save(mgr,Store.key(),id,0,null,form(code,3,"",List.of(slot)),Map.of(slot.id(),img));
        String key=Store.key();store.faults(p->{if(p.equals("BEFORE_BUSINESS_COMMIT"))throw new IllegalStateException("Injected failure");});
        assertThrows(IllegalStateException.class,()->receipts.submit(mgr,key,id,1,null));store.faults(null);
        assertEquals("DRAFT",receipts.open(mgr,id).status());assertArrayEquals(img.bytes(),receipts.readImage(mgr,id,1,1));
        var good=Receipt.Slot.selected("I-2",1,img);var bad=new Receipt.Slot("I-3",1,img.format(),img.length(),"invalid");
        assertThrows(IllegalArgumentException.class,()->receipts.save(mgr,Store.key(),id,1,null,form(code,3,"",List.of(slot,good,bad)),Map.of("I-2",img,"I-3",img)));
        assertEquals(1L,(long)store.read(mgr,(c,actor)->Sql.count(c,"SELECT COUNT(*) FROM ATTACHMENT WHERE RECEIPT_ID=?",id)));stock(code,5,0);
        receipts.submit(mgr,key,id,1,null);assertEquals("PENDING_REVIEW",receipts.open(mgr,id).status());
    }
    @Test public void multiProductReversalChecksEveryLegAndReleasesOnlyPairedTransfers() {
        String one=product("82000911",0),two=product("82000912",0),id="RCV-AB",transfer="TRANS-B";
        var lines=List.of(new Receipt.Line("LA",one,5),new Receipt.Line("LB",two,5));
        receipts.save(mgr,Store.key(),id,0,null,new Receipt.Form(lines,"",List.of()),Map.of());receipts.submit(mgr,Store.key(),id,1,null);receipts.approve(mgr,Store.key(),id,2,"Checked");
        inv.confirmTransfer(a,Store.key(),transfer,new Inventory.StockForm(two,"W",2));
        store.close();open();Reversal rev=new Reversal(store);
        assertTrue(rev.preview(mgr,id).blockers().stream().anyMatch(s->s.contains(transfer)));
        assertThrows(IllegalArgumentException.class,()->rev.confirm(mgr,Store.key(),"BAD",id,3,"Wrong delivery"));stock(one,5,0);stock(two,3,2);
        rev.confirm(admin,Store.key(),"REV-T",transfer,1,"Returned to W");stock(two,5,0);
        assertThrows(SecurityException.class,()->rev.confirm(a,Store.key(),"REFUSED",id,3,"Wrong delivery"));
        assertTrue(rev.preview(mgr,id).blockers().isEmpty());rev.confirm(mgr,Store.key(),"REV-R",id,3,"Wrong delivery");stock(one,0,0);stock(two,0,0);
        assertEquals(4L,(long)store.read(mgr,(c,actor)->Sql.count(c,"SELECT COUNT(*) FROM STOCK_ENTRY WHERE REVERSE_OF_ID IS NOT NULL")));
    }
    @Test public void reversingExchangePairsPaymentStockAndOriginalEntitlementBeforeSaleReversal(){
        var after=new AfterSale(store);String exchange="AS-REVERSE",source="SALE-DEMO-01";
        after.readOriginal(a,exchange,"SL-DEMO-01",List.of(),Store.key());
        var surrendered=new AfterSale.Surrender("IN-REVERSE","SL-DEMO-01","EXCHANGE",1,false,false,"Exchange","送往回收区");
        var input=new AfterSale.Input(List.of(surrendered),List.of(new AfterSale.Outgoing("OUT-REVERSE","82000004",1,null)));
        var quote=after.preview(a,exchange,1,input);
        after.confirm(a,exchange,1,input,quote,true,Store.key());
        var service=new Reversal(store);
        assertFalse(service.preview(mgr,source).blockers().isEmpty());
        var plan=service.preview(admin,exchange);assertTrue(plan.blockers().isEmpty());
        service.confirm(admin,Store.key(),"REV-EX",exchange,plan.version(),"Duplicate exchange");stock("82000004",0,3);
        assertEquals(1L,(long)store.read(mgr,(c,actor)->Sql.count(c,"SELECT COUNT(*) FROM MONEY_ENTRY WHERE DOCUMENT_ID='REV-EX' AND AMOUNT_SIGNED=-2 AND REVERSE_OF_ID IS NOT NULL")));
        assertEquals(1L,(long)store.read(mgr,(c,actor)->Sql.count(c,"SELECT COUNT(*) FROM REDEMPTION WHERE ORIGINAL_SALE_LINE_ID='SL-DEMO-01' AND EFFECT='RELEASE' AND AMOUNT=8 AND REVERSE_OF_ID IS NOT NULL")));
        var restored=after.readOriginal(a,"AS-CHECK","SL-DEMO-01",List.of(),Store.key()).get(0);
        assertEquals(2,restored.remaining());assertEquals(new BigDecimal("16.00"),restored.remainingAmount());
        var released=service.preview(mgr,source);assertTrue(released.blockers().isEmpty());
        service.confirm(mgr,Store.key(),"REV-SALE",source,released.version(),"Duplicate sale");
        stock("82000003",0,4);
    }
    @Test public void translatedCatalogSearchAndVersionCheckKeepLiteralInputsTogether(){
        String code="82000971";var text=new Inventory.ProductEdit(code,"青禾方巾","件",new BigDecimal("5"),null,0,"Qinghe towel","piece","青禾方巾","件");
        inv.saveProduct(mgr,Store.key(),text);
        var english=inv.products(a,"TOWEL").get(0);assertEquals("Qinghe towel",english.displayName(false));assertEquals("piece",english.displayUnit(false));
        assertEquals("青禾方巾",inv.products(a,"方巾").get(0).displayName(true));
        inv.saveProduct(admin,Store.key(),new Inventory.ProductEdit(code,"青禾方巾","件",new BigDecimal("6"),null,1,"Qinghe hand towel","piece","青禾方巾","件"));
        assertThrows(IllegalArgumentException.class,()->inv.saveProduct(mgr,Store.key(),new Inventory.ProductEdit(code,"旧表单","袋",new BigDecimal("5"),null,1,"Stale name","bag",null,null)));
        var current=inv.products(a,code).get(0);assertEquals("青禾方巾",current.name());assertEquals("Qinghe hand towel",current.displayName(false));assertEquals(2,current.version());
        assertEquals("pack",Inventory.displayUnit("包",null,false));assertEquals("box",Inventory.displayUnit("盒",null,false));
        assertEquals("自定商品",Inventory.displayName(code,"自定商品",null,false));
        assertEquals("提",Inventory.displayUnit("提",null,false));
    }
    @Test public void productRequestNormalizesEquivalentPriceAndValidatesFieldLengths(){
        var f=new Inventory.ProductEdit("82000977","Test cloth","件",new BigDecimal("4"),"",0);
        String k=Store.key();String result=inv.saveProduct(mgr,k,f);
        assertEquals(result,inv.saveProduct(mgr,k,new Inventory.ProductEdit(f.barcode(),f.name(),f.unit(),new BigDecimal("4.00"),"",0)));
        assertThrows(IllegalArgumentException.class,()->inv.saveProduct(mgr,Store.key(),new Inventory.ProductEdit(f.barcode(),"X".repeat(257),f.unit(),f.price(),"",1)));
        assertEquals(1L,inv.products(mgr,f.barcode()).get(0).version());
    }
    @Test public void staleProductAndLossCorrectionKeepOriginalFacts() {
        String code=product("82000902",5);var old=inv.products(admin,code).get(0);
        inv.saveProduct(mgr,Store.key(),new Inventory.ProductEdit(code,old.name(),old.unit(),new BigDecimal("5"),"",old.version()));
        assertThrows(IllegalArgumentException.class,()->inv.saveProduct(admin,Store.key(),new Inventory.ProductEdit(code,"新名称","件",old.price(),"",old.version())));
        assertEquals("青禾抹布",inv.products(admin,code).get(0).name());
        var loss=new Loss(store);loss.record(mgr,Store.key(),"LOSS-1",new Loss.Form(code,"W",2,"Torn","Pending",true));stock(code,3,0);
        loss.dispose(mgr,Store.key(),"LOSS-1",1,"Recycled");stock(code,3,0);
        loss.correct(admin,Store.key(),"CORR-1",new Loss.Correction("LOSS-1",2,"W",1,"Recount","Recycled"));stock(code,4,0);
        assertEquals(1,loss.open(admin,"LOSS-1").quantity());
        assertEquals(2L,(long)store.read(mgr,(c,actor)->Sql.count(c,"SELECT QUANTITY FROM DOC_LINE WHERE DOCUMENT_ID='LOSS-1'")));
    }
}

