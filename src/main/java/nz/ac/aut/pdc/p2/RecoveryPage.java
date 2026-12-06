package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import javax.swing.*;
import com.fasterxml.jackson.databind.JsonNode;

final class RecoveryPage extends DeskForm {
    private final JTextField target=field("recovery.target",18);
    private final JComboBox<String> kind=named(new JComboBox<>(new String[]{"AFTERSALE_CONFIRM","SALE_CONFIRM"}),"recovery.kind");
    private final JTable checks;
    private final JLabel state=named(new JLabel(),"recovery.state");
    private final JTextArea evidence=named(new JTextArea(7,40),"recovery.evidence");
    private final JButton retry,resume;
    private final JCheckBox verified=named(new JCheckBox(),"recovery.verified");
    private List<Finance.Check> list=List.of();
    private Finance.Check current;

    RecoveryPage(Desktop ui){
        super(ui,"Check a payment","查询收退款");
        JPanel surface=card(new BorderLayout(6,7));JPanel query=strip();
        query.add(entry("Operation","业务",kind));query.add(entry("Document or draft","单号或草稿号",target));
        query.add(action("recovery.check","Check result","查询原结果",this::checkSelected));
        surface.add(query,BorderLayout.NORTH);
        kind.setRenderer(new DefaultListCellRenderer(){
            @Override public Component getListCellRendererComponent(JList<?> l,Object v,int i,boolean selected,boolean focus){
                JLabel r=(JLabel)super.getListCellRendererComponent(l,v,i,selected,focus);r.setText(kindName(String.valueOf(v)));return r;
            }
        });
        checks=table("recovery.results",new String[]{"Receipt or draft","Operation","Payment status"},new String[]{"小票或草稿号","业务","收退款情况"});
        checks.getSelectionModel().addListSelectionListener(e->{int r=checks.getSelectedRow();
            if(!e.getValueIsAdjusting()&&r>=0&&r<list.size())select(list.get(r));
        });
        surface.add(new JScrollPane(checks),BorderLayout.CENTER);
        JPanel bottom=stack();
        state.setFont(state.getFont().deriveFont(Font.BOLD,18f));bottom.add(state);
        evidence.setEditable(false);evidence.setWrapStyleWord(true);evidence.setLineWrap(true);
        bottom.add(new JScrollPane(evidence));verified.setOpaque(false);bottom.add(verified);
        JPanel actions=strip();
        actions.add(action("recovery.scan","Check my operations","核对本人的操作",()->scan(false)));
        retry=action("recovery.retry","Post using original details","按原内容补记",this::retry);actions.add(retry);
        resume=action("recovery.resume","Review and preview again","核对并重新预览",this::resume);actions.add(resume);
        bottom.add(actions);surface.add(bottom,BorderLayout.SOUTH);add(surface,BorderLayout.CENTER);
        verified.addActionListener(e->buttons());
        ui.language(()->{kind.repaint();verified.setText(ui.t("I checked what the customer paid or received and the original details.",
                "我已核对顾客实际交款或收款情况及原始内容。"));renderList();render();});
    }
    private String kindName(String k){return "SALE_CONFIRM".equals(k)?ui.t("Sale","销售"):ui.t("After-sales","售后");}
    private String name(String s){return switch(s){
        case "POSTED"->ui.t("Posted","已入账");case "UNPOSTED"->ui.t("This transaction has not been posted","本笔尚未入账");
        case "NO_INTENT"->ui.t("No local posting for this document. Check whether the customer has paid.","该单暂无本地入账记录，请核对顾客是否已交款。");
        case "SUPERSEDED"->ui.t("Replaced by revised details","原办理已被修订");
        default->ui.t("Posting result awaiting confirmation","入账结果待确认");};}
    void scan(boolean automatic){
        try{
            list=ui.finance.scan(ui.session());ui.resolution("SCAN",false);
            for(var c:list)ui.resolution(c.target(),c.state().equals("PENDING"));
            renderList();
            var focus=list.stream().filter(c->c.state().equals("PENDING")).findFirst()
                    .or(()->list.stream().filter(c->c.state().equals("UNPOSTED")).findFirst())
                    .or(()->list.stream().filter(c->c.state().equals("NO_INTENT")).findFirst())
                    .orElse(list.isEmpty()?null:list.get(list.size()-1));
            if(focus!=null){
                select(focus);
                if(!automatic||!focus.state().equals("POSTED"))ui.showPage("recovery");
                else ui.message("Payment checked · "+ui.store().publicNumber(focus.target()),"收退款已核对 · "+ui.store().publicNumber(focus.target()));
            }
        }catch(RuntimeException unavailable){
            ui.resolution("SCAN",true);current=null;render();ui.showPage("recovery");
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
        ui.resolution(found.target(),found.state().equals("PENDING"));select(found);
    }
    private void select(Finance.Check c){
        if("POSTED".equals(c.state()))ui.posted(c);
        current=c;verified.setSelected(false);kind.setSelectedItem(c.kind());target.setText(ui.store().publicNumber(c.target()));render();
    }
    private void renderList(){
        var data=new ArrayList<Object[]>();for(var c:list)data.add(new Object[]{ui.store().publicNumber(c.target()),kindName(c.kind()),name(c.state())});
        rows(checks,data);
    }
    private void buttons(){
        boolean original=current!=null&&current.state().equals("UNPOSTED");
        boolean editable=original||(current!=null&&current.state().equals("NO_INTENT"));
        verified.setVisible(editable);retry.setVisible(original);retry.setEnabled(original&&verified.isSelected());
        resume.setVisible(editable);resume.setEnabled(editable&&verified.isSelected());
    }
    private void render(){
        if(retry==null)return;buttons();
        if(current==null){state.setText(" ");evidence.setText("");return;}
        state.setText(name(current.state()));state.setForeground(current.state().equals("PENDING")?ERROR:GREEN);
        var b=new StringBuilder();
        b.append(ui.t("Receipt   ","单号   ")).append(ui.store().publicNumber(current.target())).append("    ·    ").append(ui.t("Handled by ","经办人 ")).append(ui.actor().id()).append('\n');
        try{
            if(current.state().equals("POSTED")){
                JsonNode data=Store.JSON.readTree(current.summary());BigDecimal amount=data.path("amount").decimalValue();
                b.append(amount.signum()>0?ui.t("Collected","收款"):amount.signum()<0?ui.t("Refunded","退款"):ui.t("Zero difference","零差额"))
                        .append("   ¥ ").append(money(amount.abs())).append('\n');
                for(JsonNode v:data.path("dispositions"))b.append(ui.t("Returned item disposition   ","交回品去向   ")).append(v.asText()).append('\n');
            }else if(current.state().equals("UNPOSTED")){
                JsonNode input=Store.JSON.readTree(current.input()).path("input");
                if(current.kind().equals("SALE_CONFIRM")){
                    var sale=Store.JSON.treeToValue(input,Sales.ConfirmInput.class);
                    var quote=ui.sales.quote(ui.session(),sale.items());
                    if(quote.basis().equals(sale.basis()))b.append(ui.t("Amount to check   ¥ ","待核对收款   ¥ ")).append(money(quote.paid())).append('\n');
                }else{
                    var request=Store.JSON.treeToValue(input,AfterSale.ConfirmInput.class);
                    var quote=ui.after.preview(ui.session(),request.target(),request.version(),request.input());
                    if(quote.basis().equals(request.basis()))b.append(quote.net().signum()<0?ui.t("Refund to check   ¥ ","待核对退款   ¥ "):
                            ui.t("Payment to check   ¥ ","待核对收款   ¥ ")).append(money(quote.net().abs())).append('\n');
                }
                for(JsonNode line:input.path("items"))b.append(line.path("barcode").asText()).append(" × ").append(line.path("quantity")).append('\n');
                for(JsonNode line:input.path("input").path("surrenders"))b.append(ui.t("Original line ","原销售行 ")).append(ui.store().publicNumber(line.path("originalLineId").asText())).append(" × ").append(line.path("quantity"))
                        .append("   ").append(line.path("reason").asText()).append("   ").append(line.path("disposition").asText()).append('\n');
                for(JsonNode line:input.path("input").path("outgoing"))b.append(ui.t("Replacement ","替代品 ")).append(line.path("barcode").asText())
                        .append(" × ").append(line.path("quantity")).append('\n');
            }else if(current.state().equals("SUPERSEDED"))b.append(ui.t("The details were revised. Select the current payment for this receipt.","这笔业务已按修改后的内容办理，请查看此单最新的收退款结果。"));
        }catch(Exception problem){b.append(ui.t("Unable to display original details.","无法显示原始详情。"));}
        evidence.setText(b.toString());evidence.setCaretPosition(0);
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
