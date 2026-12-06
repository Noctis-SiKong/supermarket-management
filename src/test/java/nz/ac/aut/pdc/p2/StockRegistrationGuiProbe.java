package nz.ac.aut.pdc.p2;

import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.AbstractButton;
import javax.swing.JComboBox;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;

import static nz.ac.aut.pdc.p2.StockRegistrationLedger.*;

/** Each stage drives the packaged desktop. Only the observer reads internal keys. */
public final class StockRegistrationGuiProbe {
    private final GuiDriver g;
    private final boolean opening;
    private final String prefix;
    private final String actor, position;
    private final StockRegistrationLedger ledger;

    public static void main(String[] args) {
        GuiDriver.launch(args,(g,stage)->new StockRegistrationGuiProbe(g,stage).run(stage.substring(stage.indexOf('-')+1)));
    }

    private StockRegistrationGuiProbe(GuiDriver g, String stage) throws Exception {
        this.g=g;
        opening=stage.startsWith("opening-");
        prefix=opening?"stock.":"loss.";
        actor=stage.endsWith("roles")?"admin.demo":"manager.demo";
        position=stage.endsWith("roles")?"S":"W";
        ledger=new StockRegistrationLedger(g,opening,actor,position,stage.contains("reopen"));
    }

    private void enter(String user) throws Exception {
        g.login(user);
        g.click("nav.inventory");
        g.tab("inventory.tabs",opening?1:3);
        if (opening) g.combo("stock.mode","OPENING");
    }

    private void preview(boolean newEntry) throws Exception {
        if (newEntry) g.click(prefix+"new");
        g.type(prefix+"barcode",CODE);
        g.combo(prefix+"position",position);
        g.type(prefix+"quantity",opening?"3":"2");
        if (opening) {
            g.type("stock.source",SOURCE);
        } else {
            g.type("loss.reason",REASON);
            g.type("loss.disposition",DESTINATION);
        }
        g.click(prefix+"preview");
    }

    private void run(String branch) throws Exception {
        if (branch.startsWith("reopen")) {
            reopen(branch.equals("reopen-unknown"));
            return;
        }
        enter(actor);
        preview(!opening);
        ledger.observe("after preview",0,0);
        switch (branch) {
            case "send" -> doubleClick();
            case "lost", "unknown" -> lost(branch.equals("unknown"));
            case "rollback" -> rollback();
            case "next" -> next();
            case "roles" -> roles();
            case "dispose" -> dispose();
            default -> throw new IllegalArgumentException(branch);
        }
    }

    private void doubleClick() throws Exception {
        var dispatched=new AtomicBoolean();
        var queued=new AtomicBoolean();
        var enters=new AtomicInteger();
        AbstractButton button=g.edt(()->(AbstractButton)g.component(prefix+"confirm"));
        g.ui.store().faults(point->{
            if (point.equals("BEFORE_BUSINESS_COMMIT") && enters.incrementAndGet()==1) {
                // Swing queues user input while the synchronous confirmation handler owns the EDT.
                SwingUtilities.invokeLater(()->{button.doClick(0);dispatched.set(true);});
                queued.set(true);
            }
        });
        try {
            g.click(prefix+"confirm");
            g.edt(()->null); // Process the click queued inside the uncommitted first transaction.
        } finally { g.ui.store().faults(null); }
        g.log("INJECTION second confirmation queued at BEFORE_BUSINESS_COMMIT="+queued+" delivered="+dispatched+" business writes="+enters);
        g.check(queued.get() && dispatched.get() && enters.get()==1,"Second confirmation arrived while original transaction was sending; one business transaction reached commit");
        posted("after queued second click",1);
    }

    private void clickWithFault(String button, String point) throws Exception {
        var hits=new AtomicInteger();
        g.ui.store().faults(observed->{
            if (point.equals(observed)) {
                hits.incrementAndGet();
                throw new IllegalStateException("Injected "+point);
            }
        });
        try { g.click(prefix+button); }
        finally { g.ui.store().faults(null); }
        g.log("FAULT_INJECTED "+point+" hits="+hits+" action="+prefix+button+" visible-status="+g.read("status"));
        g.check(hits.get()>0,"Fault observed at "+point);
    }

    private Posted posted(String label, int sequence) throws Exception {
        var ids=ledger.observe(label,sequence,sequence);
        return ledger.posting(label,ids.get(sequence-1),sequence,true);
    }

    private void lost(boolean unknown) throws Exception {
        clickWithFault("confirm","AFTER_COMMIT");
        g.shot(g.stage+"-feedback-lost");
        Posted first=posted("after first confirmation; feedback lost",1);
        Files.writeString(g.output.resolve("first-posting.json"),Store.JSON.writeValueAsString(first));
        if (unknown) {
            clickWithFault("confirm","STOCK_REGISTRATION_LOOKUP");
            locked();
            clickWithFault("confirm","STOCK_REGISTRATION_LOOKUP");
            g.shot(g.stage+"-lookup-unavailable");
        } else {
            // Retry the original confirmation control, without reading or typing a document number.
            g.click(prefix+"confirm");
        }
        Posted again=posted("after original-page action",1);
        g.check(first.equals(again),"Original-page action preserved original request, line, movement, event and receipt");
        if (!unknown) show(first,"original-page-recovered");
    }

