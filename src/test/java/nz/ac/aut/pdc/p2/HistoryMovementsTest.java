package nz.ac.aut.pdc.p2;

import java.util.List;
import java.util.Map;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.*;

public class HistoryMovementsTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();

    @Test public void managementCanBrowseRecentPostedStockAndTraceAnExactBarcodeWithoutWriting() throws Exception {
        try(var store=Store.open(temp.getRoot().toPath().resolve("shop"),"SHOP")){
            var manager=store.login("manager.demo","DemoManager26");
            var admin=store.login("admin.demo","DemoAdmin26");
            var clerk=store.login("clerk.a","DemoClerkA26");
            var history=new History(store);
            List<Map<String,Object>> entries=store.read(manager,(c,a)->Sql.rows(c,
                    "SELECT stock_entry_id FROM stock_entry ORDER BY commit_ordinal DESC,event_key"));
            long ordinal=store.read(manager,(c,a)->Sql.count(c,"SELECT last_ordinal FROM commit_counter"));
            assertTrue(entries.size()>50);

            var recent=history.recentMovements(manager);
            assertEquals(50,recent.size());
            assertEquals(entries.subList(0,50).stream().map(e->e.get("STOCK_ENTRY_ID")).toList(),
                    recent.stream().map(e->e.get("STOCK_ENTRY_ID")).toList());
            assertEquals(recent,history.recentMovements(admin));
            for(var row:recent){
                assertNotNull(row.get("BARCODE"));
                assertNotNull(row.get("NAME"));
                assertNotNull(row.get("ACTOR_ID"));
                assertNotNull(row.get("COMPLETED_AT"));
            }
            var example=recent.get(0);
            var source=history.detail(manager,(String)example.get("DOCUMENT_ID"));
            assertTrue(source.stock().stream().anyMatch(e->e.get("STOCK_ENTRY_ID").equals(example.get("STOCK_ENTRY_ID"))));

            String barcode="00183023";
            var expectedAll=store.read(manager,(c,a)->Sql.rows(c,
                    "SELECT s.stock_entry_id FROM stock_entry s JOIN doc_line l ON l.line_id=s.source_line_id "
                            +"WHERE l.barcode=? ORDER BY s.commit_ordinal,s.event_key",barcode))
                    .stream().map(e->e.get("STOCK_ENTRY_ID")).toList();
            var exact=history.movements(manager,barcode);
            assertTrue(expectedAll.size()>1);
            assertEquals(expectedAll,exact.stream().map(e->e.get("STOCK_ENTRY_ID")).toList());
            long last=-1;
            for(var row:exact){
                assertEquals(barcode,row.get("BARCODE"));
                long next=((Number)row.get("COMMIT_ORDINAL")).longValue();
                assertTrue(next>=last);
                last=next;
            }
            for(String pos:List.of("S","W")){
                var expectedPos=store.read(manager,(c,a)->Sql.rows(c,
                        "SELECT s.stock_entry_id FROM stock_entry s JOIN doc_line l ON l.line_id=s.source_line_id "
                                +"WHERE l.barcode=? AND s.position=? ORDER BY s.commit_ordinal,s.event_key",barcode,pos))
                        .stream().map(e->e.get("STOCK_ENTRY_ID")).toList();
                var actualPos=history.movements(manager,barcode,pos);
                assertFalse(expectedPos.isEmpty());
                assertEquals(expectedPos,actualPos.stream().map(e->e.get("STOCK_ENTRY_ID")).toList());
                assertThrows(SecurityException.class,()->history.movements(clerk,barcode,pos));
            }
            assertTrue(history.movements(manager,"183023").isEmpty());
            assertThrows(SecurityException.class,()->history.recentMovements(clerk));
            assertThrows(SecurityException.class,()->history.movements(clerk,barcode));
            assertEquals(ordinal,(long)store.read(manager,(c,a)->Sql.count(c,"SELECT last_ordinal FROM commit_counter")));
        }
    }

    @Test public void sameCommitOrdinalMovementsAreOrderedByEventKey() throws Exception {
        try(var store=Store.open(temp.getRoot().toPath().resolve("shop-tie"),"SHOP")){
            var manager=store.login("manager.demo","DemoManager26");
            String transferId=store.number("TRF");
            new Inventory(store).confirmTransfer(manager,Store.key(),transferId,
                    new Inventory.StockForm("00183023","W",1,"Restock shelf for tie-break test"));

            var history=new History(store);
            var expectedTop2=store.read(manager,(c,a)->Sql.rows(c,
                    "SELECT s.stock_entry_id,s.commit_ordinal,s.event_key FROM stock_entry s "
                            +"JOIN doc_line l ON l.line_id=s.source_line_id WHERE l.document_id=? "
                            +"ORDER BY s.commit_ordinal DESC,s.event_key",transferId));
            assertEquals(2,expectedTop2.size());
            assertEquals(expectedTop2.get(0).get("COMMIT_ORDINAL"),expectedTop2.get(1).get("COMMIT_ORDINAL"));
            assertTrue(String.valueOf(expectedTop2.get(0).get("EVENT_KEY")).compareTo(String.valueOf(expectedTop2.get(1).get("EVENT_KEY")))<0);

            var recent=history.recentMovements(manager);
            assertEquals(50,recent.size());
            assertEquals(expectedTop2.stream().map(e->e.get("STOCK_ENTRY_ID")).toList(),
                    recent.subList(0,2).stream().map(e->e.get("STOCK_ENTRY_ID")).toList());

            var byBarcode=history.movements(manager,"00183023");
            var tail2=byBarcode.subList(byBarcode.size()-2,byBarcode.size());
            assertEquals(expectedTop2.stream().map(e->e.get("STOCK_ENTRY_ID")).toList(),
                    tail2.stream().map(e->e.get("STOCK_ENTRY_ID")).toList());
        }
    }
}
