package nz.ac.aut.pdc.p2;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.*;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

/** A live second connection cannot cancel a draft between its admission check and line projection. */
public class VoucherIsolationTest {
    @Rule public TemporaryFolder folder=new TemporaryFolder();
    @Test public void disclosureReturnsOneAuthorizedSnapshotOrRefusesAfterCancellation() throws Exception {
        Path db=folder.getRoot().toPath().resolve("store");
        try(var reader=Store.open(db);var writer=Store.open(db)) {
            var alice=reader.login("clerk.a","DemoClerkA26");var alice2=writer.login("clerk.a","DemoClerkA26");
            var after=new AfterSale(reader);var other=new AfterSale(writer);
            String target="AS-READ-RACE", readKey=Store.key();
            after.readOriginal(alice,target,"SL-DEMO-01",List.of(),readKey);
            var atDraft=new CountDownLatch(1);var finishRead=new CountDownLatch(1);
            reader.faults(point->{if(point.equals("DISCLOSURE_READ")){
                atDraft.countDown();
                try{assertTrue(finishRead.await(12,TimeUnit.SECONDS));}
                catch(InterruptedException e){Thread.currentThread().interrupt();throw new AssertionError(e);}
            }});
            var pool=Executors.newFixedThreadPool(2);
            try {
                var read=pool.submit(()->after.disclose(alice,target,readKey));assertTrue(atDraft.await(10,TimeUnit.SECONDS));
                var dispatch=new CountDownLatch(1);
                var cancel=pool.submit(()->{dispatch.countDown();return other.cancelDraft(alice2,target,1,Store.key());});
                assertTrue(dispatch.await(10,TimeUnit.SECONDS));
                assertThrows(TimeoutException.class,()->cancel.get(150,TimeUnit.MILLISECONDS));
                finishRead.countDown();
                assertEquals(List.of("SL-DEMO-01"),read.get(12,TimeUnit.SECONDS).stream().map(AfterSale.Original::lineId).toList());
                cancel.get(12,TimeUnit.SECONDS);
                assertThrows(IllegalArgumentException.class,()->after.disclose(alice,target,readKey));
                assertEquals(1L,(long)reader.read(alice,(c,a)->Sql.count(c,"SELECT COUNT(*) FROM read_trace WHERE request_key=?",readKey)));
            } finally {finishRead.countDown();pool.shutdownNow();}
        }
    }
}
