package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import javax.swing.*;
import com.fasterxml.jackson.databind.JsonNode;

final class RecoveryPage extends DeskForm {
    private final JTextField target=field("recovery.target",12);
    private final JComboBox<String> kind=named(new JComboBox<>(new String[]{"AFTERSALE_CONFIRM","SALE_CONFIRM"}),"recovery.kind");
    private final JTable checks;
    private final JLabel state=named(new JLabel(),"recovery.state");
    private final JLabel amount=named(new JLabel(),"recovery.evidence");
    private final JLabel receipt=new JLabel();
    private final JTextArea notes=new JTextArea();
    private final JButton retry,resume,successor,release;
    private final JCheckBox verified=named(new JCheckBox(),"recovery.verified");
    private final JPanel controls;
    private List<Finance.Check> list=List.of();
    private boolean refreshing,scanUnavailable;
    private Finance.Check current;

    RecoveryPage(Desktop ui) {
        super(ui,"Check a payment","查询收退款");
        var listPane=card(new BorderLayout(0,12));
        var lookup=stack();
        var inputs=new JPanel(new GridLayout(1,2,8,0));inputs.setOpaque(false);
        inputs.add(entry("Operation","业务",kind));inputs.add(entry("Receipt or draft","小票或草稿号",target));
        lookup.add(inputs);lookup.add(Box.createVerticalStrut(8));
        var lookups=new JPanel(new FlowLayout(FlowLayout.LEADING,6,0));lookups.setOpaque(false);
        lookups.add(action("recovery.check","Query original result","查询原办理结果",this::checkSelected));
        lookups.add(action("recovery.scan","Refresh my payments","刷新本人收退款",()->scan(false)));
        lookup.add(lookups);listPane.add(lookup,BorderLayout.NORTH);
        kind.setRenderer(new DefaultListCellRenderer(){
            @Override public Component getListCellRendererComponent(JList<?> l,Object v,int i,boolean selected,boolean focus){
                super.getListCellRendererComponent(l,v,i,selected,focus);setText(kindName(String.valueOf(v)));return this;
            }
        });
        target.addActionListener(e->checkSelected());
        checks=documentTable("recovery.results",new String[]{"Receipt","Operation","Status","Amount (CNY)"},new String[]{"单号","业务","状态","金额（元）"});
        checks.getColumnModel().getColumn(0).setPreferredWidth(108);
        checks.getSelectionModel().addListSelectionListener(e->{int row=checks.getSelectedRow();
            if(!refreshing && !e.getValueIsAdjusting() && row>=0 && row<list.size()){
                var selected=list.get(checks.convertRowIndexToModel(row));
                try{check(selected.kind(),selected.target(),selected.key());}
                catch(SecurityException denied){
                    clearSelection();ui.error(denied);
                }
            }
        });
        listPane.add(new JScrollPane(checks),BorderLayout.CENTER);

        var detail=card(new BorderLayout(0,14));
        var summary=stack();
        for(var label:List.of(receipt,state,amount)){
            label.setAlignmentX(Component.LEFT_ALIGNMENT);
            label.setMaximumSize(new Dimension(Integer.MAX_VALUE,Integer.MAX_VALUE));
        }
        receipt.setForeground(MUTED);
        state.setFont(state.getFont().deriveFont(Font.BOLD,17f));
        amount.setFont(amount.getFont().deriveFont(Font.BOLD,30f));
        amount.setForeground(INK);
        summary.add(receipt);summary.add(Box.createVerticalStrut(12));summary.add(state);
        summary.add(Box.createVerticalStrut(7));summary.add(amount);
        detail.add(summary,BorderLayout.NORTH);
        notes.setEditable(false);notes.setLineWrap(true);notes.setWrapStyleWord(true);
        notes.setOpaque(false);notes.setForeground(INK);notes.setBorder(BorderFactory.createEmptyBorder());
        var noteScroll=new JScrollPane(notes);noteScroll.setBorder(BorderFactory.createEmptyBorder());
        noteScroll.setOpaque(false);noteScroll.getViewport().setOpaque(false);
        detail.add(noteScroll,BorderLayout.CENTER);

        controls=stack();verified.setOpaque(false);controls.add(verified);
        var actions=new JPanel(new FlowLayout(FlowLayout.LEADING,6,4));actions.setOpaque(false);
        retry=action("recovery.retry","Post original details","按原内容补记",this::retry);
        primary(retry);actions.add(retry);
        resume=action("recovery.resume","Review and preview","核对并重新预览",this::resume);actions.add(resume);
        release=action("recovery.release","No handoff took place","核实尚未交付",this::releaseHandoff);actions.add(release);
        successor=action("recovery.successor","Check revised payment","核对修订后的收退款",()->{
            if(current!=null && "SUPERSEDED".equals(current.state()))check(current.kind(),current.target(),current.replacement());
        });
        actions.add(successor);controls.add(actions);detail.add(controls,BorderLayout.SOUTH);
        add(new ListDetailPane(listPane,detail),BorderLayout.CENTER);
        verified.addActionListener(e->buttons());
        ui.language(()->{
            if(current!=null&&DocumentNumbers.canonical(target.getText())!=null
                    &&current.target().equals(ui.store().internalNumber(target.getText())))target.setText(ui.number(current.target()));
            kind.repaint();verified.setText(ui.t("I checked the customer's payment or refund.","我已核实顾客实际交款或收款情况。"));
            renderList();render();
        });
    }
    private String kindName(String k){return "SALE_CONFIRM".equals(k)?ui.t("Sale","销售"):ui.t("After-sales","售后");}
    private static String displayState(Finance.Check check){
        if("NO_INTENT".equals(check.state()) && List.of("DRAFT","IN_REVIEW","APPROVED","DECLINED").contains(check.summary()))
            return check.summary();
        return check.state();
    }
    private String name(String s){return switch(s){
        case "POSTED"->ui.t("Posted","已入账");
        case "UNPOSTED"->ui.t("This transaction has not been posted","本笔尚未入账");
        case "NO_INTENT"->ui.t("No local posting for this document","该单暂无本地入账记录");
        case "DRAFT"->ui.t("After-sales draft","售后草稿");
        case "IN_REVIEW"->ui.t("Awaiting manager review","待店长审核");
        case "APPROVED"->ui.t("Approved, awaiting counter handoff","已批准，待柜台办理");
        case "DECLINED"->ui.t("Application declined","申请未获批准");
        case "SUPERSEDED"->ui.t("Replaced by revised details","原办理已被修订");
        case "REAPPLICATION"->ui.t("Original payment request closed for revision","原收退款请求已封存，正在修订");
        case "CANCELLED"->ui.t("After-sales draft cancelled","售后草稿已取消");
        default->ui.t("Posting result awaiting confirmation","入账结果待确认");};}
    private String shortStatus(String s){return switch(s){
        case "POSTED"->ui.t("Posted","已入账");
        case "UNPOSTED","NO_INTENT"->ui.t("Unposted","未入账");
        case "DRAFT","IN_REVIEW","APPROVED","DECLINED"->name(s);
        case "REAPPLICATION"->name(s);
        case "SUPERSEDED"->ui.t("Replaced","已修订");
        case "CANCELLED"->ui.t("Cancelled","已取消");
        default->ui.t("Awaiting check","待核对");};}
    boolean requiresReconciliation(){
        return scanUnavailable || list.stream().anyMatch(c->"PENDING".equals(c.state()));
    }
    void scan(boolean automatic){
        try{
            var refreshed=new ArrayList<>(ui.finance.scan(ui.session()));
            // A dispatched confirmation may still have no durable request for the scan to find.
            for(var prior:list){
                if(!"PENDING".equals(prior.state()))continue;
                boolean scanned=refreshed.stream().anyMatch(c->c.kind().equals(prior.kind())
                        && c.target().equals(prior.target())
                        && (prior.key()==null || java.util.Objects.equals(prior.key(),c.key())));
                if(!scanned){
                    var original=ui.finance.reconcile(ui.session(),prior.kind(),prior.target(),prior.key());
                    refreshed.removeIf(c->c.kind().equals(original.kind()) && c.target().equals(original.target())
                            && c.key()==null);
                    refreshed.add(original);
                }
            }
            list=List.copyOf(refreshed);scanUnavailable=false;
            if(!automatic)ui.message("","");
            renderList();
            var focus=list.stream().filter(c->c.state().equals("PENDING")).findFirst()
                    .or(()->list.stream().filter(c->c.state().equals("UNPOSTED")).findFirst())
                    .or(()->list.stream().filter(c->c.state().equals("NO_INTENT")).findFirst())
                    .orElse(list.isEmpty()?null:list.get(list.size()-1));
            if(focus==null){current=null;render();}
            else{
                select(focus);
                if(automatic){
                    if(!List.of("POSTED","CANCELLED","SUPERSEDED","REAPPLICATION").contains(focus.state()))ui.showPage("recovery");
                    else if(focus.state().equals("POSTED"))ui.numberedMessage("Payment checked · ","收退款已核对 · ",ui.number(focus.target()));
                }
            }
        }catch(RuntimeException unavailable){
            scanUnavailable=true;current=null;
            renderList();render();ui.showPage("recovery");
            ui.message("Posting result awaiting confirmation. Check my operations again.",
                    "入账结果待确认，请重新核对本人的操作。");
        }
    }
    private void checkSelected(){
        String number=target.getText().strip();
        if(number.isEmpty()){
            clearSelection();
            ui.message("Enter a receipt or draft number, or choose a payment in the list.",
                    "请输入小票或草稿号，或从列表选择一笔办理记录。");
            return;
        }
        String operation=(String)kind.getSelectedItem();
        try{
            String id=ui.store().internalNumber(number);
            // Preserve the selected request when a payment has been revised.
            var selected=current!=null && id.equals(current.target()) && operation.equals(current.kind())?current:null;
            if(selected==null)selected=list.stream().filter(c->id.equals(c.target()) && operation.equals(c.kind())
                    && "PENDING".equals(c.state())).findFirst().orElse(null);
            if(selected==null && !ui.finance.hasPaymentReference(ui.session(),operation,id)){
                unavailableNumber();return;
            }
            check(operation,id,selected==null?null:selected.key());
            ui.message("","");
        }catch(SecurityException denied){
            unavailableNumber();
        }catch(RuntimeException failure){
            clearSelection();ui.error(failure);
        }
    }
    private void clearSelection(){
        current=null;verified.setSelected(false);checks.clearSelection();render();
    }
    private void unavailableNumber(){
        clearSelection();ui.message("Payment record unavailable for this operation.","未找到本人可核对的该类办理记录。");
    }
    void check(String operation,String id,String request){
        current=null;verified.setSelected(false);render();
        var found=ui.finance.reconcile(ui.session(),operation,id,request==null||request.isBlank()?null:request);
        var updated=new ArrayList<>(list);
        updated.removeIf(c->c.kind().equals(found.kind()) && c.target().equals(found.target())
                && (c.key()==null || java.util.Objects.equals(c.key(),found.key())));
        updated.add(found);list=List.copyOf(updated);renderList();select(found);
    }
    private void select(Finance.Check c){
        if("POSTED".equals(c.state()))ui.posted(c);
        current=c;verified.setSelected(false);kind.setSelectedItem(c.kind());target.setText(ui.number(c.target()));
        refreshing=true;
        try{int index=list.indexOf(c);if(!scanUnavailable && index>=0)checks.setRowSelectionInterval(index,index);}
        finally{refreshing=false;}
        render();
    }
    private void renderList() {
        var data=new ArrayList<Object[]>();
        if(!scanUnavailable)
            for(var c:list)data.add(new Object[]{ui.number(c.target()),kindName(c.kind()),shortStatus(displayState(c)),listAmount(c)});
        refreshing=true;
        try{
            rows(checks,data);
            int index=current==null?-1:list.indexOf(current);
            if(!scanUnavailable && index>=0)checks.setRowSelectionInterval(index,index);
        }finally{refreshing=false;}
    }
    private String listAmount(Finance.Check result){
        try{
            BigDecimal value=null;
            if("POSTED".equals(result.state())){
                value=Store.JSON.readTree(result.summary()).required("amount").decimalValue();
            }else if("UNPOSTED".equals(result.state())){
                // An original quote is usable only when its saved pricing basis still matches.
                var input=Store.JSON.readTree(result.input()).required("input");
                if("SALE_CONFIRM".equals(result.kind())){
                    var request=Store.JSON.treeToValue(input,Sales.ConfirmInput.class);
                    var quote=ui.sales.quote(ui.session(),request.items());
                    if(quote.basis().equals(request.basis()))value=quote.paid();
                }else{
                    var request=Store.JSON.treeToValue(input,AfterSale.ConfirmInput.class);
                    var quote=afterQuote(result,request);
                    if(quote.basis().equals(request.basis()))value=quote.net();
                }
            }
            if(value!=null)return (value.signum()>0?"+":"")+money(value);
        }catch(Exception unavailable){ /* The list still offers the original request for reconciliation. */ }
        return ui.t("Unverified","待核实");
    }

