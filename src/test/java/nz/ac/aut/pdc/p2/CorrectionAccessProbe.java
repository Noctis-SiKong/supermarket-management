package nz.ac.aut.pdc.p2;

import java.awt.Color;
import java.awt.Component;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.AbstractButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.text.JTextComponent;

/** Access changes on an already edited receiving form, including two independently signed-in desk windows. */
public final class CorrectionAccessProbe {
    private static final String RESUBMITTED_NOTE="第二窗口复点后三件，同号重提";
    private static final String OTHER_NOTE="另一窗口复核，暂存四件";
    private final GuiDriver g;
    private final CorrectionEditFixture f;
    private final String originalNote;
    private byte[] secondTicket;

    private CorrectionAccessProbe(GuiDriver driver,boolean twoImages) throws Exception {
        g=driver;
        f=CorrectionEditFixture.create(g,twoImages);
        originalNote=f.page().view.form().note();
        f.edit();
    }
    public static void main(String[] args) {
        GuiDriver.launch(args,(g,stage)->{
            var probe=new CorrectionAccessProbe(g,stage.equals("correction-viewer-revoked"));
            switch(stage){
                case "correction-unverified-logout" -> probe.logout("refresh");
                case "correction-current-unverified-logout" -> probe.logout("current");
                case "correction-viewer-revoked" -> probe.viewer();
                default -> probe.query(stage);
            }
        });
    }

    private void query(String stage) throws Exception {
        String[] parts=stage.split("-");
        String entry=parts[1];
        boolean unavailable=parts[2].equals("unverified");
        String result=unavailable?(parts.length==4?parts[3]:"same"):parts[2];
        if(unavailable){
            g.type("receipt.quantity","12"); // Typed but never applied to the two-unit line.
            temporarilyUnavailable(entry);
        }
        if(result.equals("revoked"))secondWindow(true);
        else if(result.equals("version"))secondWindow(false);
        else if(!result.equals("same"))throw new IllegalArgumentException(stage);
        var baseline=f.ledger("Immediately before original-window query; second-window change, if any, has committed");
        if(unavailable)g.click("receipt.recheck");
        else lookup(entry);
        if(result.equals("same")){
            f.showForm(2,CorrectionEditFixture.NOTE,f.beta,true);
            g.check(g.read("receipt.quantity").equals("12"),"Recheck restored the typed 12 separately from the two applied units");
            f.verifyOriginal(f.beta);
            g.check(action("receipt.save")&&action("receipt.submit"),"Recheck restored the original editor within the same login");
            g.shot("verified-original-editor");
        }else{
            String message=g.read("status");
            g.check(message.contains(result.equals("revoked")?"不能继续补正":"已更新"),"Fresh check explained the result: "+message);
            restrictions(false);
            g.shot(result+"-previous-editor-withdrawn");
        }
        g.check(baseline.equals(f.ledger("After readback in original window")),"The original window produced no ledger or version delta");
        if(result.equals("revoked"))reassignment();
        else if(result.equals("version")){
            f.open(f.id);
            f.showForm(4,OTHER_NOTE,secondTicket,false);
            f.verifyOriginal(secondTicket);
            g.check(f.page().view.version()==4&&f.page().view.round().equals(f.round),
                    "Explicit reopen loaded the second window’s version 4 in the same round");
            g.check(baseline.equals(f.ledger("After reopening current authorized form")),"Reopening did not apply the old input");
        }
    }

