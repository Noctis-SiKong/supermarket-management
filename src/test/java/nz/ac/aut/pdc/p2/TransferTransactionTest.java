package nz.ac.aut.pdc.p2;

import java.sql.Connection;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class TransferTransactionTest {
    @Rule public TemporaryFolder folder=new TemporaryFolder();
    private Store store;
    private Store.Session clerk;
    private Inventory inventory;
    private final String barcode="82000001";
    private long ordinal(){return store.read(clerk,(c,a)->Sql.count(c,"SELECT last_ordinal FROM commit_counter"));}
    @Before public void open(){
        store=Store.open(folder.getRoot().toPath().resolve("store"));
        clerk=store.login("clerk.a","DemoClerkA26");inventory=new Inventory(store);
    }
    @After public void close(){if(store!=null)store.close();}
    @Test public void aFailureOnTheLastLineRollsBackAllLegsAndOnlyTheOriginalKeyCanRetry(){
        var form=new Transfers.Form(List.of(new Transfers.Line("L-ONE",barcode,1),new Transfers.Line("L-TWO",barcode,2)));
        long before=ordinal();
        assertEquals(7,inventory.previewTransfer(clerk,form).get(0).warehouseAfter());
        var key=Store.key();
        String target=store.number("TR");
        var hits=new AtomicInteger();
        store.faults(point->{if(point.equals("TRANSFER_BEFORE_SHELF")&&hits.incrementAndGet()==2)throw new IllegalStateException("interrupted");});
        assertThrows(IllegalStateException.class,()->inventory.confirmTransfer(clerk,key,target,form));
        store.faults(null);
        assertEquals(2,hits.get());assertEquals(before,ordinal());
        var check=new Transfers(store).lookup(clerk,target,null);
        assertEquals(Transfers.State.ROLLED_BACK,check.state());assertEquals(form,check.operation().form());
        assertThrows(IllegalStateException.class,()->inventory.confirmTransfer(clerk,Store.key(),target,form));
        assertThrows(IllegalArgumentException.class,()->inventory.confirmTransfer(clerk,key,target,new Transfers.Form(List.of(form.lines().get(0)))));
        var other=store.login("clerk.b","DemoClerkB26");
        assertThrows(SecurityException.class,()->new Transfers(store).lookup(other,target,null));
        String receipt=inventory.confirmTransfer(clerk,key,target,form);
        assertEquals(receipt,inventory.confirmTransfer(clerk,key,target,form));
        assertEquals(before+1,ordinal());
        assertEquals(4,(long)store.read(clerk,(c,a)->Sql.count(c,"SELECT COUNT(*) FROM stock_entry WHERE commit_ordinal=?",before+1)));
    }
    @Test public void missingOriginalLegPreventsReconciliationAndReplay(){
        String key=Store.key(),target=store.number("TR");
        var form=new Inventory.StockForm(barcode,"W",1);
        String receipt=inventory.confirmTransfer(clerk,key,target,form);
        long before=ordinal();
        assertEquals(receipt,inventory.confirmTransfer(clerk,key,target,form));
        assertEquals(Transfers.State.POSTED,new Transfers(store).lookup(clerk,target,null).state());
        // Model a corrupted local record on this isolated store without touching the request or receipt.
        store.transaction(Connection.TRANSACTION_SERIALIZABLE,c->Sql.update(c,
                "DELETE FROM stock_entry WHERE commit_ordinal=? AND position='S'",before));
        assertEquals(Transfers.State.UNKNOWN,new Transfers(store).lookup(clerk,target,null).state());
        assertThrows(IllegalStateException.class,()->inventory.confirmTransfer(clerk,key,target,form));
        assertEquals(before,ordinal());
    }
}
