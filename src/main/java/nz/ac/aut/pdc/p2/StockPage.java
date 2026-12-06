package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import javax.swing.*;

/** A reviewed transfer retains its lines, number and request until its original outcome is known. */
final class StockPage extends DeskForm {
    private final Transfers transfers;
    private final JComboBox<String> mode=named(new JComboBox<>(),"stock.mode"),pos=named(new JComboBox<>(new String[]{"W","S"}),"stock.position");
    private final JTextField barcode=field("stock.barcode",14),qty=field("stock.quantity",6),source=field("stock.source",20);
    private final DocumentPicker recent;
    private final JTextField target;
    private final RegistrationReview registration;
    private boolean transferMode, selectingLine;
    private final JTextArea result=named(new JTextArea(),"stock.previewText");
    private final ArrayList<Transfers.Line> lines=new ArrayList<>();
    private final JTable table;
    private final JPanel lineTools,lookupTools;
    private final JButton newOpening,previewButton,postButton,cancelButton,lookupButton,addButton,changeButton,removeButton;
    private Inventory.StockForm opening;
    private Transfers.Form previewed;
    private Transfers.Operation operation;
    private Transfers.State outcome;
    private List<Transfers.Balance> balances=List.of();
    private String postedNumber;
    private Transfers.Line single;