    private void lookup(String entry) throws Exception {
        switch(entry){
            case "refresh" -> g.click("receipt.refresh");
            case "open" -> f.open(CorrectionEditFixture.MISSING);
            case "current" -> {
                g.check(g.visibleId(f.id).equals(g.read("receipt.id")),"The open button targets the already displayed receipt "+f.id);
                g.click("receipt.open");
            }
            default -> throw new IllegalArgumentException(entry);
        }
    }
    private void temporarilyUnavailable(String entry) throws Exception {
        var before=f.ledger("Before injected original-form verification failure");
        var hit=new AtomicInteger();
        g.ui.store().faults(point->{
            if(point.equals("RECEIPT_CORRECTION_RECHECK")){
                hit.incrementAndGet();
                throw new IllegalStateException("Original receipt verification temporarily unavailable");
            }
        });
        try{
            lookup(entry);
            g.check(hit.get()==1,"FAULT_INJECTED RECEIPT_CORRECTION_RECHECK hits=1 on original receipt "+f.id);
            g.check(g.read("status").contains("暂时无法核对"),"The user is told that the correction cannot currently be verified");
            restrictions(true);
            g.shot("unverified-read-again");
            g.click("receipt.recheck");
            g.check(hit.get()==2&&action("receipt.recheck"),"A repeated failed query remains available and does not restore sensitive input");
            restrictions(true);
        }finally{g.ui.store().faults(null);}
        g.check(before.equals(f.ledger("After two unavailable checks")),"Two failed reads wrote no receipt, event, image, stock or money");
    }
    private boolean action(String name) throws Exception {
        return g.edt(()->{Component c=GuiDriver.find(g.ui,name);return c!=null&&c.isEnabled();});
    }
    private void restrictions(boolean isolated) throws Exception {
        boolean hidden=g.edt(()->{
            Component lines=GuiDriver.find(g.ui,"receipt.lines");
            Component note=GuiDriver.find(g.ui,"receipt.note");
            Component picture=GuiDriver.find(g.ui,"receipt.image");
            Component picker=GuiDriver.find(g.ui,"receipt.images");
            Component manifest=GuiDriver.find(g.ui,"receipt.manifest");
            return (!(lines instanceof JTable table)||table.getRowCount()==0)
                    &&(!(note instanceof JTextComponent text)||text.getText().isBlank())
                    &&(!(picture instanceof JLabel image)||image.getIcon()==null)
                    &&(!(picker instanceof JComboBox<?> combo)||combo.getItemCount()==0)
                    &&(!(manifest instanceof JLabel label)||label.getText().isBlank());
        });
        g.check(hidden,"Restricted lines, explanation, image pixels, slot list and manifest have been withdrawn");
        for(String name:new String[]{"receipt.viewImage","receipt.save","receipt.submit","receipt.resume"})
            g.check(!action(name),"Unavailable action: "+name);
        g.check(action("receipt.recheck")==isolated,isolated?"Verification can be retried":"No recovery action can reapply the previous edits");
        if(!isolated){
            var page=f.page();
            g.check(g.edt(()->page.newBytes.isEmpty()&&page.slots.isEmpty()),"The old form retains no usable image slot or replacement bytes");
        }
    }

    /** Both frames use the same embedded store but independently authenticate and own distinct form models. */
    private void secondWindow(boolean submit) throws Exception {
        Desktop first=g.ui;
        Desktop second=g.edt(()->{var frame=new Desktop(first.store());
            // The second station must remain operable while the first has its modal original-image viewer open.
            frame.setModalExclusionType(java.awt.Dialog.ModalExclusionType.APPLICATION_EXCLUDE);
            frame.setVisible(true);return frame;});
        try{
            g.ui=second;
            g.login("clerk.a");
            var session=second.session();
            g.check(!session.equals(first.session()),"Second visible desk signs in as the same clerk with its own session");
            g.click("language.zh");g.click("nav.inventory");g.tab("inventory.tabs",0);
            g.type("receipt.id",f.id);g.click("receipt.open");
            if(submit){
                g.type("receipt.note",RESUBMITTED_NOTE);
                g.click("receipt.submit");
                g.check(g.read("status").contains("提交"),"Window two resubmitted the original three units with its own explanation on "+f.id);
            }else{
                Path replacement=f.ticket("delta","丁",4,new Color(95,71,155));
                secondTicket=Files.readAllBytes(replacement);
                f.edit(4,OTHER_NOTE,replacement);g.click("receipt.save");
                g.check(g.read("receipt.note").equals(OTHER_NOTE)&&f.page().view.version()==4,
                        "Window two explicitly saved version 4 with four units, its explanation and ticket D "+ReceiptImage.hash(secondTicket));
            }
            g.shot(submit?"second-window-resubmitted":"second-window-saved");
        }finally{
            g.ui=first;
            g.edt(()->{second.store().logout(second.session());second.dispose();return null;});
        }
    }

