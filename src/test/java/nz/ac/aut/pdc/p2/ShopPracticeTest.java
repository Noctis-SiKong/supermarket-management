package nz.ac.aut.pdc.p2;

import java.nio.file.Path;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class ShopPracticeTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();

    private void prepareShopWithoutManagerPayment(Path path) {
        var previous=Startup.checkpoint;
        try {
            Startup.checkpoint=stage->{if(stage.equals("SHOP_MANAGER_OPENING"))throw new IllegalStateException("Stop before checkout");};
            assertThrows(IllegalStateException.class,()->Store.open(path,"SHOP"));
        } finally { Startup.checkpoint=previous; }
    }

    @Test public void earlierShopGetsOneRealManagerPaymentWithoutChangingExistingStock() throws Exception {
        Path path=temp.getRoot().toPath().resolve("shop");
        prepareShopWithoutManagerPayment(path);
        long before;
        try(var c=Startup.connect(path,false)){
            assertEquals(0,Sql.balance(c,"00183021","S"));
            assertEquals(0,Sql.count(c,"select count(*) from document where kind='SALE' and created_by='manager.demo'"));
            assertEquals(0,Sql.count(c,"select count(*) from document where cast(reason as varchar(32672))='Shop checkout sample'"));
            before=Sql.count(c,"select last_ordinal from commit_counter");
            // A store already in use may have its own prices; the sample must actually check out at that price.
            Sql.update(c,"update product set selling_price=4.25,config_version=config_version+1 where barcode='00183021'");
        }
        for(int open=0;open<2;open++)try(var store=Store.open(path)){
            var manager=store.login("manager.demo","DemoManager26");
            var finance=new Finance(store);
            var checks=finance.scan(manager);
            assertEquals(1,checks.size()); var check=checks.get(0);
            assertEquals("POSTED",check.state());assertEquals("SALE_CONFIRM",check.kind());
            assertEquals("4.25",Store.JSON.readTree(check.summary()).required("amount").decimalValue().toPlainString());
            assertEquals(check,finance.reconcile(manager,check.kind(),check.target(),check.key()));
            var other=store.login("clerk.a","DemoClerkA26");
            assertFalse(finance.hasPaymentReference(other,check.kind(),check.target()));
            assertTrue(finance.scan(store.login("clerk.trial","DemoTrial26")).isEmpty());
            try(var c=Startup.connect(path,false)){
                assertEquals(before+2,Sql.count(c,"select last_ordinal from commit_counter"));
                assertEquals(1,Sql.count(c,"select count(*) from money_entry where request_key=? and document_id=? and amount_signed=4.25",check.key(),check.target()));
                var moves=Sql.rows(c,"select s.quantity_delta from stock_entry s join doc_line l on l.line_id=s.source_line_id where barcode='00183021' and position='S' order by commit_ordinal");
                assertEquals(List.of(1,-1),moves.stream().map(row->row.get("QUANTITY_DELTA")).toList());
                assertEquals(0,Sql.balance(c,"00183021","W"));assertEquals(0,Sql.balance(c,"00183021","S"));
            }
        }
    }

    @Test public void addedSampleLeavesAnExistingOpeningReversibleOnThePreferredProduct() throws Exception {
        Path path=temp.getRoot().toPath().resolve("shop");
        prepareShopWithoutManagerPayment(path);
        String original;
        try(var older=Store.privateSeedStore(path,java.time.LocalDate.now(Startup.BUSINESS_ZONE))){
            var manager=older.login("manager.demo","DemoManager26");
            original=older.number("OPEN");
            new Inventory(older).opening(manager,Store.key(),original,new Inventory.StockForm("00183021","S",3,"Shelf count"));
            assertTrue(new Reversal(older).preview(manager,original).blockers().isEmpty());
        }
        try(var upgraded=Store.open(path)){
            var manager=upgraded.login("manager.demo","DemoManager26");
            var check=new Finance(upgraded).scan(manager).get(0);
            upgraded.read(manager,(c,a)->{
                assertEquals(3,Sql.balance(c,"00183021","S"));
                assertNotEquals("00183021",Sql.one(c,"select barcode from doc_line where document_id=?",check.target()).get("BARCODE"));
                return null;
            });
            var reversal=new Reversal(upgraded);
            var plan=reversal.preview(manager,original);
            assertTrue(plan.blockers().isEmpty());
            reversal.confirm(manager,Store.key(),upgraded.number("REV"),original,plan.version(),"Correct the shelf count");
            assertEquals(0,(long)upgraded.read(manager,(c,a)->Sql.balance(c,"00183021","S")));
        }
    }

    @Test public void earlierShopCreatesFallbackProductWhenEveryPricedShelfAlreadyHasMovements() throws Exception {
        Path path=temp.getRoot().toPath().resolve("shop-fallback");
        prepareShopWithoutManagerPayment(path);
        try(var older=Store.privateSeedStore(path,java.time.LocalDate.now(Startup.BUSINESS_ZONE))){
            var manager=older.login("manager.demo","DemoManager26");
            var inventory=new Inventory(older);
            var untouched=older.read(manager,(c,a)->Sql.rows(c,
                    "SELECT p.barcode FROM product p WHERE p.selling_price>0 AND NOT EXISTS "
                            +"(SELECT 1 FROM doc_line l JOIN stock_entry s ON s.source_line_id=l.line_id "
                            +"WHERE l.barcode=p.barcode AND s.position='S') ORDER BY p.barcode"));
            assertFalse(untouched.isEmpty());
            for(var row:untouched){
                inventory.opening(manager,Store.key(),older.number("OPEN"),
                        new Inventory.StockForm((String)row.get("BARCODE"),"S",1,"Occupy shelf before upgrade"));
            }
        }
        long expectedOrdinal=-1;
        for(int open=0;open<2;open++)try(var store=Store.open(path)){
            var manager=store.login("manager.demo","DemoManager26");
            var checks=new Finance(store).scan(manager);
            assertEquals(1,checks.size());
            var check=checks.get(0);
            assertEquals("POSTED",check.state());
            assertEquals("SALE_CONFIRM",check.kind());
            assertEquals(0,new java.math.BigDecimal("3.00").compareTo(
                    Store.JSON.readTree(check.summary()).required("amount").decimalValue()));
            try(var c=Startup.connect(path,false)){
                long ordinal=Sql.count(c,"select last_ordinal from commit_counter");
                if(open==0)expectedOrdinal=ordinal; else assertEquals(expectedOrdinal,ordinal);
                assertEquals(1,Sql.count(c,"select count(*) from product where barcode='99183021' and selling_price=3.00"));
                assertEquals("99183021",Sql.one(c,"select barcode from doc_line where document_id=?",check.target()).get("BARCODE"));
                assertEquals(1,Sql.count(c,"select count(*) from money_entry where request_key=? and document_id=? and amount_signed=3.00",check.key(),check.target()));
                var moves=Sql.rows(c,"select s.quantity_delta from stock_entry s join doc_line l on l.line_id=s.source_line_id where l.barcode='99183021' and s.position='S' order by s.commit_ordinal");
                assertEquals(List.of(1,-1),moves.stream().map(row->row.get("QUANTITY_DELTA")).toList());
                assertEquals(0,Sql.balance(c,"99183021","W"));
                assertEquals(0,Sql.balance(c,"99183021","S"));
            }
        }
    }

    @Test public void afterSaleNotesLocalizeSeededFactsAndKeepOperatorTextVerbatim() {
        try(var store=Store.open(temp.getRoot().toPath().resolve("shop"),"SHOP")){
            var manager=store.login("manager.demo","DemoManager26");
            var service=new AfterSale(store);
            var notes=ShopAfterSaleNotes.forStore(store);
            String id=service.applications(manager,"CONFIRMED").stream().filter(s->s.endsWith("-6303")).findFirst().orElseThrow();
            var saved=service.application(manager,id);
            var line=saved.input().surrenders().get(0);
            assertEquals("Packaging checked / 包装已核对",saved.reason());
            assertEquals("Packaging checked",notes.review(id,saved.version(),saved.reason(),false));
            assertEquals("包装已核对",notes.review(id,saved.version(),saved.reason(),true));
            assertEquals("Unused cup in original packaging",notes.reason(id,line.lineId(),line.reason(),false));
            assertEquals("未使用，包装完整",notes.reason(id,line.lineId(),line.reason(),true));
            assertEquals("Returns inspection bin",notes.disposition(id,line.lineId(),line.disposition(),false));
            assertEquals("退货待检箱",notes.disposition(id,line.lineId(),line.disposition(),true));

            var pending=service.application(manager,service.applications(manager,"IN_REVIEW").get(0));
            service.review(manager,pending.id(),pending.version(),true,saved.reason(),Store.key());
            var human=service.application(manager,pending.id());
            for(boolean chinese:List.of(false,true)){
                assertEquals(saved.reason(),notes.review(human.id(),human.version(),human.reason(),chinese));
                assertEquals(saved.reason(),notes.review(id,saved.version()+1,saved.reason(),chinese));
                assertEquals(line.reason(),notes.reason(id,"RET-NEW",line.reason(),chinese));
                assertEquals("Bin B / A区",notes.disposition(id,line.lineId(),"Bin B / A区",chinese));
            }
        }
    }

    @Test public void interruptedPrivateCatalogIsNeverPublishedAndReopensWithOneSetOfCases() throws Exception {
        Path dir=temp.getRoot().toPath().resolve("shop");
        var previous=Startup.checkpoint;
        try {
            Startup.checkpoint=stage->{if(stage.equals("SHOP_CATALOG"))throw new IllegalStateException("Interrupt shop seed");};
            assertThrows(IllegalStateException.class,()->Store.open(dir,"SHOP"));
        } finally { Startup.checkpoint=previous; }
        assertFalse(java.nio.file.Files.exists(dir));
        String firstDay=java.nio.file.Files.readAllLines(dir.resolveSibling("shop.bootstrap-owner")).get(2);
        try(var restored=Store.open(dir,"SHOP")){
            var clerk=restored.login("clerk.a","DemoClerkA26");
            restored.read(clerk,(c,a)->{
                assertEquals(firstDay,Sql.one(c,"SELECT seed_date FROM seed_state").get("SEED_DATE").toString());
                assertEquals(30,Sql.count(c,"SELECT COUNT(*) FROM product"));
                assertEquals(6,Sql.count(c,"SELECT COUNT(*) FROM doc_line WHERE line_id LIKE 'SL-SHOP-%'"));
                return null;
            });
        }
    }

    @Test public void shopProfileReopensOriginalReceiptsAndLeavesUnusedVouchersIndependentOfGrading() {
        Path dir=temp.getRoot().toPath();
        Path practice=dir.resolve("shop");
        long last;
        try(var store=Store.open(practice,"SHOP")){
            var clerk=store.login("clerk.a","DemoClerkA26");
            var trial=store.login("clerk.trial","DemoTrial26");
            assertEquals("SHOP",store.purpose());
            assertEquals(30,new Inventory(store).products(clerk,"").size());
            assertTrue(new Finance(store).scan(trial).isEmpty());
            var service=new AfterSale(store);
            for(String state:List.of("IN_REVIEW","APPROVED"))assertEquals(1,service.applications(clerk,state).size());
            last=store.read(clerk,(c,a)->{
                assertEquals(3,Sql.balance(c,"00183024","S"));
                for(String line:List.of("SL-SHOP-05","SL-SHOP-06")){
                    var original=SalesDao.original(c,line);
                    assertEquals(2,original.remaining());
                    assertEquals("16.00",original.remainingAmount().toPlainString());
                    assertEquals(0,Sql.count(c,"SELECT COUNT(*) FROM read_trace WHERE sale_id=?",original.saleId()));
                }
                return Sql.count(c,"SELECT last_ordinal FROM commit_counter");
            });
        }
        try(var again=Store.open(practice)){
            assertEquals("SHOP",again.purpose());
            assertEquals(last,(long)again.read(again.login("clerk.a","DemoClerkA26"),(c,a)->Sql.count(c,"SELECT last_ordinal FROM commit_counter")));
        }
        try(var grading=Store.open(dir.resolve("grading"),"GRADING")){
            assertEquals(4,new Inventory(grading).products(grading.login("clerk.a","DemoClerkA26"),"").size());
        }
    }
}
