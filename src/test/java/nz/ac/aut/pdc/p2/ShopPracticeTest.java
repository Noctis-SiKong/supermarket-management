package nz.ac.aut.pdc.p2;

import java.nio.file.Path;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class ShopPracticeTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();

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
