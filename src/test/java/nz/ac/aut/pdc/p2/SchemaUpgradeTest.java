package nz.ac.aut.pdc.p2;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.*;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class SchemaUpgradeTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();

    /** Remove only post-freeze schema from the disposable database used to model an older installation. */
    static void removePracticeSchema(Connection c) throws Exception {
        for(String table:List.of("aftersale_counter_quota","aftersale_counter_stock","aftersale_counter_claim","aftersale_draft_image","aftersale_retired_request","aftersale_application_image","aftersale_application","store_profile","product_category_member"))
            Sql.update(c,"DROP TABLE "+table);
        Sql.update(c,"ALTER TABLE promotion DROP CONSTRAINT valid_offer_scope");
        Sql.update(c,"ALTER TABLE promotion DROP COLUMN category_id CASCADE");
        Sql.update(c,"ALTER TABLE promotion DROP COLUMN scope_kind RESTRICT");
        Sql.update(c,"DROP TABLE product_category");
    }

    @Test public void upgradingVersionOnePreservesOriginalSalesAndAddsSearchableShortReceiptNumbers() throws Exception {
        Path path=temp.getRoot().toPath().resolve("store");
        String oldSale=Store.id("SALE"), oldLine=Store.id("SL"), key=Store.key();
        long ordinal;
        try(var store=Store.open(path)){
            var a=store.login("clerk.a","DemoClerkA26");var sales=new Sales(store);
            var basket=List.of(new Sales.Item(oldLine,"82000001",2));
            sales.confirm(a,oldSale,basket,sales.quote(a,basket),true,key);
            ordinal=store.read(a,(c,actor)->Sql.count(c,"SELECT last_ordinal FROM commit_counter"));
            // Build the exact previous physical schema on a disposable fixture, preserving the original source facts.
            store.transaction(Connection.TRANSACTION_SERIALIZABLE,c->{
                removePracticeSchema(c);
                for(String t:List.of("sale_line","replacement")) for(String lang:List.of("en","zh")) {
                    Sql.update(c,"ALTER TABLE "+t+" DROP COLUMN product_name_"+lang+"_snapshot RESTRICT");
                    Sql.update(c,"ALTER TABLE "+t+" DROP COLUMN unit_"+lang+"_snapshot RESTRICT");
                }
                Sql.update(c,"DROP TABLE document_number");Sql.update(c,"DROP TABLE number_alias");Sql.update(c,"DROP TABLE product_text");
                Sql.update(c,"DROP SEQUENCE business_number RESTRICT");
                Sql.update(c,"ALTER TABLE op_intent DROP COLUMN transfer_rolled_back_at RESTRICT");
                Sql.update(c,"UPDATE seed_state SET schema_version=1 WHERE singleton_id=1");
                return null;
            });
        }
        String label;
        try(var store=Store.open(path)){
            var a=store.login("clerk.a","DemoClerkA26");var inventory=new Inventory(store);
            var tissue=inventory.products(a,"82000001").get(0);
            assertEquals("Qinghe tissues",tissue.displayName(false));assertEquals("青禾纸巾",tissue.displayName(true));
            assertEquals("pack",tissue.displayUnit(false));assertEquals(3,tissue.shelf());
            label=store.publicNumber(oldSale);assertTrue(label,label.matches("SALE-[0-9]{8}-[0-9]{4,}"));assertEquals(oldSale,store.internalNumber(label));
            assertEquals(oldSale,store.internalNumber(store.originalNumber(oldSale)));
            assertEquals(oldLine,store.internalNumber(store.publicNumber(oldLine)));
            var detail=new History(store).detail(a,label);
            assertEquals("Qinghe tissues",detail.lines().get(0).get("PRODUCT_NAME_EN_SNAPSHOT"));
            assertEquals("青禾纸巾",detail.lines().get(0).get("PRODUCT_NAME_SNAPSHOT"));
            assertEquals(new BigDecimal("8.00"),detail.money().get(0).get("AMOUNT_SIGNED"));
            assertEquals(1,new History(store).list(a,label).size());
            var manager=store.login("manager.demo","DemoManager26");
            var received=new History(store).detail(manager,"RCV-DEMO-01").lines().get(0);
            assertEquals("Qinghe cotton cloth",received.get("CURRENT_NAME_EN"));
            assertEquals("青禾棉布",received.get("CURRENT_NAME_ZH"));
            assertNull(received.get("PRODUCT_NAME_SNAPSHOT"));
            assertEquals("POSTED",new Finance(store).reconcile(a,"SALE_CONFIRM",oldSale,key).state());
            assertEquals(ordinal,(long)store.read(a,(c,actor)->Sql.count(c,"SELECT last_ordinal FROM commit_counter")));
        }
        try(var store=Store.open(path)){
            assertEquals(label,store.publicNumber(oldSale));
            assertNotEquals(label,store.number("SALE"));
        }
    }

    @Test public void missingReceiptNumberGeneratorPreservesTheDatabaseAndPreventsOpening() throws Exception {
        Path path=temp.getRoot().toPath().resolve("damaged-store");
        try(var store=Store.open(path)){
            store.transaction(Connection.TRANSACTION_SERIALIZABLE,c->Sql.update(c,"DROP SEQUENCE business_number RESTRICT"));
        }
        var ex=assertThrows(IllegalStateException.class,()->Store.open(path));
        assertTrue(ex.getMessage(),ex.getMessage().contains(path.toString()));
        assertTrue(java.nio.file.Files.isRegularFile(path.resolve("service.properties")));
    }

    @Test public void upgradingVersionFiveRetainsTheOriginalCounterQuoteAndBilingualCupLabels() throws Exception {
        Path path=temp.getRoot().toPath().resolve("v5-counter");
        String id="AS-UPGRADE-CUPS",paymentKey=Store.key();
        long lastOrdinal;
        try(var store=Store.open(path)){
            var clerk=store.login("clerk.a","DemoClerkA26");
            var manager=store.login("manager.demo","DemoManager26");
            var after=new AfterSale(store);
            after.readOriginal(clerk,id,"SL-DEMO-01",List.of(),Store.key());
            var input=new AfterSale.Input(List.of(new AfterSale.Surrender("UPGRADE-RETURN","SL-DEMO-01","EXCHANGE",1,
                    false,false,"Change to a travel cup","Returns counter")),
                    List.of(new AfterSale.Outgoing("UPGRADE-ISSUE","82000004",1,null)));
            after.saveDraft(clerk,id,1,input,Store.key());
            AfterSaleFixture.counter(after,clerk,manager,id,2,input,paymentKey);
            var inventory=new Inventory(store);
            var cup=inventory.products(manager,"82000004").get(0);
            inventory.saveProduct(manager,Store.key(),new Inventory.ProductEdit(cup.barcode(),"新版随行杯","盒",
                    new BigDecimal("11.00"),null,cup.version(),"Revised travel cup","box","新版随行杯","盒"));
            lastOrdinal=store.read(clerk,(c,a)->Sql.count(c,"select last_ordinal from commit_counter"));
            // Keep the real v3 approval, original handoff receipt and its monetary JSON tokens.
            store.transaction(Connection.TRANSACTION_SERIALIZABLE,c->{
                for(String table:List.of("aftersale_counter_stock","aftersale_counter_quota","aftersale_counter_claim","aftersale_draft_image"))
                    Sql.update(c,"drop table "+table);
                Sql.update(c,"update seed_state set schema_version=5 where singleton_id=1");
                return null;
            });
        }
        try(var store=Store.open(path)){
            var clerk=store.login("clerk.a","DemoClerkA26");
            var check=new Finance(store).reconcile(clerk,"AFTERSALE_CONFIRM",id,paymentKey);
            assertEquals("NO_INTENT",check.state());assertEquals(paymentKey,check.handoffKey());
            var quote=new AfterSale(store).counterPreview(clerk,id);
            assertEquals(new BigDecimal("2.00"),quote.net());
            var returned=quote.allocations().get(0).original();
            assertEquals("Qingwan drinking cup",returned.displayName(false));assertEquals("晴湾水杯",returned.displayName(true));
            assertEquals("piece",returned.displayUnit(false));assertEquals("件",returned.displayUnit(true));
            var issued=quote.issues().get(0);
            assertEquals("Qingwan travel cup",issued.displayName(false));assertEquals("晴湾随行杯",issued.displayName(true));
            assertEquals("piece",issued.displayUnit(false));assertEquals("件",issued.displayUnit(true));
            store.read(clerk,(c,a)->{
                assertEquals(1,Sql.count(c,"select count(*) from aftersale_application where document_id=? and application_version=3 and submitted_by='clerk.a' and decision='APPROVED' and handoff_key=?",id,paymentKey));
                assertEquals(1,Sql.count(c,"select count(*) from aftersale_counter_claim where document_id=? and application_version=3 and verified=1",id));
                assertEquals(3,Sql.balance(c,"82000004","S"));assertEquals(2,CounterProtection.availableShelf(c,"82000004"));
                assertEquals(0,Sql.count(c,"select count(*) from money_entry where document_id=?",id));
                assertEquals(0,Sql.count(c,"select count(*) from op_intent where request_key=?",paymentKey));
                assertEquals(0,Sql.count(c,"select count(*) from redemption where aftersale_id=?",id));
                assertEquals(lastOrdinal,Sql.count(c,"select last_ordinal from commit_counter"));return null;
            });
        }
    }
}
