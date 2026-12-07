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
            label=store.publicNumber(oldSale);assertTrue(label,label.matches("Sale-[0-9]{8}-[0-9]{4,}"));assertEquals(oldSale,store.internalNumber(label));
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
}
