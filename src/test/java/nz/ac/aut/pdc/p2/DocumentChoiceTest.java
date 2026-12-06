package nz.ac.aut.pdc.p2;

import java.util.List;
import java.util.Map;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class DocumentChoiceTest {
    @Rule public TemporaryFolder folder=new TemporaryFolder();

    @Test public void receiptChoicesFollowTheLiveCorrectionRoundAndUseTheRegisteredDay(){
        try(var store=Store.open(folder.getRoot().toPath().resolve("store"))){
            var manager=store.login("manager.demo","DemoManager26");
            var a=store.login("clerk.a","DemoClerkA26");
            var b=store.login("clerk.b","DemoClerkB26");
            var service=new Receipt(store);
            var draft=new Receipt.Form(List.of(new Receipt.Line("Z","82000001",2),
                    new Receipt.Line("A","82000002",7),new Receipt.Line("B","82000001",1)),"",List.of());
            String id=store.number("RCV");
            service.save(manager,Store.key(),id,0,null,draft,Map.of());
            service.submit(manager,Store.key(),id,1,null);
            var selected=service.choices(manager,"PENDING_REVIEW").stream().filter(c->c.id().equals(id)).findFirst().orElseThrow();
            assertEquals(service.open(manager,id).registrationDay(),selected.day());
            assertEquals("Qinghe tissues + 1 other product",selected.english());
            assertTrue(selected.chinese().contains("青禾纸巾"));
            assertTrue(service.choices(a,"PENDING_REVIEW").isEmpty());
            service.returnForCorrection(manager,Store.key(),id,2,"Please recount","clerk.a");
            assertEquals(List.of(id),service.list(a,"NEEDS_CORRECTION"));
            assertTrue(service.choices(b,"NEEDS_CORRECTION").isEmpty());
            assertThrows(SecurityException.class,()->service.open(b,id));
            String round=service.open(a,id).round();
            service.save(a,Store.key(),id,3,round,new Receipt.Form(draft.lines(),"Count verified",List.of()),Map.of());
            service.submit(a,Store.key(),id,4,round);
            assertTrue(service.choices(a,"NEEDS_CORRECTION").isEmpty());
            assertThrows(SecurityException.class,()->service.open(a,id));
        }
    }

    @Test public void reviewerSeesTheReturnedSubmissionUntilTheAssignedClerkResubmits() throws Exception {
        try(var store=Store.open(folder.getRoot().toPath().resolve("store"))){
            var manager=store.login("manager.demo","DemoManager26");
            var admin=store.login("admin.demo","DemoAdmin26");
            var a=store.login("clerk.a","DemoClerkA26");
            var service=new Receipt(store);
            String id=store.number("RCV"),attachment=store.number("IMG"),line=store.number("RL");
            var first=new ReceiptImage("A.png",InventoryWorkflowTest.png(0x330000));
            var second=new ReceiptImage("B.png",InventoryWorkflowTest.png(0x003300));
            var original=new Receipt.Form(List.of(new Receipt.Line(line,"82000002",3)),"",List.of(Receipt.Slot.selected(attachment,1,first)));
            var recount=new Receipt.Form(List.of(new Receipt.Line(line,"82000002",2)),"Second count",List.of(Receipt.Slot.selected(attachment,2,second)));
            service.save(manager,Store.key(),id,0,null,original,Map.of(attachment,first));
            service.submit(manager,Store.key(),id,1,null);
            service.returnForCorrection(manager,Store.key(),id,2,"Check quantity","clerk.a");
            String round=service.open(a,id).round();
            service.save(a,Store.key(),id,3,round,recount,Map.of(attachment,second));
            assertEquals(recount,service.open(a,id).form());
            assertArrayEquals(second.bytes(),service.readImage(a,id,4,1));
            for(var reviewer:List.of(manager,admin)){
                var shown=service.open(reviewer,id);
                assertEquals("Check quantity",shown.opinion());assertEquals("clerk.a",shown.assigned());
                assertEquals(4,shown.version());assertEquals(2,shown.formVersion());assertEquals(original,shown.form());
                assertArrayEquals(first.bytes(),service.readImage(reviewer,id,shown.formVersion(),1));
                assertThrows(SecurityException.class,()->service.readImage(reviewer,id,4,1));
                assertTrue(service.history(reviewer,id).stream().noneMatch(e->e.get("ACTION").equals("SAVE_CORRECTION")));
                var generic=new History(store).detail(reviewer,id);
                assertEquals(3,((Number)generic.lines().get(0).get("QUANTITY")).intValue());
                assertTrue(generic.events().stream().noneMatch(e->e.get("ACTION").equals("SAVE_CORRECTION")));
            }
            service.submit(a,Store.key(),id,4,round);
            var visible=service.open(manager,id);
            assertEquals(5,visible.formVersion());assertEquals(recount,visible.form());
            assertArrayEquals(second.bytes(),service.readImage(manager,id,visible.formVersion(),1));
            assertThrows(SecurityException.class,()->service.open(a,id));
        }
    }

    @Test public void deniedDraftLookupPreservesTheClerksExistingDraftAndVoucherGrant(){
        try(var store=Store.open(folder.getRoot().toPath().resolve("store"))){
            var a=store.login("clerk.a","DemoClerkA26");
            var b=store.login("clerk.b","DemoClerkB26");
            var service=new AfterSale(store);
            String other=store.number("AS"),own=store.number("AS");
            String theirKey=Store.key(),ownKey=Store.key();
            service.readOriginal(a,other,"SL-DEMO-01",List.of(),theirKey);
            var original=service.readOriginal(b,own,"SL-DEMO-01",List.of(),ownKey);
            var saved=service.draft(b,own);
            long sequence=store.read(b,(c,actor)->Sql.count(c,"SELECT last_ordinal FROM commit_counter"));
            assertThrows(IllegalArgumentException.class,()->service.draft(b,other));
            assertThrows(IllegalArgumentException.class,()->service.disclose(b,other,theirKey));
            assertEquals(saved,service.draft(b,own));
            assertEquals(original,service.disclose(b,own,ownKey));
            assertEquals(List.of(ownKey),service.readKeys(b,own));
            assertEquals(sequence,(long)store.read(b,(c,actor)->Sql.count(c,"SELECT last_ordinal FROM commit_counter")));
        }
    }

    @Test public void stockAndDraftSummariesBelongToTheirOperatorAndNeverUseIntentTimeAsBusinessDate(){
        try(var store=Store.open(folder.getRoot().toPath().resolve("store"))){
            var manager=store.login("manager.demo","DemoManager26");
            var a=store.login("clerk.a","DemoClerkA26");
            var b=store.login("clerk.b","DemoClerkB26");
            var inventory=new Inventory(store);
            var form=new Inventory.StockForm("82000001","W",2,"Handover");
            String key=Store.key(),target=store.number("OPEN");
            var stock=new StockRegistrations(store);
            store.faults(point->{if("BEFORE_BUSINESS_COMMIT".equals(point))throw new IllegalStateException("Test rollback");});
            assertThrows(RuntimeException.class,()->inventory.opening(manager,key,target,form));
            store.faults(null);
            var pending=stock.choices(manager,StockRegistrations.Kind.OPENING).get(0);
            assertNull(pending.day());
            assertTrue(pending.english().contains("2 packs"));
            var admin=store.login("admin.demo","DemoAdmin26");
            assertTrue(stock.choices(admin,StockRegistrations.Kind.OPENING).isEmpty());
            inventory.opening(manager,key,target,form);
            assertNotNull(stock.choices(manager,StockRegistrations.Kind.OPENING).get(0).day());
            var service=new AfterSale(store);
            var draft=store.number("AS");
            service.readOriginal(a,draft,"SL-DEMO-01",List.of(),Store.key());
            long before=store.read(a,(c,actor)->Sql.count(c,"SELECT last_ordinal FROM commit_counter"));
            var mine=service.drafts(a).get(0);
            assertEquals(draft,mine.id());
            assertEquals("DRAFT",mine.status());
            assertEquals("Voucher read · no saved lines",mine.english());
            assertTrue(service.drafts(b).isEmpty());
            assertThrows(IllegalArgumentException.class,()->service.draft(b,draft));
            assertEquals(before,(long)store.read(a,(c,actor)->Sql.count(c,"SELECT last_ordinal FROM commit_counter")));
            store.logout(a);
            assertThrows(SecurityException.class,()->service.drafts(a));
        }
    }
}
