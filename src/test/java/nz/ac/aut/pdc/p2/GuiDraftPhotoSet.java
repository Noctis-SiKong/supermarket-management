package nz.ac.aut.pdc.p2;

import java.awt.Graphics2D;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.Connection;
import java.util.*;
import java.util.List;
import javax.imageio.ImageIO;
import javax.swing.*;

/** Cross-process photo persistence and concurrent save lookups, checked through independent JDBC connections. */
public final class GuiDraftPhotoSet {
    private static final String LINE="SL-SHOP-05", INITIAL="Unused ceramic cup", REVISED="Handle inspected at the counter";
    private final GuiDriver g;
    private final Path inputs;
    private String id;
    private GuiDraftPhotoSet(GuiDriver g){this.g=g;inputs=g.output.resolve("inputs");}

    public static void main(String[] args) throws Exception {
        if(args.length!=3)throw new IllegalArgumentException("STAGE SHOP_DATABASE EVIDENCE_DIRECTORY");
        boolean interleaved=args[0].equals("draft-photos-peer-save") || args[0].equals("draft-photos-peer-submit");
        if(args[0].equals("draft-photos-create") || interleaved){
            if(Files.exists(Path.of(args[1])))throw new IllegalArgumentException("Create requires a new store");
            try(var store=Store.open(Path.of(args[1]),"SHOP")){ /* Normal store initialization. */ }
        }
        GuiDriver.launch(args,(g,stage)->{
            var route=new GuiDraftPhotoSet(g);
            g.login("clerk.a");g.click("nav.after");
            if(interleaved)route.peerChangesDraft(stage.equals("draft-photos-peer-submit"));
            else if(stage.equals("draft-photos-create"))route.create();
            else{
                route.id=Files.readString(g.output.resolve("draft-id.txt")).strip();
                route.open();
                if(stage.equals("draft-photos-reopen"))route.reopen();
                else if(stage.equals("draft-photos-review"))route.review();
                else throw new IllegalArgumentException(stage);
            }
        });
    }
    private Path immutable(String name){return inputs.resolve("originals").resolve(name+".png");}
    private Path upload(String name){return inputs.resolve("uploads").resolve(name+".png");}
    private String hash(String name)throws Exception{return ReceiptImage.hash(Files.readAllBytes(immutable(name)));}
    private void prepareFile(String name,String material)throws Exception{
        Files.createDirectories(immutable(name).getParent());Files.createDirectories(upload(name).getParent());
        try(var stream=GuiDraftPhotoSet.class.getResourceAsStream("/store-examples/after-sales/"+material+".png")){
            Files.copy(Objects.requireNonNull(stream,material),immutable(name));
        }
        Files.copy(immutable(name),upload(name));g.log("INPUT "+material+" -> "+name+".png SHA-256="+hash(name));
    }
    private void add(String name)throws Exception{InventoryGuiProbe.selectImage(g,"after.photo.add",upload(name));}
    private void open()throws Exception{
        g.type("after.id",g.visibleId(id));g.click("after.open");
        g.check(g.read("status").contains("Saved draft opened"),"Opened original draft "+id);
        g.tab("after.tabs",1);
    }
    private void enterReason(String text)throws Exception{
        g.combo("after.kind","REFUND");g.type("after.qty","1");g.type("after.reason",text);
        g.type("after.disposition","Returns inspection bin");g.click("after.add");
    }
    private void startReturn()throws Exception{
        prepareFile("A","refund-new");prepareFile("B","swap-new");prepareFile("C","refund-pending");
        g.type("after.voucher",LINE);g.click("after.read");
        g.check(g.table("after.scope").getRowCount()==1,"Only stable voucher line "+LINE+" is disclosed");
        id=g.sourceId(g.read("after.id"));
        g.click("after.process");enterReason(INITIAL);g.click("after.save");
    }
    private void create()throws Exception{
        startReturn();
        Files.writeString(g.output.resolve("draft-id.txt"),id);
        long base=audit("Saved details without photos",INITIAL);
        open();
        g.check(g.edt(()->((JComboBox<?>)g.component("after.photos")).getItemCount()==0),"Existing draft with no image rows reopens empty");
        add("A");add("B");g.check(g.read("after.photo.state").contains("not saved"),"Image-only changes marked pending");
        g.check(audit("Selected only",INITIAL)==base,"Selection has no stored draft version");
        g.shot("01-selected-pending");g.click("after.save");g.click("after.save");
        g.check(audit("Saved image-only changes twice",INITIAL,"A","B")==base+1,"One save of the complete set");
        g.check(g.read("after.photo.state").contains("photos saved"),"Editable copy marked saved");g.shot("02-saved");
        Path moved=inputs.resolve("moved");Files.createDirectories(moved);
        for(String name:List.of("A","B"))Files.move(upload(name),moved.resolve(name+".png"));
        g.check(!Files.exists(upload("A")) && !Files.exists(upload("B")),"Original upload paths are absent before process close");
    }
    private void reopen()throws Exception{
        long baseline=audit("Reopened complete set in new JVM",INITIAL,"A","B");
        String[] names=g.edt(()->{
            var box=(JComboBox<?>)g.component("after.photos");
            return new String[]{String.valueOf(box.getItemAt(0)),String.valueOf(box.getItemAt(1))};
        });
        g.check(Arrays.equals(names,new String[]{"A.png","B.png"}),"Reopened both photos in order");
        view("after.photo.view","03-original-a",1,2);
        g.combo("after.photos","B.png");view("after.photo.view","04-original-b",2,2);
        g.combo("after.photos","A.png");g.click("after.photo.remove");g.click("after.save");open();
        g.check(audit("Reopened after removing only A",INITIAL,"B")==baseline+1,"Removing only one photo persists");
        g.row("after.items",0);g.click("after.remove");enterReason(REVISED);add("C");
        var injected=new java.util.concurrent.atomic.AtomicBoolean();
        g.ui.store().faults(p->{if(p.equals("AFTERSALE_DRAFT_IMAGE_FIRST")){
            injected.set(true);throw new IllegalStateException("Injected incomplete image set");}});
        try{g.click("after.save");}finally{g.ui.store().faults(null);}
        g.check(injected.get(),"Fault injected after first BLOB in transaction");
        g.check(g.read("status").contains("Draft save failed"),"Rollback feedback: "+g.read("status"));
        g.shot("05-rolled-back");open();
        g.check(audit("After mid-save rollback and reopen",INITIAL,"B")==baseline+1,"Previous description and whole set survived rollback");
        g.row("after.items",0);g.click("after.remove");enterReason(REVISED);add("C");
        loseSaveFeedback();
        g.shot("06-awaiting-query");g.click("after.checkSave");
        g.check(g.read("status").contains("Original save found"),"Recovered same save receipt on original draft");
        g.click("after.save");g.check(audit("After lookup and repeated save",REVISED,"B","C")==baseline+2,"No duplicate save after unknown result");g.shot("07-checked");
    }
    private void loseSaveFeedback()throws Exception{
        var faults=new ArrayList<String>();
        g.ui.store().faults(p->{if(p.equals("AFTER_COMMIT") || p.equals("AFTERSALE_DRAFT_SAVE_LOOKUP")){
            faults.add(p);throw new IllegalStateException("Injected "+p);}});
        try{g.click("after.save");}finally{g.ui.store().faults(null);}
        g.check(faults.equals(List.of("AFTER_COMMIT","AFTERSALE_DRAFT_SAVE_LOOKUP")),"Injected lost save response and failed lookup: "+faults);
        g.check(g.read("status").contains("verification"),"Result unknown, original lookup available");
    }
    private void peerChangesDraft(boolean submitted)throws Exception{
        startReturn();
        add("B");add("C");loseSaveFeedback();
        long savedVersion=audit("First window saved while its lookup is pending",INITIAL,"B","C");
        Map<String,Object> originalReceipt;
        try(var c=Startup.connect(g.db,false)){
            originalReceipt=Sql.one(c,"select r.request_key,r.commit_ordinal,r.receipt_snapshot from op_result r "+
                    "join op_intent i on i.request_key=r.request_key where i.target_id=? and i.kind='AFTERSALE_SAVE' "+
                    "order by r.commit_ordinal desc fetch first row only",id);
            var snapshot=Store.JSON.readTree((String)originalReceipt.get("RECEIPT_SNAPSHOT"));
            g.check(snapshot.required("version").asLong()==savedVersion && snapshot.required("target").asText().equals(id),
                    "First window's original receipt records its own saved version: "+originalReceipt);
        }
        Desktop first=g.ui;
        var peerStore=Store.open(g.db);
        Desktop peer=g.edt(()->{var window=new Desktop(peerStore);window.setVisible(true);return window;});
        try{
            g.ui=peer;g.login("clerk.a");g.click("nav.after");open();
            g.combo("after.photos","C.png");g.click("after.photo.remove");add("A");g.click("after.save");
            long currentVersion=audit("Second window saved revised photo set",INITIAL,"B","A");
            g.check(currentVersion==savedVersion+1,"Second save has a later version");
            if(submitted){
                g.click("after.preview");g.click("after.submit");currentVersion++;
                checkSubmission(currentVersion,"B","A");
            }
            long ordinal;
            try(var c=Startup.connect(g.db,false)){ordinal=Sql.count(c,"select last_ordinal from commit_counter");}
            g.ui=first;g.click("after.checkSave");
            String notice=g.read("status");
            g.check(notice.contains("Original save found") && notice.contains("v"+savedVersion),
                    "Lookup confirms the first window's original saved version: "+notice);
            g.check(g.edt(()->GuiDriver.find(first,"after.checkSave")==null && ((JTabbedPane)g.component("after.tabs")).isEnabledAt(0)),
                    "Successful original lookup clears the pending state");
            if(submitted){
                g.check(notice.contains("Current v"+currentVersion) && notice.contains("Awaiting review"),
                        "Lookup distinguishes the submitted version and state: "+notice);
                g.check(g.edt(()->((JTabbedPane)g.component("after.tabs")).getSelectedIndex()==2)
                                && g.read("after.application.facts").contains(g.visibleId(id)),
                        "First window opened the same submitted application");
                checkSubmission(currentVersion,"B","A");
            }else{
                g.check(notice.contains("Showing current draft v"+currentVersion),
                        "Lookup labels the later editable draft: "+notice);
                g.check(g.edt(()->{
                    var box=(JComboBox<?>)g.component("after.photos");
                    return box.getItemCount()==2 && "B.png".equals(box.getItemAt(0)) && "A.png".equals(box.getItemAt(1));
                }),"Later editable version shows B/A rather than the old B/C");
            }
            g.shot(submitted?"found-original-after-submission":"found-original-after-peer-save");
            if(!submitted)g.click("after.save");
            try(var c=Startup.connect(g.db,false)){
                var receipt=Sql.one(c,"select request_key,commit_ordinal,receipt_snapshot from op_result where request_key=?",
                        originalReceipt.get("REQUEST_KEY"));
                g.check(originalReceipt.equals(receipt) && Sql.count(c,"select last_ordinal from commit_counter")==ordinal,
                        "Original receipt is unchanged and reconciliation did not advance the business ordinal");
                g.check(Sql.count(c,"select version from document where document_id=?",id)==currentVersion,
                        "Lookup did not overwrite or resubmit the later version");
                noSettlement(c);
            }
        }finally{
            g.ui=first;
            g.edt(()->{peer.dispatchEvent(new WindowEvent(peer,WindowEvent.WINDOW_CLOSING));return null;});
        }
    }
    private void review()throws Exception{
        long version=audit("Opened for submission",REVISED,"B","C");
        g.check(g.table("after.items").getRowCount()==1,"Saved return line restored");
        g.click("after.preview");g.click("after.submit");
        long submitted=version+1;checkSubmission(submitted,"B","C");
        signedInAs("manager.demo");openApplication();
        g.check(g.read("after.application.facts").contains(REVISED),"Manager sees submitted reason on "+id);
        view("after.application.images","08-manager-first-version",1,2);
        g.click("after.application.approve");
        signedInAs("clerk.a");openApplication();g.confirm("after.application.revise");
        g.combo("after.photos","C.png");g.click("after.photo.remove");
        Files.copy(immutable("A"),upload("A"));add("A");g.click("after.save");
        audit("Replacement saved to revised draft",REVISED,"B","A");checkSubmission(submitted,"B","C");
        try(var c=Startup.connect(g.db,false)){
            g.check(Sql.count(c,"select count(*) from aftersale_application where document_id=?",id)==1,
                    "Changing the draft photos leaves the single submitted version intact");
        }
        g.click("after.preview");g.click("after.submit");
        long current;
        try(var c=Startup.connect(g.db,false)){current=Sql.count(c,"select version from document where document_id=?",id);}
        checkSubmission(current,"B","A");checkSubmission(submitted,"B","C");
        signedInAs("manager.demo");openApplication();chooseVersion(submitted);view("after.application.images","09-previous-version",1,2);
        chooseVersion(current);view("after.application.images","10-current-version",1,2);
        signedInAs("clerk.b");g.tab("after.tabs",2);g.type("after.application.number",g.visibleId(id));g.click("after.application.open");
        g.check(!g.read("after.application.facts").contains(REVISED),"Another clerk cannot open this application or its photos");
        try(var c=Startup.connect(g.db,false)){
            g.check(Sql.count(c,"select count(*) from read_trace where draft_id=?",id)==1,"Image actions add no voucher reads");
        }
        audit("Final independent audit",REVISED,"B","A");
    }
    private void signedInAs(String name)throws Exception{g.click("logout");g.login(name);g.click("nav.after");}
    private void openApplication()throws Exception{
        g.tab("after.tabs",2);g.type("after.application.number",g.visibleId(id));g.click("after.application.open");
    }
    private void chooseVersion(long version)throws Exception{
        g.edt(()->{
            var box=(JComboBox<?>)g.component("after.application.photoVersion");
            for(int i=0;i<box.getItemCount();i++)if(((AfterSaleReview.PhotoVersion)box.getItemAt(i)).version()==version){box.setSelectedIndex(i);return null;}
            throw new AssertionError("Missing photo version "+version);
        });
    }
    private void view(String button,String shot,int selected,int count)throws Exception{
        g.edt(()->{var show=(JButton)g.component(button);SwingUtilities.invokeLater(show::doClick);return null;});
        JFrame frame=g.awaitReceiptOriginal();
        try{
            var position=g.edt(()->((JLabel)GuiDriver.find(frame,"receipt.originalPage")).getText());
            g.check((selected+" / "+count).equals(position),"Original viewer "+shot+" page "+position);
            BufferedImage screen=g.edt(()->{
                var bmp=new BufferedImage(frame.getWidth(),frame.getHeight(),BufferedImage.TYPE_INT_RGB);
                Graphics2D ink=bmp.createGraphics();try{frame.paint(ink);}finally{ink.dispose();}return bmp;
            });
            ImageIO.write(screen,"png",g.output.resolve(shot+".png").toFile());
        }finally{g.edt(()->{frame.dispatchEvent(new WindowEvent(frame,WindowEvent.WINDOW_CLOSING));return null;});}
    }
    private long audit(String step,String reason,String... names)throws Exception{
        try(var c=Startup.connect(g.db,false)){
            c.setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE);c.setAutoCommit(false);
            try{
                var doc=Sql.one(c,"select status,version,draft_input,created_by from document where document_id=?",id);
                g.log(step+" | "+id+" "+doc);
                var input=Store.JSON.readValue((String)doc.get("DRAFT_INPUT"),AfterSale.Input.class);
                g.check(input.surrenders().size()==1 && input.surrenders().get(0).quantity()==1 && input.surrenders().get(0).reason().equals(reason)
                        && input.surrenders().get(0).originalLineId().equals(LINE),"Complete persisted details match the expected original, quantity and description");
                var rows=Sql.rows(c,"select slot_no,original_name,content_hash,original_bytes from aftersale_draft_image where document_id=? order by slot_no",id);
                checkBlobs("draft "+doc.get("VERSION"),rows,names);
                noSettlement(c);
                var requests=Sql.rows(c,"select i.kind,i.request_key,r.commit_ordinal from op_intent i left join op_result r on r.request_key=i.request_key where i.target_id=? order by i.created_at",id);
                g.log("Original requests and receipts: "+requests);
                c.commit();return ((Number)doc.get("VERSION")).longValue();
            }catch(Exception|Error problem){c.rollback();throw problem;}
        }
    }
    private void checkSubmission(long version,String... names)throws Exception{
        try(var c=Startup.connect(g.db,false)){
            var rows=Sql.rows(c,"select slot_no,original_name,content_hash,original_bytes from aftersale_application_image where document_id=? and application_version=? order by slot_no",id,version);
            checkBlobs("submitted "+version,rows,names);noSettlement(c);
        }
    }
    private void checkBlobs(String location,List<Map<String,Object>> rows,String... names)throws Exception{
        g.check(rows.size()==names.length,"Independent JDBC "+location+" image count "+rows.size());
        for(int i=0;i<names.length;i++){
            String name=names[i],expected=hash(name);var row=rows.get(i);
            String observed=ReceiptImage.hash((byte[])row.get("ORIGINAL_BYTES"));
            g.log(location+" slot="+row.get("SLOT_NO")+" original="+row.get("ORIGINAL_NAME")+" input SHA-256="+expected+" database bytes SHA-256="+observed);
            g.check((i+1)==((Number)row.get("SLOT_NO")).intValue() && (name+".png").equals(row.get("ORIGINAL_NAME"))
                    && expected.equals(observed) && observed.equals(row.get("CONTENT_HASH")),"Slot, filename and both hashes agree");
        }
    }
    private void noSettlement(Connection c)throws Exception{
        var delta=Sql.one(c,"""
                select (select count(*) from money_entry where document_id=?) as payments,
                       (select count(*) from redemption where aftersale_id=?) as redemptions,
                       (select count(*) from stock_entry s join doc_line l on l.line_id=s.source_line_id where l.document_id=?) as posted_stock,
                       (select count(*) from loss_record s join doc_line l on l.line_id=s.source_line_id where l.document_id=?) as losses,
                       (select count(*) from op_result r join op_intent i on i.request_key=r.request_key where i.kind='AFTERSALE_CONFIRM' and i.target_id=?) as settlements
                from commit_counter
                """,id,id,id,id,id);
        g.check(delta.values().stream().allMatch(v->((Number)v).longValue()==0),"Application business deltas "+delta);
    }
}
