package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.*;

/** Operates the returned receipt through the desktop queries and compares the form with its Derby commit points. */
public final class CorrectionEditProbe {
    private final GuiDriver g;
    private final CorrectionEditFixture f;
    private CorrectionEditProbe(GuiDriver g)throws Exception{
        this.g=g;f=g.stage.endsWith("-reopen")?CorrectionEditFixture.reopen(g):CorrectionEditFixture.create(g,false);
    }
    public static void main(String[] args){
        GuiDriver.launch(args,(g,stage)->new CorrectionEditProbe(g).run(stage));
    }
    private void run(String stage)throws Exception {
        if(stage.endsWith("-reopen")){
            var saved=f.ledger("reopened saved correction");
            checkSaved(saved,4,"NEEDS_CORRECTION",2,CorrectionEditFixture.NOTE,f.beta);
            reviewSavedAndApprove(saved);return;
        }
        boolean current=stage.startsWith("correction-current-");
        if(stage.equals("correction-typed")||stage.equals("correction-current-typed")){typedQuantity(current);return;}
        String other=stage.equals("correction-foreign")?f.foreign():null;
        f.edit();
        if(stage.endsWith("-cancel-returned")||stage.endsWith("-cancel-saved")){
            cancel(stage.endsWith("-saved"),current);return;
        }
        f.showForm(2,CorrectionEditFixture.NOTE,f.beta,true);
        shot("before-query-unsaved-B");
        var before=f.ledger("before query");
        checkSaved(before,3,"NEEDS_CORRECTION",3,CorrectionEditFixture.ORIGINAL_NOTE,f.alpha);
        if(stage.equals("correction-refresh")){
            for(int i=1;i<=2;i++){
                g.click("receipt.refresh");unchanged(before,"after refresh "+i);logVisible();
                f.showForm(2,CorrectionEditFixture.NOTE,f.beta,true);
            }
        }else if(stage.equals("correction-current-direct")||stage.equals("correction-current-after-refresh")){
            if(stage.equals("correction-current-after-refresh")){
                g.click("receipt.refresh");
                unchanged(before,"after refresh before opening current number");
                f.showForm(2,CorrectionEditFixture.NOTE,f.beta,true);
                logVisible();
                shot("after-refresh-before-open");
            }
            for(int i=1;i<=2;i++){
                openCurrent();
                unchanged(before,"after opening current number "+i);
                logVisible();shot("after-open-current-"+i);
                f.showForm(2,CorrectionEditFixture.NOTE,f.beta,true);
                g.check(g.edt(()->f.page().view.version()==before.version()&&f.round.equals(f.page().view.round())
                        &&g.ui.actor().id().equals("clerk.a")),"Current account, original round and version still match");
                f.verifyOriginal(f.beta);
            }
        }else if(stage.equals("correction-missing")||stage.equals("correction-foreign")){
            var foreignBefore=other==null?null:CorrectionEditLedger.read(g.db,other,"82000001");
            for(boolean zh:List.of(true,false)){
                if(g.ui.isChinese()!=zh)g.click(zh?"language.zh":"language.en");
                String missing=failedOpen(CorrectionEditFixture.MISSING,zh);
                if(other!=null){
                    String forbidden=failedOpen(other,zh);
                    g.check(missing.equals(forbidden),"A missing number and another clerk's document have the same "+(zh?"Chinese":"English")+" outcome");
                    g.check(CorrectionEditLedger.read(g.db,other,"82000001").equals(foreignBefore),"The other receipt and all global accounts are unchanged");
                    boolean absent=g.edt(()->{
                        var picker=f.page().docs;picker.showPopup();
                        try{for(int i=0;i<picker.getItemCount();i++)if(other.equals(picker.getItemAt(i)))return false;return true;}
                        finally{picker.hidePopup();}
                    });
                    g.check(absent,"Clerk B's receipt is absent from A's actual refreshed chooser");
                }
                unchanged(before,"after denied open "+(zh?"Chinese":"English"));
            }
            g.click("language.zh");
        }else throw new IllegalArgumentException("Unknown stage "+stage);

        f.showForm(2,CorrectionEditFixture.NOTE,f.beta,true);f.verifyOriginal(f.beta);
        shot("after-query-unsaved-B");
        reviewerSeesAlpha();
        unchanged(before,"after viewing unsaved B and reviewer checking A");
        var saved=saveCorrection(before,other);
        if(current){
            f.recordCheckpoint(saved);
            g.log("Saved original "+f.id+"; this process now closes. The reopen stage uses the same store.");
        }else{
            f.open(f.id);
            reviewSavedAndApprove(saved);
        }
    }
    private void openCurrent()throws Exception{
        g.check(g.read("receipt.id").equals(g.visibleId(f.id)),"Original number still in the field: "+f.id);
        g.log("Click Open receipt with this unchanged number");
        g.click("receipt.open");
    }
    private String failedOpen(String target,boolean zh)throws Exception {
        if(target.equals(CorrectionEditFixture.MISSING)){
            try(var c=java.sql.DriverManager.getConnection("jdbc:derby:"+g.db)){
                g.check(Sql.count(c,"SELECT COUNT(*) FROM document WHERE document_id=?",target)==0,"Exact failed target is absent "+target);
            }
        }
        f.open(target);String feedback=g.read("status");logVisible();
        g.check(feedback.contains(g.visibleId(f.id))&&!feedback.contains(target)&&g.read("receipt.id").equals(g.visibleId(f.id))
                        &&(zh?feedback.contains("仍"):feedback.toLowerCase(java.util.Locale.ROOT).contains("still")),
                (zh?"Chinese":"English")+" feedback identifies the active receipt: "+feedback);
        f.showForm(2,CorrectionEditFixture.NOTE,f.beta,true);
        return feedback;
    }
    private void typedQuantity(boolean current)throws Exception{
        f.edit();g.type("receipt.quantity","0017");
        var before=f.ledger("before querying with unapplied quantity");
        checkSaved(before,3,"NEEDS_CORRECTION",3,CorrectionEditFixture.ORIGINAL_NOTE,f.alpha);
        for(int i=1;i<=2;i++){
            if(current)openCurrent();else g.click("receipt.refresh");
            f.showForm(2,CorrectionEditFixture.NOTE,f.beta,true);
            g.check(g.read("receipt.quantity").equals("0017"),"Unapplied text 0017 unchanged, selected line still 2");
            unchanged(before,"after query "+i+" with unapplied quantity");
        }
        if(current){logVisible();f.verifyOriginal(f.beta);}
        shot("after-query-unapplied-text");g.click("receipt.edit");
        f.showForm(17,CorrectionEditFixture.NOTE,f.beta,true);
        unchanged(before,"after explicitly applying quantity to the form only");
    }
    private void reviewerSeesAlpha()throws Exception{
        Store.Session manager=g.ui.store().login("manager.demo","DemoManager26");
        try{
            Receipt.View review=f.service.open(manager,f.id);
            g.check(review.form().lines().equals(List.of(new Receipt.Line(f.line,CorrectionEditFixture.CODE,3)))&&review.formVersion()==2
                    &&review.form().note().equals(CorrectionEditFixture.ORIGINAL_NOTE)
                    &&Arrays.equals(f.service.readImage(manager,f.id,review.formVersion(),1),f.alpha),
                    "Reviewer's independent session has only the submitted 3 / A on original line, form version "+review.formVersion());
        } finally{g.ui.store().logout(manager);}
    }
    private CorrectionEditLedger saveCorrection(CorrectionEditLedger before,String other)throws Exception{
        var foreign=other==null?null:CorrectionEditLedger.read(g.db,other,"82000001");
        g.click("receipt.save");
        var saved=f.ledger("after one explicit save");
        checkSaved(saved,4,"NEEDS_CORRECTION",2,CorrectionEditFixture.NOTE,f.beta);
        step(before,saved,"SAVE_CORRECTION",1,0);
        g.check(saved.blobs().size()==2&&saved.form().images().get(0).version()==2
                &&saved.lines().equals(before.lines()),"B became slot version 2; submitted DOC_LINE still contains 3 until resubmission");
        if(other!=null){
            var current=CorrectionEditLedger.read(g.db,other,"82000001");
            g.check(current.version()==foreign.version()&&current.form().equals(foreign.form())&&current.requests().equals(foreign.requests())
                    &&current.events().equals(foreign.events())&&current.blobs().equals(foreign.blobs())&&current.slots().equals(foreign.slots()),
                    "A's explicit save did not change B's document, events, requests or image versions");
        }
        return saved;
    }
    private void reviewSavedAndApprove(CorrectionEditLedger saved)throws Exception{
        f.showForm(2,CorrectionEditFixture.NOTE,f.beta,false);f.verifyOriginal(f.beta);
        shot("reopened-saved-B");unchanged(saved,"after reopening saved B");
        reviewerSeesAlpha();g.click("receipt.submit");
        var submitted=f.ledger("after same-number resubmission");
        checkSaved(submitted,5,"PENDING_REVIEW",2,CorrectionEditFixture.NOTE,f.beta);
        step(saved,submitted,"RESUBMIT",0,0);
        g.check(submitted.w()==5&&submitted.s()==0&&submitted.lines().size()==1&&((Number)submitted.lines().get(0).get("QUANTITY")).intValue()==2,
                "Resubmission updated the original line to 2, warehouse/shelf still 5/0");
        g.click("logout");g.login("manager.demo");g.click("nav.inventory");f.open(f.id);
        f.showForm(2,CorrectionEditFixture.NOTE,f.beta,false);
        g.type("receipt.reviewOpinion","按送审票据核实");g.click("receipt.approve");
        var approved=f.ledger("after approval");
        checkSaved(approved,6,"APPROVED",2,CorrectionEditFixture.NOTE,f.beta);
        step(submitted,approved,"APPROVE",0,1);
        Map<String,Object> movement=approved.movements().get(0);
        g.check(approved.w()==7&&approved.s()==0&&approved.movements().size()==1&&"W".equals(movement.get("POSITION"))
                &&(int)movement.get("QUANTITY_DELTA")==2&&f.line.equals(movement.get("SOURCE_LINE_ID")),"One W +2 on original line; warehouse/shelf 7/0");
        var original=approved.requests().stream().filter(v->v.get("KIND").equals("RECEIPT_APPROVE")).findFirst().orElseThrow();
        String key=original.get("REQUEST_KEY").toString();
        g.click("receipt.lookup");
        String replay=f.service.approve(g.ui.session(),key,f.id,5,"按送审票据核实");
        g.check(replay.equals(original.get("RECEIPT_SNAPSHOT")),"Original approval replayed with same key "+key+" and receipt "+replay);
        g.check(Arrays.equals(f.service.readImage(g.ui.session(),f.id,2,1),f.alpha),
                "Manager can still read A from original submitted version 2, slot 1: "+ReceiptImage.hash(f.alpha));
        unchanged(approved,"after original approval replay");
    }
    private void step(CorrectionEditLedger prior,CorrectionEditLedger next,String action,int newImages,int movements)throws Exception{
        long n=next.total("D2");
        var last=next.events().get(next.events().size()-1);
        String kind=action.equals("SAVE_CORRECTION")?"RECEIPT_SAVE":"RECEIPT_"+action;
        var requests=next.requests().stream().filter(v->v.get("KIND").equals(kind)&&v.get("COMMIT_ORDINAL").equals(n)).toList();
        g.check(n==prior.total("D2")+1&&next.version()==prior.version()+1&&next.total("RECEIPTS")==prior.total("RECEIPTS")+1
                &&next.total("EVENTS")==prior.total("EVENTS")+1&&next.total("INTENTS")==prior.total("INTENTS")+1
                &&next.total("ATTACHMENTS")==prior.total("ATTACHMENTS")+newImages&&next.total("SLOTS")==prior.total("SLOTS")+1
                &&next.total("MOVEMENTS")==prior.total("MOVEMENTS")+movements&&next.total("PAYMENTS")==prior.total("PAYMENTS")
                &&next.totals().get("MONEY").equals(prior.totals().get("MONEY"))&&last.get("ACTION").equals(action)&&requests.size()==1,
                action+" at D2 "+n+" with one original event/receipt; stock rows +"+movements+", BLOBs +"+newImages+", payments +0");
    }
    private void checkSaved(CorrectionEditLedger data,int version,String state,int units,String explanation,byte[] bytes)throws Exception{
        var ref=data.form().images().get(0);String digest=ReceiptImage.hash(bytes);
        g.check(data.version()==version&&data.status().equals(state)
                &&data.form().lines().equals(List.of(new Receipt.Line(f.line,CorrectionEditFixture.CODE,units)))&&data.form().note().equals(explanation)
                &&(state.equals("NEEDS_CORRECTION")?f.round.equals(data.round()):data.round()==null)
                &&f.slot.equals(ref.id())&&digest.equals(ref.digest())&&data.blobs().stream().anyMatch(row->
                row.get("ATTACHMENT_ID").equals(f.slot)&&row.get("IMAGE_VERSION").equals(ref.version())&&row.get("READ_SHA256").equals(digest)),
                "Independent Derby form v"+version+" "+state+" / "+units+" / ["+explanation+"] / original BLOB SHA-256 "+digest);
        if(version<=5)g.check(data.w()==5&&data.s()==0&&data.movements().isEmpty(),"No receipt movement before approval and balance 5/0");
    }
    private void unchanged(CorrectionEditLedger before,String label)throws Exception{
        g.check(before.equals(f.ledger(label)),label+" preserved the entire document, both accounting locations, images, events, receipts and D2");
    }
    private void cancel(boolean previouslySaved,boolean current)throws Exception{
        if(previouslySaved){
            g.click("receipt.save");f.edit(1,"再次核对，暂记 1 件",f.gammaPath);
        }
        int units=previouslySaved?1:2;String explanation=previouslySaved?"再次核对，暂记 1 件":CorrectionEditFixture.NOTE;
        byte[] modified=previouslySaved?f.gamma:f.beta;
        var before=f.ledger("before opening and cancellation");
        if(current)openCurrent();else f.open(CorrectionEditFixture.MISSING);
        f.showForm(units,explanation,modified,true);
        unchanged(before,"after query before cancel");
        AtomicBoolean declined=new AtomicBoolean();
        g.edt(()->{
            var choose=new Timer(35,null);
            choose.addActionListener(event->{for(Window w:Window.getWindows())if(w instanceof JDialog dialog&&dialog.isShowing()){
                JButton back=button(dialog,"继续编辑");if(back!=null){choose.stop();declined.set(true);back.doClick(0);break;}
            }});
            choose.start();try{g.click("receipt.cancelEdit");}finally{choose.stop();}return null;
        });
        g.check(declined.get(),"Operator chose to keep editing in the discard dialog");
        f.showForm(units,explanation,modified,true);f.verifyOriginal(modified);unchanged(before,"after declining discard");
        g.confirm("receipt.cancelEdit");
        f.showForm(previouslySaved?2:3,previouslySaved?CorrectionEditFixture.NOTE:CorrectionEditFixture.ORIGINAL_NOTE,
                previouslySaved?f.beta:f.alpha,false);
        f.verifyOriginal(previouslySaved?f.beta:f.alpha);
        unchanged(before,"after explicitly discarding unsaved inputs");shot("restored-after-discard");
    }
    private static JButton button(Container root,String text){
        for(Component c:root.getComponents()){
            if(c instanceof JButton b&&text.equals(b.getText()))return b;
            if(c instanceof Container child){JButton found=button(child,text);if(found!=null)return found;}
        }return null;
    }
    private void logVisible()throws Exception {
        g.log("UI query result "+g.edt(()->{
            var page=f.page();int i=page.table.getSelectedRow();
            return "account="+g.ui.actor().id()+" number="+page.target.getText()+" rows="+page.table.getRowCount()
                    +" selected="+i+" delivered="+(i<0?"-":page.table.getValueAt(i,2))+" quantityField="+page.quantity.getText()
                    +" note=["+page.note.getText()+"] imageStatus=["+page.manifest.getText()+"]"
                    +" slot="+page.slots.get(page.images.getSelectedIndex()).id()
                    +" displayedOriginalSHA256="+ReceiptImage.hash(page.image(page.images.getSelectedIndex()));
        }));
    }
    private void shot(String name)throws Exception{
        g.edt(()->{JComponent note=(JComponent)g.component("receipt.note");note.scrollRectToVisible(new Rectangle(note.getSize()));g.ui.validate();return null;});
        g.shot(name);
    }
}
