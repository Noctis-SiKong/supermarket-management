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

    private static final class ProductPage extends DeskForm {
        final JTextField barcode=field("product.barcode",14),name=field("product.name",22),unit=field("product.unit",7),
                price=field("product.price",8),zero=field("product.zeroNote",20),search=field("product.search",15);
        final JTextField enName=field("product.enName",18),enUnit=field("product.enUnit",8),zhName=field("product.zhName",18),zhUnit=field("product.zhUnit",8);
        final JTable products;long expected;String editing;
        ProductPage(Desktop ui){
            super(ui,"Product catalog","商品目录");
            InventoryFormBody body=new InventoryFormBody(); JPanel tools=strip();
            tools.add(entry("Brand, product or barcode","品牌、品名或条码",search));
            tools.add(action("product.find","Find products","查找商品",this::find));tools.add(action("product.load","View current values","查看当前值",this::load));
            tools.add(action("product.new","Add product","新增商品",this::clear));tools.add(action("product.movements","Product movements","商品流水",this::trace));body.add(tools);
            String[] headings={"Barcode","Product","Unit","Price","Warehouse W","Shelf S"};
            String[] translated={"条码","商品","单位","售价","在仓 W","在架 S"};
            products=table("product.results",headings,translated);
            new ProductNameCells(products,1);
            int[] widths={145,310,70,80,110,90};
            FontMetrics headerFont=products.getTableHeader().getFontMetrics(products.getTableHeader().getFont());
            for(int i=0;i<widths.length;i++){
                var column=products.getColumnModel().getColumn(i);
                column.setPreferredWidth(widths[i]);
                column.setMinWidth(Math.max(headerFont.stringWidth(headings[i]),headerFont.stringWidth(translated[i]))+22);
            }
            products.getColumnModel().getColumn(0).setMinWidth(products.getFontMetrics(products.getFont()).stringWidth("00000000000000")+14);
            var sp=new JScrollPane(products);
            sp.setPreferredSize(new Dimension(450,150));sp.setMaximumSize(new Dimension(Integer.MAX_VALUE,150));body.add(sp);
            JPanel fields=body.fields;
            fields.add(entry("Barcode","条码",barcode));fields.add(entry("Brand and product name","品牌及品名",name));
            fields.add(entry("Original package unit","包装单位原文",unit));fields.add(entry("Selling price (CNY)","售价（元）",price));fields.add(entry("Zero-price explanation","零价说明",zero));
            body.add(fields);JPanel languages=body.fieldCard();
            languages.add(entry("English brand and product name","英文品牌及品名",enName));languages.add(entry("English unit","英文包装单位",enUnit));
            languages.add(entry("Chinese brand and product name","中文品牌及品名",zhName));languages.add(entry("Chinese unit","中文包装单位",zhUnit));
            languages.setVisible(false);JPanel options=strip();options.add(action("product.translations","Name and unit translations","商品名与单位译名",()->{languages.setVisible(!languages.isVisible());revalidate();}));body.add(options);body.add(languages);JPanel actions=strip();
            actions.add(action("product.save","Save product","保存商品",this::save));
            actions.add(action("product.cancel","Cancel edit","取消编辑",()->{if(ui.confirm("Discard unsaved changes?","放弃未保存的修改？"))clear();}));body.add(actions);
            scrollContent(this,body);ui.language(this::find);
        }
        void find(){rows(products,ui.inventory.products(ui.session(),search.getText()).stream().map(p->new Object[]{p.barcode(),p.displayName(ui.isChinese()),p.displayUnit(ui.isChinese()),money(p.price()),p.warehouse(),p.shelf()}).toList());}
        void trace(){String code=products.getSelectedRow()<0?barcode.getText().trim():products.getValueAt(products.getSelectedRow(),0).toString(); ui.showMovements(code);}
        void clear(){expected=0;editing=null;barcode.setEditable(true);for(var f:List.of(barcode,name,unit,price,zero,enName,enUnit,zhName,zhUnit))f.setText("");}
        void load(){
            String code=products.getSelectedRow()<0?barcode.getText().trim():products.getValueAt(products.getSelectedRow(),0).toString();
            var p=ui.inventory.products(ui.session(),code).stream().filter(v->v.barcode().equals(code)).findFirst().orElseThrow(()->new IllegalArgumentException("Select a product / 请选择商品"));
            editing=p.barcode();expected=p.version();barcode.setText(p.barcode());barcode.setEditable(false);name.setText(p.name());unit.setText(p.unit());price.setText(money(p.price()));zero.setText(p.zeroNote());
            enName.setText(p.enName());enUnit.setText(p.enUnit());zhName.setText(p.zhName());zhUnit.setText(p.zhUnit());
        }
        void save(){
            BigDecimal amount;try{amount=new BigDecimal(price.getText().trim());}catch(Exception e){throw new IllegalArgumentException("Enter a valid price / 请输入有效售价");}
            var f=new Inventory.ProductEdit(barcode.getText().trim(),name.getText(),unit.getText(),amount,zero.getText(),expected,enName.getText(),enUnit.getText(),zhName.getText(),zhUnit.getText());
            ui.inventory.saveProduct(ui.session(),Store.key(),f);editing=f.barcode();barcode.setEditable(false);expected++;search.setText(f.barcode());find();
            ui.message("Product saved · "+editing,"商品已保存 · "+editing);
        }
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
            String id=ui.store().number("REV");service.confirm(ui.session(),Store.key(),id,plan.document(),plan.version(),reason.getText());String display=ui.number(id);ui.message("Reversed · "+display,"已整单冲销 · "+display);details.append("\n"+display);plan=null;}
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
                ui.message(error[0]+(active.isEmpty()?"":" · Current loss number: "+active),
                        error[1]+(active.isEmpty()?"":" · 当前报损单号："+active));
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
                service.correct(ui.session(),Store.key(),doc,(Loss.Correction)f);load(opened.loss());ui.message("Posted · "+ui.number(doc),"已入账 · "+ui.number(doc));
            }
        }
    }
}
