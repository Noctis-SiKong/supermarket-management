package nz.ac.aut.pdc.p2;

import java.nio.file.Path;
import java.sql.Connection;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class DocumentNumberTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();

    @Test public void concurrentIssuersOnEitherSideOfNewYearKeepDistinctTypedReferences() throws Exception{
        Path path=temp.getRoot().toPath().resolve("store");
        var gate=new CountDownLatch(1);
        var workers=Executors.newFixedThreadPool(2);
        try(var first=Store.open(path);var second=Store.open(path)){
            for(var date:List.of(LocalDate.of(2026,12,31),LocalDate.of(2027,1,1))){
                var a=workers.submit(()->{gate.await();return issue(first,date);});
                var b=workers.submit(()->{gate.await();return issue(second,date);});
                gate.countDown();var all=new HashSet<>(a.get());
                assertEquals(4,all.size());all.addAll(b.get());assertEquals(8,all.size());
                for(String id:all){
                    String day=date.format(DateTimeFormatter.BASIC_ISO_DATE);
                    assertTrue(id,id.matches("RCV-"+day+"-[0-9]{4,}"));
                    assertEquals(id,first.publicNumber(id,true));
                    assertEquals(id,second.publicNumber(id,false));
                    String suffix=id.substring(id.indexOf('-'));
                    assertEquals(id,first.internalNumber("收货"+suffix));
                    assertEquals(id,second.internalNumber("Receiving"+suffix));
                }
            }
        }finally{workers.shutdownNow();}
    }
    private List<String> issue(Store store,LocalDate day){
        return store.transaction(Connection.TRANSACTION_READ_COMMITTED,c->{
            var ids=new java.util.ArrayList<String>();
            for(int i=0;i<4;i++)ids.add(DocumentNumbers.allocate(c,"RCV",day));
            return ids;
        });
    }

    @Test public void historicRegistrationDateAndPrintedVouchersResolveWithoutCreatingAnotherReceipt() throws Exception{
        Path path=temp.getRoot().toPath().resolve("store");
        String oldSale=Store.id("SALE"),oldLine=Store.id("SL"),key=Store.key(),printed,oldEnglish,oldChinese,oldAlias;
        List<Sales.Item> items=List.of(new Sales.Item(oldLine,"82000001",1));String snapshot;
        try(var store=Store.open(path)){
            var a=store.login("clerk.a","DemoClerkA26");var sales=new Sales(store);
            var quote=sales.quote(a,items);snapshot=sales.confirm(a,oldSale,items,quote,true,key);
            assertEquals(snapshot,sales.confirm(a,oldSale,items,quote,true,key));
            printed=store.publicNumber(oldSale);
            assertTrue(printed,printed.matches("SALE-[0-9]{8}-[0-9]{4,}"));
            assertEquals(printed,store.publicNumber(oldSale,true));
            assertEquals(printed,store.publicNumber(oldSale,false));
            String suffix=printed.substring(printed.indexOf('-'));
            oldChinese="销售"+suffix;oldEnglish="Sale"+suffix;
            oldAlias=store.originalNumber(oldSale);
            assertTrue(oldAlias,oldAlias.matches("SALE-[0-9]{6,}"));
            assertEquals(oldSale,store.internalNumber(oldChinese));assertEquals(oldSale,store.internalNumber(oldEnglish));
            assertEquals(oldSale,store.internalNumber(printed));
            assertEquals(oldSale,store.internalNumber(oldAlias));assertEquals(oldLine,store.internalNumber(store.originalNumber(oldLine)));
            var history=new History(store);var b=store.login("clerk.b","DemoClerkB26");
            assertTrue(history.list(b,oldChinese).isEmpty());assertThrows(SecurityException.class,()->history.detail(b,printed));
            assertEquals(history.detail(a,oldChinese),history.detail(a,oldAlias));
            assertEquals(1,history.detail(a,oldEnglish).money().size());
            var manager=store.login("manager.demo","DemoManager26");
            var seed=new Receipt(store).open(manager,"RCV-DEMO-01");
            assertTrue(store.publicNumber(seed.id(),true).startsWith("RCV-"+seed.registrationDay().format(DateTimeFormatter.BASIC_ISO_DATE)+"-"));
        }
        try(var store=Store.open(path)){
            var a=store.login("clerk.a","DemoClerkA26");
            assertEquals(printed,store.publicNumber(oldSale));assertEquals(printed,store.publicNumber(oldSale,true));
            assertEquals(oldSale,store.internalNumber(oldChinese));assertEquals(oldSale,store.internalNumber(oldEnglish));
            assertEquals(oldSale,store.internalNumber(oldAlias));assertEquals("SL-DEMO-01",store.internalNumber("SL-DEMO-01"));
            assertEquals("POSTED",new Finance(store).reconcile(a,"SALE_CONFIRM",store.internalNumber(printed),key).state());
            store.read(a,(c,actor)->{
                assertEquals(snapshot,Sql.one(c,"SELECT receipt_snapshot FROM op_result WHERE request_key=?",key).get("RECEIPT_SNAPSHOT"));
                assertEquals(4,Sql.count(c,"SELECT last_ordinal FROM commit_counter"));return null;
            });
        }
    }
}
