package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.math.BigDecimal;
import java.util.List;
import javax.swing.*;

/** Role-specific inventory workbench. Forms keep their model across language changes. */
final class InventoryPanel extends JPanel {
    private final Desktop ui;
    private final JTabbedPane tabs=DeskForm.named(new JTabbedPane(),"inventory.tabs");
    private final ReceiptPage receipts;
    private final LossPage loss;
    private final ReversePage reverse;
    InventoryPanel(Desktop ui) {
        super(new BorderLayout());this.ui=ui;tabs.setTabLayoutPolicy(JTabbedPane.SCROLL_TAB_LAYOUT);add(tabs);
        receipts=new ReceiptPage(ui);addPage("Goods receipts","收货",receipts);
        addPage("Shelf & opening stock","上架与期初",new StockPage(ui));
        if(!ui.actor().role().equals("CLERK")){
            addPage("Products","商品",new ProductPage(ui));
            loss=new LossPage(ui);addPage("Loss & disposition","报损与处置",loss);
            reverse=new ReversePage(ui);addPage("Whole reversal","整单冲销",reverse);
        }else{loss=null;reverse=null;}
    }
    private void addPage(String en,String zh,JComponent page) {
        int i=tabs.getTabCount();tabs.addTab(en,page);ui.language(()->tabs.setTitleAt(i,ui.t(en,zh)));
    }
    void endSession(){receipts.endSession();}
    void openDocumentAction(String document,boolean correction){
        if(correction&&loss!=null){tabs.setSelectedComponent(loss);loss.load(document);}
        if(!correction&&reverse!=null){tabs.setSelectedComponent(reverse);reverse.load(document);}
    }

    static DefaultListCellRenderer renderer(Desktop desktop){return new DefaultListCellRenderer(){
        @Override public Component getListCellRendererComponent(JList<?> l,Object v,int i,boolean selected,boolean focus){
            super.getListCellRendererComponent(l,v,i,selected,focus);
            if(v!=null)setText(status(desktop,v.toString()));return this;}
    };}
    static String status(Desktop ui,String value){return switch(value){
        case "OPENING"->ui.t("Opening stock","期初登记");case "TRANSFER"->ui.t("Transfer to shelf","上架");
        case "DRAFT"->ui.t("My drafts","我的草稿");case "NEEDS_CORRECTION"->ui.t("Needs correction","待补正");
        case "PENDING_REVIEW"->ui.t("Pending review","待审核");case "APPROVED"->ui.t("Received into warehouse","已审核入仓");case "VOIDED"->ui.t("Reversed","已冲销");
        case "W"->ui.t("Warehouse","在仓");case "S"->ui.t("Shelf","在架");case "clerk.a"->ui.t("Clerk A","店员 A");case "clerk.b"->ui.t("Clerk B","店员 B");case "manager.demo"->ui.t("Store manager","店长");case "admin.demo"->ui.t("Administrator","管理员");
        case "REGISTRAR"->ui.t("Original registrar","原登记人");default->value;};}
    private static final class ReversePage extends DeskForm {
        final JTextField original=field("reverse.document",27),reason=field("reverse.reason",28);final JTextArea details=named(new JTextArea(),"reverse.details");
        final Reversal service;Reversal.Plan plan;
        ReversePage(Desktop ui){super(ui,"Whole-document reversal","授权整单冲销");service=new Reversal(ui.store());
            InventoryFormBody b=new InventoryFormBody();JPanel fields=b.fields;fields.add(entry("Original document","原单号",original));fields.add(entry("Reason for reversal","冲销原因",reason));b.add(fields);
            JPanel buttons=strip();buttons.add(action("reverse.preview","Preview all effects","预览整单影响",this::preview));
            buttons.add(action("reverse.confirm","Authorize whole reversal","授权并确认整单冲销",this::post));buttons.add(action("reverse.cancel","Cancel preview","取消预览",this::clearPlan));b.add(buttons);
            details.setEditable(false);details.setLineWrap(true);details.setWrapStyleWord(true);b.add(details);clearPlan();
            watch(original,this::clearPlan);scrollContent(this,b);ui.language(this::render);}
        void clearPlan(){plan=null;InventoryFormBody.showResult(details,"");}
        void load(String doc){original.setText(ui.number(doc));preview();}
        void preview(){clearPlan();plan=service.preview(ui.session(),ui.store().internalNumber(original.getText().trim()));render();details.setVisible(true);}
        void render(){if(plan==null)return;StringBuilder t=new StringBuilder(ui.number(plan.document())+"\n");
            for(var m:plan.stock())t.append(m.get("BARCODE")).append("  ").append(status(ui,(String)m.get("POSITION"))).append("  ").append(m.get("QUANTITY_DELTA")).append(" → ").append(-((Number)m.get("QUANTITY_DELTA")).longValue()).append('\n');
            for(var m:plan.money())t.append(ui.t("Money","款项")).append("   ").append(m.get("AMOUNT_SIGNED")).append(" → ").append(((BigDecimal)m.get("AMOUNT_SIGNED")).negate()).append('\n');
            for(var a:plan.allocations())t.append(ui.t("Release entitlement","释放额度")).append("   ").append(ui.number((String)a.get("ORIGINAL_SALE_LINE_ID"))).append("   ").append(a.get("QUANTITY")).append(" · ").append(a.get("AMOUNT")).append('\n');
            if(!plan.blockers().isEmpty())t.append(ui.t("Whole reversal blocked","整单冲销受阻")).append("\n").append(String.join("\n",plan.obstacles().stream().map(o->o.describe(ui.isChinese(),ui::number)).toList()));details.setText(t.toString());}
        void post(){if(plan==null||!plan.document().equals(ui.store().internalNumber(original.getText().trim())))throw new IllegalArgumentException("Preview the original document / 请先预览原单");
            String id=ui.store().number("REV");service.confirm(ui.session(),Store.key(),id,plan.document(),plan.version(),reason.getText());String display=ui.number(id);ui.numberedMessage("Reversed · ","已整单冲销 · ",display);details.append("\n"+display);plan=null;}
    }
    private static final class LossPage extends DeskForm {
        final JTextField code=field("loss.barcode",15),qty=field("loss.quantity",6),why=field("loss.reason",20),
                dest=field("loss.disposition",18),id=field("loss.document",16);
        final JComboBox<String> pos=named(new JComboBox<>(new String[]{"W","S"}),"loss.position");
        final DocumentPicker recent;
        final JCheckBox pending=named(new JCheckBox(),"loss.pending");
        final JTextArea info=named(new JTextArea(),"loss.result");
        final JButton open,newLoss,preview,confirm,dispose,lookup;
        final Loss service;
        final RegistrationReview registration;
        final boolean manager;
        Loss.Facts opened;
        String openedNumber;
        Object previewed;