    private void buttons() {
        boolean canPost=current!=null && !requiresReconciliation();
        boolean original=canPost && "UNPOSTED".equals(current.state());
        boolean handoff=canPost && "HANDOFF".equals(current.summary());
        boolean unprepared=handoff && "NO_INTENT".equals(current.state());
        boolean editable=original || unprepared;
        boolean replaced=current!=null && "SUPERSEDED".equals(current.state()) && current.replacement()!=null && !current.replacement().isBlank();
        verified.setVisible(editable);
        if(handoff)verified.setText(ui.t("I verified that the goods and money were already exchanged.","我已核实，本次钱货交接确已完成。"));
        else verified.setText(ui.t("I checked the customer's payment or refund.","我已核实顾客实际交款或收款情况。"));
        retry.setVisible(editable);retry.setEnabled(editable && verified.isSelected());
        resume.setVisible(original && !handoff);resume.setEnabled(original && !handoff && verified.isSelected());
        release.setVisible((unprepared || handoff && original) && !current.delivered() && !verified.isSelected());
        successor.setVisible(replaced);controls.setVisible(editable || replaced);
    }
    private void render() {
        if(retry==null)return;
        buttons();amount.setText("");amount.setVisible(false);notes.setText("");
        if(current==null){
            state.setForeground(MUTED);
            if(scanUnavailable)state.setText(name("PENDING"));
            else if(list.isEmpty())state.setText(ui.t("No payments or refunds handled by this account yet.","暂无本人经办的收退款记录。"));
            else state.setText(ui.t("Select a payment to check","选择要核对的收退款"));
            receipt.setText("");return;
        }
        receipt.setText(ui.number(current.target())+"    ·    "+ui.actor().id());
        state.setText(name(displayState(current)));state.setForeground("POSTED".equals(current.state())?GREEN:INK);
        List<String> details=new ArrayList<>();
        try{
            switch(displayState(current)){
                case "POSTED"->{
                    JsonNode data=Store.JSON.readTree(current.summary());
                    showAmount(data.required("amount").decimalValue(),true);
                    details.add(ui.t("Original posting receipt #","原入账回执序号 ")+data.required("receiptOrdinal").asLong());
                    for(JsonNode item:data.path("dispositions"))details.add(ui.t("Returned item · ","交回品去向 · ")+item.asText());
                }
                case "UNPOSTED"->originalDetails(details);
                case "DRAFT","IN_REVIEW","APPROVED","DECLINED"->details.add(ui.t(
                        "No local payment or refund has been posted for this application.","此申请尚无本地收退款入账记录。"));
                case "NO_INTENT"->details.add(ui.t(
                        "Check what was handed over at the counter. Post the approved details only if the handoff already took place.",
                        "请核实柜台是否已实际交接钱货。仅在已经交付时补记获批内容。"));
                case "SUPERSEDED"->details.add(ui.t("The revised payment has its own result.","修订后的收退款可单独核对。"));
                case "REAPPLICATION"->details.add(ui.t("Check the application and its review status on the after-sales page.",
                        "请到售后页查看申请内容及审核进度。"));
                case "CANCELLED"->details.add(ui.t("No payment was posted. Check any cash exchanged with the customer.",
                        "本地未入账。请与顾客核对实际交收款。"));
                default->details.add(ui.t("Check the receipt again before taking any further payment.",
                        "请先再次核对原单收退款情况。"));
            }
        }catch(Exception failure){
            details.add(ui.t("The saved amounts could not be verified. Open a fresh preview to check the details.",
                    "原金额暂无法核实，请重新预览明细。"));
        }
        notes.setText(String.join("\n\n",details));notes.setCaretPosition(0);
    }
    private void showAmount(BigDecimal value,boolean posted) {
        String label=switch(value.signum()){
            case 1->posted?ui.t("Collected","实收"):ui.t("Collection to check","待核对收款");
            case -1->posted?ui.t("Refunded","已退款"):ui.t("Refund to check","待核对退款");
            default->ui.t("Zero difference","零差额");
        };
        amount.setText(label+"   ¥ "+money(value.abs()));amount.setVisible(true);
    }
    private void originalDetails(List<String> details)throws Exception {
        var input=Store.JSON.readTree(current.input()).required("input");
        if("SALE_CONFIRM".equals(current.kind())){
            var sale=Store.JSON.treeToValue(input,Sales.ConfirmInput.class);
            var quote=ui.sales.quote(ui.session(),sale.items());
            if(quote.basis().equals(sale.basis()))showAmount(quote.paid(),false);
            for(var item:quote.lines())details.add(item.displayName(ui.isChinese())+"   × "+units(item.quantity(),item.displayUnit(ui.isChinese()),ui.isChinese()));
        }else{
            var request=Store.JSON.treeToValue(input,AfterSale.ConfirmInput.class);
            for(var line:request.input().surrenders()){
                String kind="REFUND".equals(line.kind())?ui.t("Refund","退款"):ui.t("Exchange","换货");
                details.add(kind+"   ·   "+ui.number(line.originalLineId())+"   × "+line.quantity()
                        +"\n"+ui.practiceNotes.reason(request.target(),line.lineId(),line.reason(),ui.isChinese())+"   ·   "
                        +ui.practiceNotes.disposition(request.target(),line.lineId(),line.disposition(),ui.isChinese()));
            }
            for(var item:request.input().outgoing())details.add(ui.t("Replacement · ","替代品 · ")+item.barcode()+"   × "+item.quantity());
            var quote=afterQuote(current,request);
            if(quote.basis().equals(request.basis()))showAmount(quote.net(),false);
        }
        if(!amount.isVisible())details.add(ui.t("The quote changed. Review it before posting.","报价已更新，请重新预览后再办理。"));
    }
    private AfterSale.Quote afterQuote(Finance.Check check,AfterSale.ConfirmInput request){
        if("HANDOFF".equals(check.summary()))return ui.after.counterPreview(ui.session(),request.target());
        return ui.after.preview(ui.session(),request.target(),request.version(),request.input());
    }
    private void retry(){
        Finance.Check old=current;
        if(requiresReconciliation()||old==null||!verified.isSelected())return;
        if(old.state().equals("NO_INTENT") && "HANDOFF".equals(old.summary())){
            check(old.kind(),old.target(),null);
            if(requiresReconciliation()||!"NO_INTENT".equals(current.state())||!java.util.Objects.equals(current.handoffKey(),old.handoffKey()))return;
            var quote=ui.after.counterPreview(ui.session(),old.target());
            String net=quote.net().signum()>0?"+"+money(quote.net()):money(quote.net());
            if(!ui.confirm("Post the completed counter handoff for "+net+" CNY? Confirm that the goods and money were already exchanged.",
                    "补记已完成的柜台交付，净收退额 "+net+" 元？请确认钱货已实际交接。"))return;
            try{ui.after.recoverUnprepared(ui.session(),old.target(),old.handoffKey(),quote,true,Store.key());}
            finally{check(old.kind(),old.target(),null);}
            return;
        }
        if(!old.state().equals("UNPOSTED"))return;
        check(old.kind(),old.target(),old.key());
        if(requiresReconciliation()||!current.state().equals("UNPOSTED"))return;
        try{
            if(old.kind().equals("SALE_CONFIRM"))ui.sales.retry(ui.session(),current.input(),current.key());
            else if("HANDOFF".equals(current.summary()))ui.after.recoverPrepared(ui.session(),current.target(),current.key());
            else ui.after.retry(ui.session(),current.input(),current.key());
        }finally{check(old.kind(),old.target(),old.key());}
    }
    private void releaseHandoff(){
        Finance.Check old=current;
        if(requiresReconciliation()||old==null||!"HANDOFF".equals(old.summary())||old.delivered()||verified.isSelected())return;
        if("UNPOSTED".equals(old.state())){
            if(!ui.confirm("Return the items to a draft for a new review? Confirm that no goods or money changed hands.",
                    "将本单退回草稿重新送审？请确认尚未向顾客交付货物或钱款。"))return;
            ui.after.reviseUnposted(ui.session(),old.target(),old.key(),Store.key());
            check(old.kind(),old.target(),old.key());
            ui.resumeAfter(old.target(),null);
            return;
        }
        if(!"NO_INTENT".equals(old.state()))return;
        if(!ui.confirm("Return this application to the counter queue? Confirm that no goods or money changed hands.",
                "将申请退回待柜台办理？请确认顾客和柜台之间尚未交接货物或钱款。"))return;
        try{ui.after.releaseHandoff(ui.session(),old.target(),old.handoffKey(),Store.key());}
        finally{check(old.kind(),old.target(),null);}
    }
    private void resume(){
        if(requiresReconciliation()||current==null||!verified.isSelected()||!"UNPOSTED".equals(current.state())
                || "HANDOFF".equals(current.summary()))return;
        verified.setSelected(false);buttons();
        String replacement=current.state().equals("UNPOSTED")?current.key():null;
        if(current.kind().equals("SALE_CONFIRM"))ui.resumeSale(current);
        else ui.resumeAfter(current.target(),replacement);
    }
}
