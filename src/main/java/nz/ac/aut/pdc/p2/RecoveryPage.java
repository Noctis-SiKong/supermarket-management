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
    private final JButton retry,resume,successor;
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
                    current=null;list=List.of();renderList();render();ui.error(denied);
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
    private String name(String s){return switch(s){
        case "POSTED"->ui.t("Posted","已入账");
        case "UNPOSTED"->ui.t("This transaction has not been posted","本笔尚未入账");
        case "NO_INTENT"->ui.t("No local posting for this document","该单暂无本地入账记录");
        case "SUPERSEDED"->ui.t("Replaced by revised details","原办理已被修订");
        case "CANCELLED"->ui.t("After-sales draft cancelled","售后草稿已取消");
        default->ui.t("Posting result awaiting confirmation","入账结果待确认");};}
    private String shortStatus(String s){return switch(s){
        case "POSTED"->ui.t("Posted","已入账");
        case "UNPOSTED","NO_INTENT"->ui.t("Unposted","未入账");
        case "SUPERSEDED"->ui.t("Replaced","已修订");
        case "CANCELLED"->ui.t("Cancelled","已取消");
        default->ui.t("Awaiting check","待核对");};}
    void scan(boolean automatic){
        try{
            list=ui.finance.scan(ui.session());scanUnavailable=false;ui.resolution("SCAN",false);
            for(var c:list)ui.resolution(c.target(),c.state().equals("PENDING"));
            renderList();
            var focus=list.stream().filter(c->c.state().equals("PENDING")).findFirst()
                    .or(()->list.stream().filter(c->c.state().equals("UNPOSTED")).findFirst())
                    .or(()->list.stream().filter(c->c.state().equals("NO_INTENT")).findFirst())
                    .orElse(list.isEmpty()?null:list.get(list.size()-1));
            if(focus==null){current=null;render();}
            else{
                select(focus);
                if(!automatic || !List.of("POSTED","CANCELLED","SUPERSEDED").contains(focus.state()))ui.showPage("recovery");
                else if(focus.state().equals("POSTED"))ui.numberedMessage("Payment checked · ","收退款已核对 · ",ui.number(focus.target()));
            }
        }catch(RuntimeException unavailable){
            ui.resolution("SCAN",true);scanUnavailable=true;current=null;list=List.of();
            renderList();render();ui.showPage("recovery");
            ui.message("Posting result awaiting confirmation. Check my operations again.",
                    "入账结果待确认，请重新核对本人的操作。");
        }
    }
    private void checkSelected(){
        String typed=ui.store().internalNumber(target.getText().trim());
        String operation=(String)kind.getSelectedItem();
        String saved=current!=null && java.util.Objects.equals(typed,current.target()) && java.util.Objects.equals(operation,current.kind())?current.key():null;
        check(operation,typed,saved);
    }
    void check(String operation,String id,String request){
        current=null;verified.setSelected(false);render();
        var found=ui.finance.reconcile(ui.session(),operation,id,request==null||request.isBlank()?null:request);
        ui.resolution(found.target(),found.state().equals("PENDING"));
        var updated=new ArrayList<>(list);
        updated.removeIf(c->c.kind().equals(found.kind()) && c.target().equals(found.target())
                && java.util.Objects.equals(c.key(),found.key()));
        updated.add(found);list=List.copyOf(updated);renderList();select(found);
    }
    private void select(Finance.Check c){
        if("POSTED".equals(c.state()))ui.posted(c);
        current=c;verified.setSelected(false);kind.setSelectedItem(c.kind());target.setText(ui.number(c.target()));
        refreshing=true;
        try{int index=list.indexOf(c);if(index>=0)checks.setRowSelectionInterval(index,index);}
        finally{refreshing=false;}
        render();
    }
    private void renderList() {
        var data=new ArrayList<Object[]>();
        for(var c:list)data.add(new Object[]{ui.number(c.target()),kindName(c.kind()),shortStatus(c.state()),listAmount(c)});
        refreshing=true;
        try{
            rows(checks,data);
            int index=current==null?-1:list.indexOf(current);
            if(index>=0)checks.setRowSelectionInterval(index,index);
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
                    var quote=ui.after.preview(ui.session(),request.target(),request.version(),request.input());
                    if(quote.basis().equals(request.basis()))value=quote.net();
                }
            }
            if(value!=null)return (value.signum()>0?"+":"")+money(value);
        }catch(Exception unavailable){ /* The list still offers the original request for reconciliation. */ }
        return ui.t("Unverified","待核实");
    }

    private void buttons() {
        boolean original=current!=null && "UNPOSTED".equals(current.state());
        boolean editable=original || current!=null && "NO_INTENT".equals(current.state());
        boolean replaced=current!=null && "SUPERSEDED".equals(current.state()) && current.replacement()!=null && !current.replacement().isBlank();
        verified.setVisible(editable);
        retry.setVisible(original);retry.setEnabled(original && verified.isSelected());
        resume.setVisible(editable);resume.setEnabled(editable && verified.isSelected());
        successor.setVisible(replaced);controls.setVisible(editable || replaced);
    }
    private void render() {
        if(retry==null)return;
        buttons();amount.setText("");amount.setVisible(false);notes.setText("");
        if(current==null){
            state.setForeground(MUTED);
            state.setText(scanUnavailable?name("PENDING"):ui.t("Select a payment to check","选择要核对的收退款"));
            receipt.setText("");return;
        }
        receipt.setText(ui.number(current.target())+"    ·    "+ui.actor().id());
        state.setText(name(current.state()));state.setForeground("POSTED".equals(current.state())?GREEN:INK);
        List<String> details=new ArrayList<>();
        try{
            switch(current.state()){
                case "POSTED"->{
                    JsonNode data=Store.JSON.readTree(current.summary());
                    showAmount(data.required("amount").decimalValue(),true);
                    for(JsonNode item:data.path("dispositions"))details.add(ui.t("Returned item · ","交回品去向 · ")+item.asText());
                }
                case "UNPOSTED"->originalDetails(details);
                case "NO_INTENT"->details.add(ui.t("Check whether the customer has paid, then preview the saved details again.",
                        "请核对顾客是否已交款，再重新预览已保存的内容。"));
                case "SUPERSEDED"->details.add(ui.t("The revised payment has its own result.","修订后的收退款可单独核对。"));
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
                        +"\n"+line.reason()+"   ·   "+line.disposition());
            }
            for(var item:request.input().outgoing())details.add(ui.t("Replacement · ","替代品 · ")+item.barcode()+"   × "+item.quantity());
            var quote=ui.after.preview(ui.session(),request.target(),request.version(),request.input());
            if(quote.basis().equals(request.basis()))showAmount(quote.net(),false);
        }
        if(!amount.isVisible())details.add(ui.t("The quote changed. Review it before posting.","报价已更新，请重新预览后再办理。"));
    }
    private void retry(){
        Finance.Check old=current;
        if(old==null||!old.state().equals("UNPOSTED")||!verified.isSelected())return;
        check(old.kind(),old.target(),old.key());if(!current.state().equals("UNPOSTED"))return;
        try{
            if(old.kind().equals("SALE_CONFIRM"))ui.sales.retry(ui.session(),current.input(),current.key());
            else ui.after.retry(ui.session(),current.input(),current.key());
        }finally{check(old.kind(),old.target(),old.key());}
    }
    private void resume(){
        if(current==null||!verified.isSelected()||!(current.state().equals("UNPOSTED")||current.state().equals("NO_INTENT")))return;
        verified.setSelected(false);buttons();
        String replacement=current.state().equals("UNPOSTED")?current.key():null;
        if(current.kind().equals("SALE_CONFIRM"))ui.resumeSale(current);
        else ui.resumeAfter(current.target(),replacement);
    }
}