    StockPage(Desktop ui) {
        super(ui,"Opening stock and shelf replenishment","期初与上架");
        transfers=new Transfers(ui.store());
        if(!ui.actor().role().equals("ADMIN"))mode.addItem("TRANSFER");
        if(!ui.actor().role().equals("CLERK"))mode.addItem("OPENING");
        mode.setRenderer(InventoryPanel.renderer(ui));pos.setRenderer(InventoryPanel.renderer(ui));
        InventoryFormBody body=new InventoryFormBody();
        JPanel fields=body.fields;
        fields.add(entry("Action","业务",mode));fields.add(entry("Product barcode","商品条码",barcode));
        fields.add(entry("Source position","库存位置",pos));fields.add(entry("Units","数量",qty));
        fields.add(entry("Opening source","期初来源",source));body.add(fields);
        lineTools=card(new BorderLayout(4,4));
        JPanel edit=strip();
        edit.add(addButton=action("stock.add","Add line","加入明细",()->editLine(false)));
        edit.add(changeButton=action("stock.update","Update selected line","修改所选行",()->editLine(true)));
        edit.add(removeButton=action("stock.remove","Remove selected line","移除所选行",this::removeLine));
        lineTools.add(edit,BorderLayout.NORTH);
        table=table("stock.lines",new String[]{"Barcode","Units to shelf"},new String[]{"商品条码","上架数量"});
        right(table,1);table.setPreferredScrollableViewportSize(new Dimension(430,80));
        table.getSelectionModel().addListSelectionListener(e->{
            int i=table.getSelectedRow();
            if(!e.getValueIsAdjusting()&&i>=0&&i<lines.size()) {
                var l=lines.get(i);
                selectingLine=true;
                try{barcode.setText(l.barcode());qty.setText(""+l.quantity());}
                finally{selectingLine=false;}
            }
        });
        lineTools.add(new JScrollPane(table));body.add(lineTools);
        JPanel buttons=strip();buttons.add(previewButton=action("stock.preview","Preview balances","预览余额",this::preview));
        buttons.add(postButton=action("stock.confirm","Confirm entry","确认入账",this::post));primary(postButton);
        buttons.add(cancelButton=action("stock.cancel","Cancel / clear","取消或清空",()->{clear();ui.message("","");}));
        buttons.add(newOpening=action("stock.new","New opening entry","新办期初登记",this::newRegistration));body.add(buttons);
        result.setEditable(false);result.setLineWrap(true);result.setWrapStyleWord(true);result.setOpaque(false);body.add(result);
        recent=new DocumentPicker(ui,"stock.recent",255);recent.setEditable(true);target=named((JTextField)recent.getEditor().getEditorComponent(),"stock.target");
        target.setColumns(15);
        lookupTools=strip();lookupTools.add(entry("My recent entries","本人最近办理",recent));
        lookupTools.add(lookupButton=action("stock.lookup","Check original result","查询原办理结果",this::lookup));
        body.add(lookupTools);
        registration=new RegistrationReview(ui,StockRegistrations.Kind.OPENING,recent,this::showRegistration);
        recent.source(()->isTransfer()?transfers.recent(ui.session()):registration.choices());
        transferMode=isTransfer();
        watch(barcode,this::inputChanged);watch(qty,this::inputChanged);watch(source,this::inputChanged);
        pos.addActionListener(e->inputChanged());
        loadRecent();
        ui.language(()->{
            mode.repaint();pos.repaint();
            if(operation!=null&&postedNumber!=null){
                String previous=postedNumber;
                postedNumber=ui.number(operation.target());
                if(previous.equals(target.getText()))target.setText(postedNumber);
            }else if(!isTransfer()&&!registration.drafting()&&DocumentNumbers.canonical(target.getText())!=null){
                target.setText(registration.displayedTarget());
            }
            controls();render();
        });
        mode.addActionListener(e->{
            if(isTransfer()==transferMode)return;
            transferMode=isTransfer();
            clear();loadRecent();controls();
        });
        scrollContent(this,body);
    }
    private void loadRecent(){
        if(!isTransfer()){registration.restoreLatest();return;}
        recent.replace(transfers.recent(ui.session()));
    }
    private void newRegistration(){
        registration.newEntry();opening=null;balances=List.of();render();controls();barcode.requestFocusInWindow();
    }
    private void showRegistration(){
        var op=registration.operation();
        if(op!=null){
            var f=op.opening();
            barcode.setText(f.barcode());pos.setSelectedItem(f.position());qty.setText(""+f.quantity());source.setText(f.source());
        }
        render();controls();
        if(registration.sending()&&isShowing())paintImmediately(getVisibleRect());
    }
    private boolean isTransfer(){return "TRANSFER".equals(mode.getSelectedItem());}
    private boolean locked(){return outcome==Transfers.State.UNKNOWN||outcome==Transfers.State.ROLLED_BACK;}
    private void controls(){
        boolean t=isTransfer(),editable=t?!locked():registration.drafting();
        boolean checking=!t&&(registration.pending()||registration.retryable());
        mode.setEnabled(t?editable:!checking);
        pos.setEnabled(editable&&!t);source.setEnabled(editable&&!t);
        barcode.setEnabled(editable);qty.setEnabled(editable);table.setEnabled(editable);
        addButton.setEnabled(editable);changeButton.setEnabled(editable);removeButton.setEnabled(editable);
        lineTools.setVisible(t);recent.setEnabled(t?editable:!checking);target.setEditable(t?editable:!checking);
        lookupButton.setEnabled(t||!registration.sending());
        previewButton.setEnabled(editable);cancelButton.setEnabled(t?outcome!=Transfers.State.UNKNOWN:editable);
        newOpening.setVisible(!t);newOpening.setEnabled(!t&&registration.posted());
        postButton.setEnabled(t?outcome!=null||previewed!=null:!registration.sending()&&(!registration.drafting()||opening!=null));
        if(!t&&!registration.drafting())postButton.setText(registration.actionLabel());
        else if(t&&(outcome==Transfers.State.UNKNOWN || outcome==Transfers.State.POSTED))
            postButton.setText(ui.t("Check original result","查询原办理结果"));
        else if(t&&outcome==Transfers.State.ROLLED_BACK)
            postButton.setText(ui.t("Retry checked entry","按原内容重试上架"));
        else postButton.setText(ui.t("Confirm entry","确认入账"));
    }
    private void editLine(boolean replace){
        int index=table.getSelectedRow();
        if(replace&&index<0)throw new IllegalArgumentException("Select a line to change / 请选择要修改的行");
        var l=new Transfers.Line(replace?lines.get(index).id():Store.id("L"),barcode.getText().trim(),quantity(qty.getText()));
        if(replace)lines.set(index,l);else lines.add(l);
        invalidatePreview();refreshRows();barcode.setText("");qty.setText("");barcode.requestFocusInWindow();
    }
    private void removeLine(){
        int index=table.getSelectedRow();
        if(index>=0){lines.remove(index);invalidatePreview();refreshRows();barcode.setText("");qty.setText("");}
    }
    private void refreshRows(){rows(table,lines.stream().map(l->new Object[]{l.barcode(),l.quantity()}).toList());}
    private void inputChanged(){
        if(!selectingLine && outcome==null && (isTransfer()||registration.drafting()) && (opening!=null||previewed!=null))
            invalidatePreview();
    }
    private void invalidatePreview(){
        opening=null;previewed=null;operation=null;outcome=null;postedNumber=null;balances=List.of();render();controls();
    }
    private void clear(){
        lines.clear();refreshRows();single=null;barcode.setText("");qty.setText("");source.setText("");
        invalidatePreview();if(isTransfer())pos.setSelectedItem("W");
    }
    private Inventory.StockForm openingForm(){return new Inventory.StockForm(barcode.getText().trim(),(String)pos.getSelectedItem(),quantity(qty.getText()),source.getText());}
    private Transfers.Form form(){
        if(!lines.isEmpty()){
            String b=barcode.getText().trim(),q=qty.getText().trim();
            if(!b.isEmpty()||!q.isEmpty()){
                int row=table.getSelectedRow();
                if(row<0 || !lines.get(row).barcode().equals(b) || !(""+lines.get(row).quantity()).equals(q))
                    throw new IllegalArgumentException("Add or update the entered line first / 请先加入或更新当前明细");
            }
            return new Transfers.Form(lines);
        }
        String b=barcode.getText().trim();int n=quantity(qty.getText());
        if(single==null||!single.barcode().equals(b)||single.quantity()!=n)single=new Transfers.Line(Store.id("L"),b,n);
        return new Transfers.Form(List.of(single));
    }
    private void preview(){
        invalidatePreview();
        if(isTransfer()){var f=form();balances=ui.inventory.previewTransfer(ui.session(),f);previewed=f;}
        else{
            var f=openingForm();var v=ui.inventory.previewOpening(ui.session(),f);var p=v.product();
            balances=List.of(new Transfers.Balance(p.barcode(),p.name(),p.enName(),p.zhName(),p.warehouse(),v.warehouseAfter(),p.shelf(),v.shelfAfter()));
            opening=f;
        }
        render();controls();ui.message("","");
    }
    private void render(){
        if(!isTransfer()&&!registration.drafting()){InventoryFormBody.showResult(result,registration.details());return;}
        List<String> display=new ArrayList<>();
        if(postedNumber!=null)display.add(postedNumber);
        for(var b:balances)display.add(b.label(ui.isChinese())+ui.t("    Warehouse ","    在仓 ")+b.warehouseBefore()+" → "+b.warehouseAfter()
                +ui.t("    Shelf ","    在架 ")+b.shelfBefore()+" → "+b.shelfAfter());
        InventoryFormBody.showResult(result,String.join("\n",display));
    }
    private void post(){
        if(!isTransfer()){
            if(registration.pending()||registration.posted()){registration.lookup();return;}
            if(registration.retryable()){registration.submit(registration.operation());return;}
            if(!openingForm().equals(opening))throw previewFirst();
            registration.submit(StockRegistrations.opening(ui.store().number("OPEN"),Store.key(),opening));
            return;
        }
        if(outcome==Transfers.State.UNKNOWN || outcome==Transfers.State.POSTED){lookup();return;}
        if(outcome!=Transfers.State.ROLLED_BACK){
            if(!form().equals(previewed))throw previewFirst();
            operation=new Transfers.Operation(ui.store().number("TR"),Store.key(),previewed,null);
            String display=ui.number(operation.target());recent.insertItemAt(display,0);recent.setSelectedItem(display);
        }
        outcome=Transfers.State.UNKNOWN;controls();
        try{
            if(operation.legacy()==null)ui.inventory.confirmTransfer(ui.session(),operation.key(),operation.target(),operation.form());
            else ui.inventory.confirmTransfer(ui.session(),operation.key(),operation.target(),operation.legacy());
        }catch(RuntimeException failure){
            balances=List.of();postedNumber=target.getText();render();
            var parts=ui.operatorError(failure,"The original result needs checking.","需要查询原办理结果。");
            ui.message(parts[0]+" · "+target.getText(),parts[1]+" · "+target.getText());return;
        }
        lookup();
    }
    private static IllegalArgumentException previewFirst(){
        return new IllegalArgumentException("Preview the current quantities / 请先预览当前数量");
    }
    private void lookup(){
        if(!isTransfer()){registration.lookup();return;}
        String id=locked()&&operation!=null?operation.target():ui.store().internalNumber(target.getText().trim());
        if(id.isBlank())throw new IllegalArgumentException("Enter your shelf entry number / 请输入本人的上架单号");
        var original=operation!=null&&operation.target().equals(id)?operation:null;
        var check=transfers.lookup(ui.session(),id,original);
        if(check.state()==Transfers.State.NOT_FOUND){
            ui.message("Shelf entry not found.","未找到上架记录。");return;
        }
        outcome=check.state();operation=check.operation();postedNumber=ui.number(id);
        if(outcome==Transfers.State.POSTED){
            lines.clear();refreshRows();qty.setText("");single=null;
            balances=check.receipt().balances();previewed=null;
            ui.message("Posted · "+postedNumber,"已入账 · "+postedNumber);
        }else if(outcome==Transfers.State.ROLLED_BACK){
            previewed=operation.form();lines.clear();lines.addAll(previewed.lines());refreshRows();
            balances=List.of();
            ui.message("No stock was posted. Check the lines before retrying.","本次未记入库存，请核对明细后重试。");
        }else{
            balances=List.of();ui.message("Outcome pending. Check the original result again.","结果待核对，请再次查询原办理结果。");
        }
        render();controls();
    }
}
