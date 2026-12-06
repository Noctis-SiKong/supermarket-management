package nz.ac.aut.pdc.p2;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

/** The session, live round and source version of a correction are checked on a fresh read. */
public class CorrectionAccessTest {
    @Rule public TemporaryFolder folder=new TemporaryFolder();
    private Store store;
    private Receipt receipt;
    private Store.Session manager,first,second;
    private String id,line,slot;
    private Receipt.View original;

    @Before public void assignedReceipt() throws Exception {
        store=Store.open(folder.getRoot().toPath().resolve("store"));
        manager=store.login("manager.demo","DemoManager26");
        first=store.login("clerk.a","DemoClerkA26");
        second=store.login("clerk.a","DemoClerkA26");
        receipt=new Receipt(store);
        id=store.number("RCV");line=store.number("RL");slot=store.number("IMG");
        var alpha=new ReceiptImage("original.png",InventoryWorkflowTest.png(0x703820));
        var form=new Receipt.Form(List.of(new Receipt.Line(line,"82000002",3)),"Original three counted",List.of(Receipt.Slot.selected(slot,1,alpha)));
        receipt.save(manager,Store.key(),id,0,null,form,Map.of(slot,alpha));
        receipt.submit(manager,Store.key(),id,1,null);
        receipt.returnForCorrection(manager,Store.key(),id,2,"Verify the delivery note","clerk.a");
        original=receipt.open(first,id);
    }
    @After public void shutdown(){if(store!=null)store.close();}

    private Receipt.CorrectionState state(Store.Session session,Receipt.View basis) {
        return receipt.checkCorrection(session,basis.id(),basis.round(),basis.version());
    }
    private long ordinal(){return store.read(manager,(c,a)->Sql.count(c,"SELECT last_ordinal FROM commit_counter"));}
    private Receipt.Form count(int n,String text){
        return new Receipt.Form(List.of(new Receipt.Line(line,"82000002",n)),text,original.form().images());
    }

    @Test public void anotherSaveInTheSameRoundInvalidatesBothOldWriteCommands(){
        assertEquals(Receipt.CorrectionState.CURRENT,state(first,original));
        receipt.save(second,Store.key(),id,3,original.round(),count(4,"Four in the second count"),Map.of());
        var latest=receipt.open(second,id);
        assertEquals(original.round(),latest.round());assertEquals(4,latest.version());
        long afterSecond=ordinal();
        assertEquals(Receipt.CorrectionState.UPDATED,state(first,original));
        assertThrows(IllegalArgumentException.class,()->receipt.save(first,Store.key(),id,3,original.round(),count(2,"Old editor"),Map.of()));
        assertThrows(IllegalArgumentException.class,()->receipt.submit(first,Store.key(),id,3,original.round()));
        assertEquals(latest,receipt.open(first,id));assertEquals(Receipt.CorrectionState.CURRENT,state(first,latest));
        assertEquals(afterSecond,ordinal());
    }

    @Test public void assigningTheSameNumberBackToTheSameClerkDoesNotReviveAnOldRound() {
        receipt.submit(second,Store.key(),id,3,original.round());
        assertEquals(Receipt.CorrectionState.ENDED,state(first,original));
        assertThrows(SecurityException.class,()->receipt.open(first,id));
        assertThrows(SecurityException.class,()->receipt.readImage(first,id,original.version(),1));
        var pending=receipt.open(manager,id);
        receipt.returnForCorrection(manager,Store.key(),id,pending.version(),"Check again","clerk.a");
        var next=receipt.open(first,id);
        assertNotEquals(original.round(),next.round());
        long beforeReads=ordinal();
        assertEquals(Receipt.CorrectionState.ENDED,state(first,original));
        assertEquals(Receipt.CorrectionState.CURRENT,state(first,next));
        assertThrows(SecurityException.class,()->receipt.save(first,Store.key(),id,next.version(),original.round(),count(2,"Old round"),Map.of()));
        assertThrows(SecurityException.class,()->receipt.submit(first,Store.key(),id,next.version(),original.round()));
        assertThrows(IllegalArgumentException.class,()->receipt.readImage(first,id,original.version(),1));
        assertArrayEquals(receipt.readImage(manager,id,next.version(),1),receipt.readImage(first,id,next.version(),1));
        assertEquals(beforeReads,ordinal());
    }

    @Test public void failedVerificationDoesNotDecideTheOutcomeAndLoggedOutTokenCannotVerify() {
        long before=ordinal();
        var hit=new AtomicInteger();
        store.faults(point->{
            if(point.equals("RECEIPT_CORRECTION_RECHECK")){
                hit.incrementAndGet();throw new IllegalStateException("Unavailable read");
            }
        });
        try {assertThrows(IllegalStateException.class,()->state(first,original));}
        finally {store.faults(null);}
        assertEquals(1,hit.get());
        assertEquals(Receipt.CorrectionState.CURRENT,state(first,original));
        store.logout(first);
        assertThrows(SecurityException.class,()->state(first,original));
        assertEquals(Receipt.CorrectionState.CURRENT,state(second,original));
        assertEquals(before,ordinal());
    }
}
