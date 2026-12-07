package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.List;
import javax.swing.*;
import nz.ac.aut.pdc.supermarket.promotion.Promotion;

final class PromotionPage extends DeskForm {
    private final JTextField id=field("offer.id",14), start=field("offer.start",10), end=field("offer.end",10),
            percent=field("offer.percent",6), threshold=field("offer.threshold",8), reduction=field("offer.reduction",8),
            priority=field("offer.priority",5);
    private final PromotionScopePicker scope;
    private final JComboBox<Promotion.Kind> type=named(new JComboBox<>(Promotion.Kind.values()),"offer.kind");
    private final JLabel current=named(new JLabel(),"offer.editorState");
    private final JLabel firstStep=named(new JLabel(),"offer.firstStep");
    private final JTable offers;
    private final JPanel parameters=new JPanel(new CardLayout());
    private List<Sales.Offer> saved=List.of();
    private boolean refreshing;
    private boolean creating;
    private List<?> loadedFields=List.of();
    private long version;

    PromotionPage(Desktop ui) {
        super(ui,"Promotions","促销活动");
        scope=new PromotionScopePicker(this);
        offers=table("offer.list",new String[]{"Promotion","Offer","Ends","Status"},new String[]{"活动","优惠内容","结束日期","活动状态"});
        offers.getColumnModel().getColumn(0).setPreferredWidth(125);
        offers.getColumnModel().getColumn(1).setPreferredWidth(150);
        offers.getColumnModel().getColumn(2).setPreferredWidth(90);

        var list=card(new BorderLayout(0,10));
        var tools=transparent(new BorderLayout(10,0));
        JLabel heading=ui.label("Saved promotions","已保存的活动");
        heading.setFont(heading.getFont().deriveFont(Font.BOLD,16f));
        tools.add(heading,BorderLayout.CENTER);
        tools.add(action("offer.new","New promotion","新增活动",this::newPromotion),BorderLayout.EAST);
        list.add(tools,BorderLayout.NORTH);
        list.add(new JScrollPane(offers),BorderLayout.CENTER);

        type.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> l,Object v,int i,boolean selected,boolean focus) {
                super.getListCellRendererComponent(l,v,i,selected,focus);
                setText(v==Promotion.Kind.PERCENT?PromotionPage.this.ui.t("Pay a percentage","折扣"):PromotionPage.this.ui.t("Spend and save","满减"));
                return this;
            }
        });
        type.addActionListener(e->showParameters());
        offers.getSelectionModel().addListSelectionListener(e->{
            int row=offers.getSelectedRow();
            if(!e.getValueIsAdjusting() && !refreshing && row>=0) {
                id.setText(saved.get(offers.convertRowIndexToModel(row)).promotion().promotionId());
                load();
            }
        });
        add(new ListDetailPane(list,editor()),BorderLayout.CENTER);
        ui.language(()->{type.repaint();labelEditor();renderList();});
        reset();
    }

    private static JPanel transparent(LayoutManager layout) {
        var panel=new JPanel(layout);
        panel.setOpaque(false);
        return panel;
    }
    private static JPanel pair(JComponent first,JComponent second) {
        var pair=transparent(new GridLayout(1,2,12,0));
        pair.add(first);pair.add(second);
        return pair;
    }
    private JPanel editor() {
        var panel=card(new BorderLayout(0,12));
        current.setFont(current.getFont().deriveFont(Font.BOLD,18f));
        var heading=stack();
        current.setAlignmentX(LEFT_ALIGNMENT);
        firstStep.setAlignmentX(LEFT_ALIGNMENT);
        firstStep.setForeground(MUTED);
        heading.add(current);
        heading.add(firstStep);
        panel.add(heading,BorderLayout.NORTH);
        var fields=transparent(new GridBagLayout());
        var constraints=new GridBagConstraints();
        constraints.gridx=0;constraints.gridy=0;constraints.weightx=1;constraints.fill=GridBagConstraints.HORIZONTAL;
        constraints.anchor=GridBagConstraints.NORTHWEST;constraints.insets=new Insets(0,0,12,0);

        var lookup=transparent(new BorderLayout(8,0));
        lookup.add(id,BorderLayout.CENTER);
        lookup.add(action("offer.load","Load current","读取当前活动",this::load),BorderLayout.EAST);
        fields.add(entry("Promotion code","活动编号",lookup),constraints);
        constraints.gridy++;
        fields.add(pair(entry("Start date · YYYY-MM-DD","开始日期 · 年-月-日",start),
                entry("End date · YYYY-MM-DD","结束日期 · 年-月-日",end)),constraints);
        constraints.gridy++;
        fields.add(pair(entry("Offer type","优惠方式",type),entry("Priority (optional)","优先级（选填）",priority)),constraints);
        parameters.setOpaque(false);
        parameters.add(entry("Percentage to pay (%)","支付比例（%）",percent),"percentage");
        parameters.add(pair(entry("Spend at least (¥)","消费满（元）",threshold),entry("Save (¥)","减免（元）",reduction)),"reduction");
        constraints.gridy++;fields.add(parameters,constraints);
        constraints.gridy++;fields.add(scope,constraints);
        constraints.gridy++;constraints.weighty=1;fields.add(Box.createGlue(),constraints);
        var scroll=new JScrollPane(fields,JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createEmptyBorder());scroll.setOpaque(false);scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        panel.add(scroll,BorderLayout.CENTER);

        var buttons=transparent(new FlowLayout(FlowLayout.TRAILING,8,0));
        buttons.add(action("offer.cancel","Discard changes","放弃修改",()->{
            if(ui.confirm("Discard unsaved promotion changes?","放弃尚未保存的活动修改？")){
                if(version==0)reset();else load();
            }
        }));
        JButton save=action("offer.save","Save promotion","保存活动",this::save);primary(save);buttons.add(save);
        panel.add(buttons,BorderLayout.SOUTH);
        return panel;
    }
    private void labelEditor() {
        if (creating) current.setText(ui.t("New promotion · Unsaved","正在新建活动 · 尚未保存"));
        else current.setText(version==0?ui.t("New promotion","新建活动"):ui.t("Edit promotion","编辑活动"));
        firstStep.setText(ui.t("Start with a promotion code.","请先填写活动编号。"));
        firstStep.setVisible(creating);
    }
    private List<?> fields() {
        return List.of(id.getText(),start.getText(),end.getText(),type.getSelectedItem(),percent.getText(),
                threshold.getText(),reduction.getText(),priority.getText(),scope.fields());
    }
    private void newPromotion() {
        if (!fields().equals(loadedFields)) {
            String[] choices={ui.t("Discard changes","放弃修改"),ui.t("Keep editing","继续编辑")};
            int choice=JOptionPane.showOptionDialog(this,ui.t("Discard these changes and start a new promotion?",
                    "放弃当前修改并新建活动？"),ui.t("New promotion","新增活动"),
                    JOptionPane.YES_NO_OPTION,JOptionPane.QUESTION_MESSAGE,null,choices,choices[1]);
            if (choice!=0) return;
        }
        reset();
        creating=true;
        labelEditor();
        id.requestFocusInWindow();
    }
    private void showParameters() {
        boolean percentage=type.getSelectedItem()==Promotion.Kind.PERCENT;
        ((CardLayout)parameters.getLayout()).show(parameters,percentage?"percentage":"reduction");
    }
    private void renderList() {
        refreshing=true;
        try{
            var data=new ArrayList<Object[]>();
            var today=ui.store().now().atZone(ZoneId.of("Asia/Shanghai")).toLocalDate();
            for(var offer:saved){
                var p=offer.promotion();
                String text;
                if(p.kind()==Promotion.Kind.PERCENT)text=ui.t("Pay ","支付 ")+p.payPercent().stripTrailingZeros().toPlainString()+"%";
                else {
                    String threshold=p.threshold().stripTrailingZeros().toPlainString(),reduction=p.reduction().stripTrailingZeros().toPlainString();
                    text=ui.t("¥"+reduction+" off ¥"+threshold,"满 ¥"+threshold+" 减 ¥"+reduction);
                }
                String status=today.isBefore(LocalDate.parse(p.startsOn()))?ui.t("Upcoming","未开始"):
                        today.isAfter(LocalDate.parse(p.endsOn()))?ui.t("Ended","已结束"):ui.t("Active","进行中");
                data.add(new Object[]{p.promotionId(),text,p.endsOn(),status});
            }
            rows(offers,data);
            if(version>0)for(int i=0;i<saved.size();i++)
                if(saved.get(i).promotion().promotionId().equals(id.getText())){
                    offers.setRowSelectionInterval(i,i);
                    offers.scrollRectToVisible(offers.getCellRect(i,0,true));
                }
        }finally{refreshing=false;}
    }
    private void refresh() {saved=ui.sales.promotions(ui.session());renderList();}
    private void reset() {
        creating=false;
        version=0;id.setEditable(true);id.setText("");start.setText(ui.store().now().atZone(ZoneId.of("Asia/Shanghai")).toLocalDate().toString());
        end.setText(start.getText());percent.setText("90");threshold.setText("");reduction.setText("");priority.setText("");scope.load(null);
        type.setSelectedItem(Promotion.Kind.PERCENT);labelEditor();showParameters();refresh();loadedFields=fields();
    }
    private void load() {
        var o=ui.sales.promotion(ui.session(),id.getText().trim());var p=o.promotion();version=o.version();
        creating=false;
        id.setText(p.promotionId());id.setEditable(false);type.setSelectedItem(p.kind());
        start.setText(p.startsOn());end.setText(p.endsOn());percent.setText(p.payPercent()==null?"":p.payPercent().toPlainString());
        threshold.setText(p.threshold()==null?"":money(p.threshold()));reduction.setText(p.reduction()==null?"":money(p.reduction()));
        priority.setText(p.priority()==null?"":p.priority().toString());scope.load(p);
        labelEditor();showParameters();refresh();loadedFields=fields();
    }
    private void save() {
        Promotion.Kind kind=(Promotion.Kind)type.getSelectedItem();
        Set<String> products=scope.barcodes();
        var dynamic=scope.dynamicScope();
        if(dynamic==null && products.isEmpty())throw new IllegalArgumentException("Select at least one product / 请至少勾选一种适用商品");
        Promotion p;
        try{
            p=new Promotion(id.getText().trim(),kind,kind==Promotion.Kind.PERCENT?new BigDecimal(percent.getText().trim()):null,
                    kind==Promotion.Kind.REDUCTION?new BigDecimal(threshold.getText().trim()):null,
                    kind==Promotion.Kind.REDUCTION?new BigDecimal(reduction.getText().trim()):null,
                    priority.getText().isBlank()?null:Integer.valueOf(priority.getText().trim()),start.getText().trim(),end.getText().trim(),products,dynamic);
        }catch(RuntimeException invalid){throw new IllegalArgumentException("Check the promotion ID, dates, discount and eligible products. / 请核对活动编号、日期、折扣和适用商品。",invalid);}
        ui.sales.savePromotion(ui.session(),p,version,Store.key());load();
        ui.message("Promotion saved · "+p.promotionId(),"活动已保存 · "+p.promotionId());
    }
}
