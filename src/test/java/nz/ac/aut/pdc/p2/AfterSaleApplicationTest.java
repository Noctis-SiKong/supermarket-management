package nz.ac.aut.pdc.p2;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

/** A submitted photo and approval can never stand in for an actual counter exchange. */
public class AfterSaleApplicationTest {
    @Rule public TemporaryFolder folder=new TemporaryFolder();
    private Store db,other;
    private Store.Session clerk,manager,peer,clerkB;
    private AfterSale service;
    private String id="AS-COUNTER",line="SL-DEMO-01",payment;
    private AfterSale.Input form;
    private ReceiptImage photo;

    @Before public void open() throws Exception {
        Path location=folder.getRoot().toPath().resolve("shop");
        db=Store.open(location);other=Store.open(location);
        clerk=db.login("clerk.a","DemoClerkA26");manager=db.login("manager.demo","DemoManager26");
        peer=other.login("clerk.a","DemoClerkA26");clerkB=other.login("clerk.b","DemoClerkB26");
        service=new AfterSale(db);payment=Store.key();
        service.readOriginal(clerk,id,line,List.of(),Store.key());
        var bytes=new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(3,2,BufferedImage.TYPE_INT_RGB),"png",bytes);
        photo=new ReceiptImage("proof.png",bytes.toByteArray());
    }
    @After public void close(){if(other!=null)other.close();if(db!=null)db.close();}

    private AfterSale.Quote submit(String product,boolean quality){
        boolean exchange=product!=null;
        form=new AfterSale.Input(List.of(new AfterSale.Surrender("AL-TEST",line,exchange?"EXCHANGE":"REFUND",
                        1,false,quality,"Box damaged","Customer return cage")),
                exchange?List.of(new AfterSale.Outgoing("OUT-TEST",product,1,quality?"AL-TEST":null)):List.of());
        var q=service.preview(clerk,id,1,form);
        service.submit(clerk,id,1,form,q,List.of(photo),Store.key());
        return q;
    }
    private record Ledger(long shelf,long warehouse,int units,BigDecimal quota,long receipts,long money,
                          long losses,long issues,BigDecimal net){}
    private Ledger ledger(String outgoing){
        return other.read(peer,(c,a)->{
            var original=SalesDao.original(c,line);
            return new Ledger(Sql.balance(c,outgoing,"S"),Sql.balance(c,original.barcode(),"W"),
                    original.remaining(),original.remainingAmount(),
                    Sql.count(c,"select count(*) from op_result r join op_intent i on i.request_key=r.request_key where i.kind='AFTERSALE_CONFIRM' and i.target_id=?",id),
                    Sql.count(c,"select count(*) from money_entry where document_id=?",id),
                    Sql.count(c,"select count(*) from loss_record r join doc_line l on l.line_id=r.source_line_id where l.document_id=?",id),
                    Sql.count(c,"select count(*) from stock_entry s join doc_line l on l.line_id=s.source_line_id where l.document_id=?",id),
                    SalesDao.money(Sql.one(c,"select coalesce(sum(amount_signed),0.00) as amount from money_entry where document_id=?",id),"AMOUNT"));
        });
    }
    private void approved(){
        String key=Store.key();
        String decision=service.review(manager,id,2,true,"Checked the original picture",key);
        assertEquals(decision,service.review(manager,id,2,true,"Checked the original picture",key));
    }
    private void verifySettlement(String product,boolean quality,String expected) {
        String stock=product==null?"82000003":product;
        var initial=ledger(stock);var quote=submit(product,quality);assertEquals(initial,ledger(stock));
        assertEquals("IN_REVIEW",service.application(manager,id).state());
        assertArrayEquals(photo.bytes(),service.applicationImage(manager,id,2,1).bytes());
        assertThrows(RuntimeException.class,()->new AfterSale(other).applicationImage(clerkB,id,2,1));
        assertThrows(RuntimeException.class,()->service.confirm(clerk,id,2,form,quote,true,payment));
        assertThrows(RuntimeException.class,()->service.review(clerk,id,2,true,"",Store.key()));
        approved();assertEquals(initial,ledger(stock));
        assertThrows(RuntimeException.class,()->new AfterSale(other).beginHandoff(clerkB,id,2,Store.key(),Store.key()));
        service.beginHandoff(clerk,id,2,payment,Store.key());assertEquals(initial,ledger(stock));
        assertEquals(new BigDecimal(expected),service.counterPreview(clerk,id).net());
        String receipt=service.confirm(clerk,id,2,form,quote,true,payment);
        assertEquals(receipt,service.confirm(clerk,id,2,form,quote,true,payment));
        var actual=ledger(stock);
        assertEquals(initial.warehouse(),actual.warehouse());
        assertEquals(initial.shelf()-(product==null?0:1),actual.shelf());
        assertEquals(1,actual.units());assertEquals(new BigDecimal("8.00"),actual.quota());
        assertEquals(1,actual.receipts());assertEquals(1,actual.money());assertEquals(1,actual.losses());
        assertEquals(product==null?0:1,actual.issues());assertEquals(new BigDecimal(expected),actual.net());
        var shown=new AfterSale(other).application(peer,id);
        assertEquals("manager.demo",shown.reviewedBy());assertEquals("clerk.a",shown.deliveredBy());
        assertEquals(new BigDecimal(expected),shown.postedAmount());assertNotNull(shown.receiptOrdinal());
    }
    @Test public void photoRefundMovesMoneyAndEntitlementOnlyAfterCounterConfirmation(){verifySettlement(null,false,"-8.00");}
    @Test public void approvedExchangeRecordsOnlyTheTwoYuanDifference(){verifySettlement("82000004",false,"2.00");}
    @Test public void lowerPricedReplacementRefundsTheDifference(){
        var product=new Inventory.ProductEdit("00821006","Small cup","piece",new BigDecimal("6.00"),"",0);
        var inv=new Inventory(db);inv.saveProduct(manager,Store.key(),product);
        inv.opening(manager,Store.key(),"OPEN-SMALL",new Inventory.StockForm(product.barcode(),"S",3,"Test delivery"));
        verifySettlement(product.barcode(),false,"-2.00");
    }
    @Test public void qualityExchangeProducesAZeroMoneyEntryAndOneIssue(){verifySettlement("82000003",true,"0.00");}
    @Test public void liveCounterAloneMayExchangeAndRecoveryNeverReleasesItsCase(){
        var q=submit("82000004",false);approved();
        var otherService=new AfterSale(other);
        service.beginHandoff(clerk,id,2,payment,Store.key());
        assertThrows(RuntimeException.class,()->otherService.beginHandoff(peer,id,2,Store.key(),Store.key()));
        assertThrows(RuntimeException.class,()->otherService.releaseHandoff(peer,id,payment,Store.key()));
        assertThrows(RuntimeException.class,()->otherService.recoverUnprepared(peer,id,payment,q,true,Store.key()));
        assertThrows(RuntimeException.class,()->otherService.confirm(peer,id,2,form,q,true,payment));
        assertEquals(0,ledger("82000004").receipts());
        db.logout(clerk);
        assertEquals("NO_INTENT",new Finance(other).reconcile(peer,"AFTERSALE_CONFIRM",id,null).state());
        var checked=otherService.counterPreview(peer,id);
        otherService.recoverUnprepared(peer,id,payment,checked,true,Store.key());
        assertEquals(1,ledger("82000004").receipts());assertEquals(2,ledger("82000004").shelf());
    }
    @Test public void rejectedAndSupersededVersionsCannotBeHandedOver(){
        var q=submit("82000004",false);
        service.review(manager,id,2,false,"Photo does not show item",Store.key());
        assertEquals("Photo does not show item",service.application(clerk,id).reason());
        assertThrows(RuntimeException.class,()->service.beginHandoff(clerk,id,2,payment,Store.key()));
        service.reviseApplication(clerk,id,2,Store.key());
        service.submit(clerk,id,3,form,q,List.of(),Store.key());
        assertThrows(RuntimeException.class,()->service.review(manager,id,2,true,"",Store.key()));
        service.review(manager,id,4,true,"Checked in store",Store.key());
        assertThrows(RuntimeException.class,()->service.beginHandoff(clerk,id,2,payment,Store.key()));
        assertArrayEquals(photo.bytes(),service.applicationImage(manager,id,2,1).bytes());
        assertThrows(RuntimeException.class,()->service.applicationImage(manager,id,4,1));
        assertEquals(0,ledger("82000004").receipts());
    }
    @Test public void changedPriceStopsHandoffBeforeAnythingIsExchanged(){
        submit("82000004",false);approved();
        var inv=new Inventory(db);var product=inv.products(manager,"82000004").get(0);
        inv.saveProduct(manager,Store.key(),new Inventory.ProductEdit(product.barcode(),product.name(),product.unit(),
                new BigDecimal("11.00"),product.zeroNote(),product.version()));
        assertThrows(RuntimeException.class,()->service.beginHandoff(clerk,id,2,payment,Store.key()));
        assertEquals("APPROVED",service.application(manager,id).state());
        assertEquals(0,ledger("82000004").receipts());
    }
    private void sellRemainingMugs(){
        var sales=new Sales(other);
        var items=List.of(new Sales.Item("SL-LAST-MUGS","82000004",3));
        sales.confirm(peer,"SALE-LAST-MUGS",items,sales.quote(peer,items),true,Store.key());
    }
    @Test public void approvedApplicationCannotEnterHandoverWhenReplacementStockIsGone(){
        submit("82000004",false);approved();sellRemainingMugs();
        assertThrows(RuntimeException.class,()->service.beginHandoff(clerk,id,2,payment,Store.key()));
        assertEquals("APPROVED",service.application(manager,id).state());
        assertEquals(0,ledger("82000004").shelf());assertEquals(0,ledger("82000004").receipts());
    }
    @Test public void protectedCounterKeepsItsQuantityAndOriginalDifferenceAfterPriceChange(){
        var q=submit("82000004",false);approved();service.beginHandoff(clerk,id,2,payment,Store.key());
        assertThrows(RuntimeException.class,this::sellRemainingMugs);
        var inv=new Inventory(db);var item=inv.products(manager,"82000004").get(0);
        inv.saveProduct(manager,Store.key(),new Inventory.ProductEdit(item.barcode(),item.name(),item.unit(),new BigDecimal("11.00"),"",item.version()));
        db.faults(point->{if("PARTIAL".equals(point))throw new IllegalStateException("Injected business rollback");});
        assertThrows(RuntimeException.class,()->service.confirm(clerk,id,2,form,q,true,payment));db.faults(null);
        var result=new Finance(other).reconcile(peer,"AFTERSALE_CONFIRM",id,payment);assertEquals("UNPOSTED",result.state());
        new AfterSale(other).retry(peer,result.input(),payment);
        assertEquals(new BigDecimal("2.00"),ledger("82000004").net());assertEquals(2,ledger("82000004").shelf());
    }
    @Test public void consumedOriginalAllowanceStopsApprovedRefundAtTheCounter(){
        submit(null,false);approved();
        var side=new AfterSale(other);String otherCase="AS-ALL",pay=Store.key();
        side.readOriginal(peer,otherCase,line,List.of(),Store.key());
        var both=new AfterSale.Input(List.of(new AfterSale.Surrender("AL-BOTH",line,"REFUND",2,false,false,
                "Unopened","Returns cage")),List.of());
        var q=side.preview(peer,otherCase,1,both);
        side.submit(peer,otherCase,1,both,q,List.of(),Store.key());
        service.review(manager,otherCase,2,true,"Checked",Store.key());
        side.beginHandoff(peer,otherCase,2,pay,Store.key());side.confirm(peer,otherCase,2,both,q,true,pay);
        assertThrows(RuntimeException.class,()->service.beginHandoff(clerk,id,2,payment,Store.key()));
        assertEquals(0,ledger("82000003").units());assertEquals(0,ledger("82000003").receipts());
    }
}
