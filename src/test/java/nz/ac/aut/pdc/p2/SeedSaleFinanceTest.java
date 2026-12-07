package nz.ac.aut.pdc.p2;

import java.nio.file.Path;
import java.sql.Connection;
import java.util.List;
import java.util.Map;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class SeedSaleFinanceTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    private static final String SALE="SALE-DEMO-01", KIND="SALE_CONFIRM", KEY="9f3242fe-af26-30b1-ad92-71c6e033d4e7";

    private static Map<String,Object> ledger(Path path) throws Exception {
        try(Connection c=Startup.connect(path,false)){
            c.setReadOnly(true);
            return Sql.one(c,"""
                    select last_ordinal,(select count(*) from document) as documents,
                        (select count(*) from op_intent) as requests,(select count(*) from op_result) as receipts,
                        (select count(*) from stock_entry) as movements,(select count(*) from money_entry) as payments,
                        (select sum(amount_signed) from money_entry) as net from commit_counter
                    """);
        }
    }

    @Test public void originalOperatorCanFindTheSeedPaymentByListOrExactNumberAfterReopen() throws Exception {
        Path path=temp.getRoot().toPath().resolve("grade");
        for(int open=0;open<2;open++){
            try(Store store=Store.open(path)){
                var before=ledger(path);
                var finance=new Finance(store);
                var b=store.login("clerk.b","DemoClerkB26");
                var byNumber=finance.reconcile(b,KIND,SALE,null);
                assertEquals("POSTED",byNumber.state());
                assertEquals(KEY,byNumber.key());
                assertEquals(2,Store.JSON.readTree(byNumber.summary()).required("receiptOrdinal").asInt());
                assertEquals(new java.math.BigDecimal("16.00"),
                        Store.JSON.readTree(byNumber.summary()).required("amount").decimalValue().setScale(2));
                assertEquals(List.of(byNumber),finance.scan(b));
                assertEquals(byNumber,finance.reconcile(b,KIND,SALE,KEY));
                assertFalse(finance.hasPaymentReference(b,"AFTERSALE_CONFIRM",SALE));
                var a=store.login("clerk.a","DemoClerkA26");
                assertTrue(finance.scan(a).isEmpty());
                assertFalse(finance.hasPaymentReference(a,KIND,SALE));
                assertThrows(SecurityException.class,()->finance.reconcile(a,KIND,SALE,null));
                assertTrue(finance.scan(store.login("manager.demo","DemoManager26")).isEmpty());
                assertEquals(before,ledger(path));
            }
        }
    }

    @Test public void contradictoryOriginalShelfPostingCanOnlyBeCheckedAgain() throws Exception {
        Path path=temp.getRoot().toPath().resolve("changed");
        try(Store store=Store.open(path)){
            var b=store.login("clerk.b","DemoClerkB26");
            try(Connection c=Startup.connect(path,false)){
                assertEquals(1,Sql.update(c,"update stock_entry set quantity_delta=-1 where source_line_id='SL-DEMO-01' and position='S'"));
            }
            var before=ledger(path);
            var finance=new Finance(store);
            var result=finance.reconcile(b,KIND,SALE,null);
            assertEquals(KEY,result.key());
            assertEquals("PENDING",result.state());
            assertTrue(result.input().isEmpty());
            assertTrue(result.summary().isEmpty());
            assertEquals(List.of(result),finance.scan(b));
            assertEquals(before,ledger(path));
        }
    }
}
