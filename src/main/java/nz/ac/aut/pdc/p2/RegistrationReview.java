package nz.ac.aut.pdc.p2;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.JComboBox;

/** Keeps a confirmed registration attached to its original intent until the operator starts another. */
final class RegistrationReview {
    private final Desktop ui;
    private final StockRegistrations service;
    private final StockRegistrations.Kind kind;
    private final JComboBox<String> recent;
    private final Runnable changed;
    private final Map<String,String> targetsByNumber=new LinkedHashMap<>();
    private StockRegistrations.State state;
    private StockRegistrations.Operation operation;
    private StockRegistrations.Receipt receipt;
    private String target,displayNumber,displayLine;
    private boolean sending,listUnavailable;

    RegistrationReview(Desktop ui,StockRegistrations.Kind kind,JComboBox<String> recent,Runnable changed) {
        this.ui=ui;this.service=new StockRegistrations(ui.store());this.kind=kind;this.recent=recent;this.changed=changed;
    }

    boolean drafting(){return state==null;}
    boolean pending(){return state==StockRegistrations.State.UNKNOWN;}
    boolean retryable(){return state==StockRegistrations.State.ROLLED_BACK;}
    boolean posted(){return state==StockRegistrations.State.POSTED;}
    boolean sending(){return sending;}
    StockRegistrations.Operation operation(){return operation;}
    String displayedTarget(){return displayNumber==null?"":displayNumber;}

    /** A new login offers the operator's most recent registration without requiring a number. */
    void restoreLatest(){
        recent.removeAllItems();targetsByNumber.clear();operation=null;receipt=null;target=null;displayLine=null;displayNumber=null;
        state=StockRegistrations.State.UNKNOWN;
        try{
            List<String> ids=service.recent(ui.session(),kind);
            for(String id:ids){
                String number=ui.store().publicNumber(id);
                targetsByNumber.put(number,id);recent.addItem(number);
            }
            listUnavailable=false;
            if(ids.isEmpty())state=null;
            else{target=ids.get(0);recent.setSelectedIndex(0);displayNumber=recent.getItemAt(0);}
        }catch(RuntimeException failure){
            listUnavailable=true;
            ui.operatorError(failure,"Could not check previous entries.","未能读取本人办理记录。");
        }
        changed.run();
    }

    void newEntry(){
        if(pending()||retryable()||sending)return;
        state=null;operation=null;receipt=null;target=null;displayNumber=null;displayLine=null;
        recent.setSelectedIndex(-1);
    }

    void submit(StockRegistrations.Operation op) {
        if(sending||pending()||posted())return;
        if(retryable()&&!operation.equals(op))throw new IllegalStateException("Check the original entry / 请先核对原登记");
        operation=op;target=op.target();receipt=null;
        state=StockRegistrations.State.UNKNOWN;sending=true;
        String label=displayNumber=ui.store().publicNumber(target);
        targetsByNumber.put(label,target);
        if(recent.getItemCount()==0||!label.equals(recent.getItemAt(0))){
            recent.removeItem(label);recent.insertItemAt(label,0);
        }
        recent.setSelectedItem(label);changed.run();
        try{
            if(kind==StockRegistrations.Kind.OPENING)ui.inventory.opening(ui.session(),op.key(),target,op.opening());
            else new Loss(ui.store()).record(ui.session(),op.key(),target,op.loss());
        }catch(RuntimeException failure){
            String[] why=ui.operatorError(failure,"Check the original result.","请查询原办理结果。");
            ui.message("Outcome pending · "+label+" · "+why[0],"结果待核对 · "+label+" · "+why[1]);
            return;
        }finally{sending=false;changed.run();}
        lookup();
    }

    void lookup(){
        if(sending)return;
        if(listUnavailable){
            restoreLatest();
            if(listUnavailable){ui.message("Outcome pending. Check my entries again.","结果待核对，请再次查询本人登记。");return;}
        }
        if(!pending()&&!retryable()){
            Object chosen=recent.getSelectedItem();
            if(chosen==null&&recent.getItemCount()>0){
                recent.setSelectedIndex(0);chosen=recent.getSelectedItem();
            }
            if(chosen==null){ui.message("No previous entry found.","未找到本人的登记。");return;}
            String selected=targetsByNumber.get(chosen.toString());
            if(selected==null)return;
            displayNumber=chosen.toString();
            if(!selected.equals(target)){target=selected;operation=null;receipt=null;displayLine=null;}
        }
        if(target==null){ui.message("No previous entry found.","未找到本人的登记。");return;}
        state=StockRegistrations.State.UNKNOWN;
        try{checkTarget();}
        catch(RuntimeException failure){
            ui.operatorError(failure,"Could not check the original entry.","未能核对原登记。");
            ui.message("Outcome pending. Check the original result again.","结果待核对，请再次查询原办理结果。");
        }
        changed.run();
    }

    private void checkTarget(){
        var check=service.lookup(ui.session(),kind,target,operation);
        if(check.operation()!=null)operation=check.operation();
        receipt=check.receipt();
        if(check.state()==StockRegistrations.State.POSTED){
            displayLine=ui.store().publicNumber(receipt.line());
            state=check.state();ui.message("Posted · "+displayedTarget(),"已入账 · "+displayedTarget());
        }else if(check.state()==StockRegistrations.State.ROLLED_BACK){
            state=check.state();
            ui.message("No stock was posted. Check the original entry before retrying.","本次未记入库存。请核对原登记后主动重试。");
        }else{
            ui.message("Outcome pending. Check the original result again.","结果待核对，请再次查询原办理结果。");
        }
    }

    String actionLabel(){
        if(sending)return ui.t("Sending entry…","正在发送登记…");
        if(retryable())return ui.t("Retry checked entry","按原内容重试");
        return ui.t("Check original result","查询原办理结果");
    }

    String details(){
        if(drafting())return "";
        String title=sending?ui.t("Sending entry","正在发送登记"):
                posted()?ui.t("Posted","已入账"):retryable()?ui.t("No stock was posted","本次未入账"):ui.t("Outcome pending","结果待核对");
        StringBuilder b=new StringBuilder(title);
        if(target!=null)b.append(" · ").append(displayedTarget());
        if(operation==null)return b.toString();
        b.append("\n").append(ui.t("Barcode ","条码 ")).append(operation.barcode())
                .append("    ").append(InventoryPanel.status(ui,operation.position()))
                .append("    ").append(ui.t("Units ","数量 ")).append(operation.quantity());
        if(kind==StockRegistrations.Kind.OPENING){
            b.append("\n").append(ui.t("Opening source · ","期初来源 · ")).append(operation.reason());
        }else{
            b.append("\n").append(ui.t("Reason · ","报损原因 · ")).append(operation.reason())
                    .append("    ").append(ui.t("Disposition · ","实际去向 · ")).append(operation.loss().disposition());
        }
        if(posted())b.append("\n").append(ui.t("Recorded by ","经办人 ")).append(receipt.actor())
                .append("    ").append(ui.t("Line ","明细 ")).append(displayLine)
                .append("\n").append(ui.t("After this entry · Warehouse ","入账后 · 在仓 ")).append(receipt.warehouse())
                .append("    ").append(ui.t("Shelf ","在架 ")).append(receipt.shelf());
        return b.toString();
    }
}