    private void locked() throws Exception {
        var fields=opening?List.of("barcode","quantity","source"):List.of("barcode","quantity","reason","disposition");
        for (String field:fields) {
            String before=g.read(prefix+field);
            boolean editRejected=false;
            try { g.type(prefix+field,"changed while pending"); }
            catch (AssertionError denied) { editRejected=denied.getMessage().startsWith("Field disabled "); }
            g.check(editRejected && before.equals(g.read(prefix+field)),"Pending lookup preserved and protected "+field);
        }
        g.check(g.edt(()->{
            var quantity=(JTextComponent)g.component(prefix+"quantity");
            var selector=(JComboBox<?>)g.component(prefix+"position");
            var next=(AbstractButton)g.component(prefix+"new");
            var preview=(AbstractButton)g.component(prefix+"preview");
            boolean locked=(!quantity.isEnabled() || !quantity.isEditable()) && !selector.isEnabled() && !next.isEnabled() && !preview.isEnabled();
            next.doClick(0); preview.doClick(0);
            return locked;
        }),"Unresolved page blocks editing and starting or previewing another registration");
    }

    private void reopen(boolean unknown) throws Exception {
        // A fresh JVM and the original account. No target, key or saved test file is passed to the desktop.
        enter(actor);
        if (unknown) {
            clickWithFault("lookup","STOCK_REGISTRATION_LOOKUP");
            locked();
            g.shot(g.stage+"-pending");
        }
        g.click(prefix+"lookup");
        Posted observed=posted("new process, independently located through operator's page",1);
        var expected=Store.JSON.readValue(g.output.resolve("first-posting.json").toFile(),Posted.class);
        g.check(expected.equals(observed),"Reopen returned identical original receipt, key, source line, movement and event");
        show(observed,"after-reopen");
    }

    private void show(Posted posting, String label) throws Exception {
        String details=g.read(opening?"stock.previewText":"loss.result");
        String target=g.read(opening?"stock.target":"loss.document");
        String line=g.ui.store().publicNumber(posting.line());
        g.log("VISIBLE "+label+" number="+target+" details="+details.replace('\n',' '));
        g.check(target.equals(g.visibleId(posting.identity().target())) && details.contains(CODE) && details.contains(actor)
                && details.replaceAll("\\s+"," ").contains((position.equals("W")?"Warehouse":"Shelf")+" Units "+(opening?3:2))
                && (details.contains(line) || details.contains(posting.line()))
                && details.contains(opening?SOURCE:REASON) && (opening || details.contains(DESTINATION)),label+" original target, stable line, operator and source visible");
        boolean second=label.equals("new-business");
        int delta=(opening?3:-2)*(second?2:1);
        g.check(details.contains("Warehouse "+(10+(position.equals("W")?delta:0)))
                && details.contains("Shelf "+(5+(position.equals("S")?delta:0))),label+" shows both recorded balances");
        g.shot(g.stage+"-"+label);
    }

    private void rollback() throws Exception {
        clickWithFault("confirm","BEFORE_BUSINESS_COMMIT");
        var i=ledger.observe("after real transaction rollback",0,1).get(0);
        ledger.posting("after rollback",i,0,false);
        g.click(prefix+"lookup");
        g.log("VISIBLE after checked rollback "+g.read("status")+" | "+g.read(prefix+"confirm"));
        g.check(g.read(prefix+"confirm").toLowerCase(java.util.Locale.ROOT).contains("retry"),"Reliable rollback explicitly offers original retry");
        ledger.observe("read-only rollback reconciliation",0,1);
        g.shot(g.stage+"-checked-rollback");
        g.click(prefix+"confirm");
        var p=posted("after operator retried original content",1);
        g.check(p.identity().equals(i),"Retry reused original target and original key");
        show(p,"original-retried");
    }

    private void next() throws Exception {
        g.click(prefix+"confirm");
        var first=posted("first completed registration",1);
        g.click(prefix+"lookup");
        show(first,"first-confirmed");
        preview(true);
        g.click(prefix+"confirm");
        var second=posted("second independently confirmed registration",2);
        var original=ledger.posting("first remains intact after second",first.identity(),1,true);
        g.check(first.equals(original) && !first.identity().target().equals(second.identity().target()) && !first.identity().key().equals(second.identity().key())
                && !first.line().equals(second.line()),"Explicit new entry with identical input received distinct document, request and line");
        show(second,"new-business");
    }

    private void roles() throws Exception {
        g.click("stock.cancel");
        ledger.observe("cancelled preview",0,0);
        g.click("logout");
        g.login("clerk.a");
        g.click("nav.inventory");
        g.tab("inventory.tabs",1);
        g.check(g.edt(()->{
            var mode=(JComboBox<?>)g.component("stock.mode");
            for (int i=0;i<mode.getItemCount();i++) if ("OPENING".equals(mode.getItemAt(i))) return false;
            return true;
        }),"Clerk cannot select opening stock registration");
        ledger.observe("clerk access",0,0);
        g.click("logout");
        enter(actor);
        preview(false);
        g.click("stock.confirm");
        show(posted("admin shelf opening, warehouse unchanged",1),"shelf-opened");
    }

    private void dispose() throws Exception {
        g.click("loss.pending");
        g.click("loss.preview");
        g.click("loss.confirm");
        var id=ledger.observe("new pending loss",1,1).get(0);
        String destination="Delivered to recycling";
        g.type("loss.disposition",destination);
        g.click("loss.dispose");
        ledger.disposition(id,destination);
        g.shot("loss-disposition-completed");
    }
}
