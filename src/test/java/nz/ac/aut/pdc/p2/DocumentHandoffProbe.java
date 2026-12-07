package nz.ac.aut.pdc.p2;

import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import javax.swing.*;
import javax.swing.plaf.basic.ComboPopup;

/** One operator picks by goods; a different authorized operator receives only the copied number. */
public final class DocumentHandoffProbe {
    private final GuiDriver g;
    private final Receipt receipts;
    private DocumentHandoffProbe(GuiDriver g){this.g=g;receipts=new Receipt(g.ui.store());}
    public static void main(String[] args){
        GuiDriver.launch(args,(g,stage)->{
            var probe=new DocumentHandoffProbe(g);
            switch(stage){
                case "document-handoff-before" -> probe.handoff(true);
                case "document-handoff" -> probe.handoff(false);
                case "document-handoff-reopen" -> probe.reopen();
                default -> throw new IllegalArgumentException(stage);
            }
        });
    }
    private String pending(String code,int quantity){
        var store=g.ui.store();String target=store.number("RCV");
        var form=new Receipt.Form(List.of(new Receipt.Line(store.number("RL"),code,quantity)),"Delivery at the side door",List.of());
        receipts.save(g.ui.session(),Store.key(),target,0,null,form,Map.of());
        receipts.submit(g.ui.session(),Store.key(),target,1,null);return target;
    }
    private void narrow()throws Exception{
        g.edt(()->{g.ui.setSize(740,690);g.ui.validate();return null;});
    }
    private ReceiptPage page()throws Exception{
        return g.edt(()->(ReceiptPage)SwingUtilities.getAncestorOfClass(ReceiptPage.class,g.component("receipt.id")));
    }
    private void exact(String number)throws Exception{
        g.type("receipt.id",number);g.click("receipt.open");
    }
    private void handoff(boolean baseline)throws Exception{
        g.login("manager.demo");
        String id=pending("82000004",2),other=pending("82000001",4);
        var expected=receipts.open(g.ui.session(),id);
        g.check(expected.registrationDay().equals(receipts.open(g.ui.session(),other).registrationDay()),"Two same-day receiving documents");
        g.click("language.zh");g.click("nav.inventory");narrow();g.click("receipt.refresh");
        g.edt(()->{
            var picker=(DocumentPicker)g.component("receipt.documents");picker.showPopup();
            @SuppressWarnings("unchecked") JList<String> list=(JList<String>)(JList<?>)((ComboPopup)picker.getAccessibleContext().getAccessibleChild(0)).getList();
            for(int i=0;i<picker.getItemCount();i++){
                String item=picker.getItemAt(i);
                var label=(JTextArea)picker.getRenderer().getListCellRendererComponent(list,item,i,false,false);
                if(label.getText().contains("随行杯")&&label.getText().contains(expected.registrationDay().toString())){
                    picker.setSelectedIndex(i);picker.hidePopup();return null;
                }
            }
            throw new AssertionError("No cup delivery matched the date and product");
        });
        g.click("receipt.open");
        String copied=g.edt(()->{
            var field=(JTextField)g.component("receipt.id");
            field.selectAll();field.copy();
            return (String)Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor);
        });
        g.check(expected.equals(page().view)&&copied.equals(g.read("receipt.id")),"Operator selected the cup delivery and copied its complete displayed number: "+copied);
        g.shot("receiving-number-zh-740");
        if(baseline)return;
        g.check(copied.matches("RCV-[0-9]{8}-[0-9]{4,}")&&!copied.equals(g.visibleId(other)),"Receipt prefix, date and sequence distinguish the two deliveries");
        g.click("logout");g.login("admin.demo");g.click("nav.inventory");exact(copied);
        g.check(page().view.equals(expected),"Second operator opened the same original, registrar, version and line from the copied number");
        g.shot("receiving-number-handoff");g.click("receipt.approve");
        g.check(receipts.open(g.ui.session(),id).status().equals("APPROVED"),"Approved the handed-over delivery once");
        g.click("nav.history");g.type("history.query",copied);g.click("history.open");
        String details=g.read("history.detail");
        g.check(details.contains(copied)&&details.contains(id),"History exposes the copyable original and public number for the same receipt");
        g.click("history.back");g.tab("history.tabs",1);g.type("history.barcode","82000004");g.click("history.trace");
        var rows=g.table("history.movements");int selected=-1;
        for(int i=0;i<rows.getRowCount();i++)if(copied.equals(rows.getValueAt(i,0)))selected=i;
        g.check(selected>=0,"The product movement uses the identical public number");g.row("history.movements",selected);g.click("history.source");
        g.check(details.equals(g.read("history.detail")),"Opening the movement source returns the same receipt and line");
        Files.write(state(),List.of(copied,id,expected.form().lines().get(0).id(),Long.toString(ProcessHandle.current().pid())));
    }
    private Path state(){return g.db.resolveSibling(g.db.getFileName()+"-document-handoff.txt");}
    private void reopen()throws Exception{
        var original=Files.readAllLines(state());
        g.check(!original.get(3).equals(Long.toString(ProcessHandle.current().pid())),"Independent JVM reopened the same store");
        g.login("manager.demo");narrow();g.click("nav.inventory");exact(original.get(0));
        String displayed=g.read("receipt.id");
        g.check(displayed.equals(original.get(0))&&g.sourceId(displayed).equals(original.get(1)),"Receipt number copied in Chinese is displayed unchanged in English: "+displayed);
        String suffix=displayed.substring("RCV".length());
        for(String ref:List.of("收货"+suffix,"Receiving"+suffix)){
            exact(ref);var view=page().view;
            g.check(g.read("receipt.id").equals(displayed)&&original.get(1).equals(view.id())
                            &&original.get(2).equals(view.form().lines().get(0).id())&&view.status().equals("APPROVED"),
                    "Earlier number "+ref+" opens "+displayed+" with the original approved line "+original.get(2));
        }
        g.shot("receiving-number-en-reopened");
        g.click("logout");g.login("clerk.b");g.click("nav.history");g.type("history.query",displayed);g.click("history.find");
        g.check(g.table("history.list").getRowCount()==0,"Clerk lookup by the known public number discloses no foreign receipt");
    }
}