    private void reassignment() throws Exception {
        var store=g.ui.store();var service=new Receipt(store);
        var before=f.ledger("After original round closed");
        var desk=f.page();
        g.check(g.edt(()->{
            if(!desk.choosing||!desk.docs.isEnabled()||!desk.target.getText().isEmpty()
                    ||!"NEEDS_CORRECTION".equals(desk.queue.getSelectedItem()))return false;
            for(int i=0;i<desk.docs.getItemCount();i++)if(f.id.equals(desk.docs.getItemAt(i)))return false;
            return true;
        }),"The first verification returned to My corrections and withdrew the closed receipt from the visible choices");
        g.type("receipt.id",f.id);g.click("receipt.open");
        restrictions(false);
        var options=service.choices(g.ui.session(),"NEEDS_CORRECTION");
        g.check(options.stream().noneMatch(row->row.id().equals(f.id)),"The original number is inaccessible by queue or exact open after resubmission");
        g.check(before.equals(f.ledger("After denied exact open")),"Denied direct opening left both ledgers unchanged");
        var manager=store.login("manager.demo","DemoManager26");
        try{
            var pending=service.open(manager,f.id);
            service.returnForCorrection(manager,Store.key(),f.id,pending.version(),"Please check again","clerk.a");
        }finally{store.logout(manager);}
        var reopenedBaseline=f.ledger("After manager assigned a new round to A");
        f.open(f.id);f.showForm(3,RESUBMITTED_NOTE,f.alpha,false);
        var current=f.page().view;
        g.check(current.version()==6&&!f.round.equals(current.round())&&!CorrectionEditFixture.NOTE.equals(current.form().note()),
                "Explicit open authorized only new round "+current.round()+" at version "+current.version());
        g.check(reopenedBaseline.equals(f.ledger("After opening new round")),"Reading the new round preserved its original submission and events");
    }
    private void logout(String entry) throws Exception {
        temporarilyUnavailable(entry);
        var before=f.ledger("Before sign-out");
        var old=g.ui.session();
        g.click("logout");g.login("clerk.a");
        g.click("nav.inventory");g.tab("inventory.tabs",0);
        g.check(!old.equals(g.ui.session())&&!action("receipt.recheck"),"Signing back in creates a new session with no quarantined edits");
        f.open(f.id);f.showForm(3,originalNote,f.alpha,false);
        g.check(!g.read("receipt.note").equals(CorrectionEditFixture.NOTE),"Signed-in clerk sees the saved explanation; the earlier unsaved text is gone");
        g.check(before.equals(f.ledger("After fresh login and explicit open")),"Sign-out and open preserved the original database state");
        g.shot("new-login-original-only");
    }
    private void viewer() throws Exception {
        var before=f.ledger("Before opening the current receipt and entering its viewer");
        lookup("current");
        f.showForm(2,CorrectionEditFixture.NOTE,f.beta,true);
        g.check(before.equals(f.ledger("After opening current receipt with two image slots")),
                "Opening the current receipt retained local beta in its original slot without saving it");
        // Start on saved slot 2. Paging backward would otherwise reveal slot 1 directly from the local replacement buffer.
        g.edt(()->{((JComboBox<?>)g.component("receipt.images")).setSelectedIndex(1);return null;});
        JDialog dialog=g.openReceiptOriginal();
        try{
            g.check(g.edt(()->((JLabel)GuiDriver.find(dialog,"receipt.originalPage")).getText().equals("2 / 2")),
                    "Original viewer is open on saved slot two while unsaved beta is waiting in slot one");
            secondWindow(true);
            var denied=f.ledger("Other desk resubmitted before viewer attempted to display unsaved beta");
            g.edt(()->{((AbstractButton)GuiDriver.find(dialog,"receipt.original.previous")).doClick(0);return null;});
            g.edt(()->null);
            g.check(!g.edt(dialog::isShowing),"Viewer closed on reauthorization before it could turn to the locally buffered replacement");
            restrictions(false);
            g.check(denied.equals(f.ledger("After stale viewer attempted to page")),"Paging changed no stock, payments, images, receipts or sequence");
            g.shot("viewer-closed-on-withdrawal");
        }finally{g.edt(()->{dialog.dispose();return null;});}
    }
}