        LossPage(Desktop ui){
            super(ui,"Stock loss and disposition","报损与处置");
            service=new Loss(ui.store());manager=ui.actor().role().equals("MANAGER");
            recent=new DocumentPicker(ui,"loss.recent",255);
            registration=new RegistrationReview(ui,StockRegistrations.Kind.LOSS_RECORD,recent,this::showRegistration);
            recent.source(registration::choices);
            pos.setRenderer(renderer(ui));
            InventoryFormBody body=new InventoryFormBody();
            JPanel fields=body.fields,search=strip();
            search.add(entry("Find loss by number","按号查找报损单",id));
            pageTitle.setName("loss.current");
            search.add(open=action("loss.open","Open registration","读取登记",this::openTyped));
            newLoss=action("loss.new","New loss","新登记",this::newRegistration);
            if(manager)search.add(newLoss);
            body.add(search);
            fields.add(entry("Product barcode","商品条码",code));fields.add(entry("Loss position","报损位置",pos));
            fields.add(entry("Units","数量",qty));fields.add(entry("Reason","原因",why));
            fields.add(entry("Disposition","实际去向",dest));fields.add(entry("Pending disposal","待处置",pending));
            body.add(fields);
            JPanel actions=strip();
            actions.add(preview=action("loss.preview","Preview","预览",this::preview));
            actions.add(confirm=action("loss.confirm","Confirm registration / correction","确认登记或修正",this::post));
            dispose=action("loss.dispose","Record disposition","记录处置",this::dispose);
            if(manager)actions.add(dispose);
            body.add(actions);
            info.setEditable(false);info.setLineWrap(true);info.setWrapStyleWord(true);info.setOpaque(false);info.setVisible(false);body.add(info);
            lookup=action("loss.lookup","Check original result","查询原办理结果",registration::lookup);
            if(manager){
                JPanel recovery=strip();
                recovery.add(entry("My recent losses","本人最近报损",recent));recovery.add(lookup);body.add(recovery);
                registration.restoreLatest();
            }
            for(var field:List.of(code,qty,why,dest))watch(field,this::inputChanged);
            pos.addActionListener(e->inputChanged());pending.addActionListener(e->inputChanged());
            scrollContent(this,body);
            ui.language(()->{
                if(opened!=null&&id.getText().equals(openedNumber)){openedNumber=ui.number(opened.loss());id.setText(openedNumber);}
                if(!registration.drafting()){
                    if(DocumentNumbers.canonical(id.getText())!=null)id.setText(registration.displayedTarget());
                    InventoryFormBody.showResult(info,registration.details());
                }
                pos.repaint();controls();
            });
        }
        void inputChanged(){
            if(previewed!=null&&registration.drafting()){
                previewed=null;InventoryFormBody.showResult(info,opened==null?"":opened.reason());controls();
            }
        }
        void newRegistration(){
            if(registration.pending()||registration.retryable())return;
            registration.newEntry();opened=null;previewed=null;id.setText("");InventoryFormBody.showResult(info,"");controls();code.requestFocusInWindow();
        }
        void showRegistration(){
            var op=registration.operation();
            if(!registration.drafting())opened=null;
            id.setText(registration.displayedTarget());
            if(op!=null){
                var f=op.loss();
                code.setText(f.barcode());pos.setSelectedItem(f.position());qty.setText(""+f.quantity());
                why.setText(f.reason());dest.setText(f.disposition());pending.setSelected(f.pending());
            }
            InventoryFormBody.showResult(info,registration.details());controls();
            if(registration.sending()&&isShowing())paintImmediately(getVisibleRect());
        }
        void controls(){
            String active=activeNumber();
            pageTitle.setText(ui.t("Stock loss and disposition","报损与处置")+(active.isEmpty()?"":" · "+active));
            boolean reviewing=!registration.drafting(),locked=registration.pending()||registration.retryable();
            boolean input=!reviewing&&(!manager||opened==null);
            // A confirmed pending loss can go straight to disposition at its displayed version.
            boolean canDispose=opened!=null?"PENDING".equals(opened.state()):
                    registration.posted()&&registration.operation().loss().pending();
            id.setEnabled(!locked);open.setEnabled(!locked);newLoss.setEnabled(!locked);
            recent.setEnabled(!locked);lookup.setEnabled(!registration.sending());
            code.setEnabled(input&&manager);pos.setEnabled(input);qty.setEnabled(input);why.setEnabled(input);
            dest.setEnabled(input||manager&&canDispose);pending.setEnabled(input&&manager);
            preview.setEnabled(input);dispose.setEnabled(manager&&canDispose);
            confirm.setEnabled(reviewing?!registration.sending():previewed!=null);
            confirm.setText(reviewing?registration.actionLabel():manager?ui.t("Confirm loss","确认报损"):ui.t("Confirm correction","确认修正"));
        }
        String activeNumber(){return opened==null?registration.displayedTarget():openedNumber;}
        void openTyped(){
            try{
                load(id.getText().trim());
            }catch(RuntimeException unavailable){
                String active=activeNumber();
                id.setText(active);
                var error=ui.operatorError(unavailable,"Could not open that loss.","未能打开该报损单。");
                if(active.isEmpty())ui.message(error[0],error[1]);
                else ui.numberedMessage(error[0]+" · Current loss number: ",error[1]+" · 当前报损单号：",active);
            }
        }
        void load(String key){
            if(registration.pending()||registration.retryable()){
                ui.message("First check your original registration.","请先核对本人的原登记。");return;
            }
            var facts=service.open(ui.session(),ui.store().internalNumber(key));
            openedNumber=ui.number(facts.loss());
            registration.newEntry();opened=facts;previewed=null;id.setText(openedNumber);
            code.setText(facts.barcode());pos.setSelectedItem(facts.position());qty.setText(""+facts.quantity());
            why.setText("");dest.setText(facts.disposition());pending.setSelected(facts.state().equals("PENDING"));
            InventoryFormBody.showResult(info,facts.reason());controls();
        }
        void dispose(){
            String loss=opened!=null?opened.loss():registration.operation().target();
            long version=opened!=null?opened.version():1;
            service.dispose(ui.session(),Store.key(),loss,version,dest.getText());load(loss);ui.message("Disposition recorded","已记录处置");
        }
        Object form(){
            if(!manager){
                if(opened==null)throw new IllegalArgumentException("Open an original loss first / 请先打开原报损单");
                return new Loss.Correction(opened.loss(),opened.version(),(String)pos.getSelectedItem(),
                        Integer.parseInt(qty.getText().trim()),why.getText(),dest.getText());
            }
            if(opened!=null)throw new IllegalArgumentException("Choose New loss to start another registration / 请点击新登记办理下一笔");
            return new Loss.Form(code.getText().trim(),(String)pos.getSelectedItem(),quantity(qty.getText()),why.getText(),dest.getText(),pending.isSelected());
        }
        void preview(){
            previewed=null;InventoryFormBody.showResult(info,"");controls();
            Object input=form();var d=input instanceof Loss.Form f?service.preview(ui.session(),f):service.previewCorrection(ui.session(),(Loss.Correction)input);
            InventoryFormBody.showResult(info,d.barcode()+"    W → "+d.warehouseAfter()+"    S → "+d.shelfAfter());previewed=input;controls();
        }
        void post(){
            if(registration.pending()||registration.posted()){registration.lookup();return;}
            if(registration.retryable()){registration.submit(registration.operation());return;}
            Object f=form();
            if(!f.equals(previewed))throw new IllegalArgumentException("Preview the current facts / 请先预览当前资料");
            if(f instanceof Loss.Form original){
                registration.submit(StockRegistrations.loss(ui.store().number("LOSS"),Store.key(),original));
            }else{
                String doc=ui.store().number("CORR");
                service.correct(ui.session(),Store.key(),doc,(Loss.Correction)f);load(opened.loss());ui.numberedMessage("Posted · ","已入账 · ",ui.number(doc));
            }
        }
    }
}
