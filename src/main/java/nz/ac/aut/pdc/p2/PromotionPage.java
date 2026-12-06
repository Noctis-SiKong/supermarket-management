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
    private final JTextField id=field("offer.id",18), start=field("offer.start",10), end=field("offer.end",10),
            percent=field("offer.percent",6), threshold=field("offer.threshold",8), reduction=field("offer.reduction",8),
            priority=field("offer.priority",5), scope=field("offer.scope",36);
    private final JComboBox<Promotion.Kind> type=named(new JComboBox<>(Promotion.Kind.values()),"offer.kind");
    private final JLabel current=new JLabel();
    private final JTable offers;
    private long version;

    PromotionPage(Desktop ui){
        super(ui,"Promotions","促销活动");
        JPanel shell=card(new BorderLayout(8,8));
        offers=table("offer.list",new String[]{"Promotion","Offer type","Valid from","Through","Eligible barcodes"},
                new String[]{"活动","优惠方式","开始日期","结束日期","适用商品条码"});
        shell.add(new JScrollPane(offers),BorderLayout.CENTER);
        JPanel edit=stack(), select=strip(), dates=strip(), terms=strip(), products=strip(), buttons=strip();
        select.add(entry("Promotion ID","活动编号",id)); select.add(action("offer.load","View current values","查看当前值",this::load));
        select.add(action("offer.new","New promotion","新增活动",this::reset));select.add(current);
        dates.add(entry("Start date (YYYY-MM-DD)","开始日期（年-月-日）",start));dates.add(entry("End date (inclusive)","结束日期（含当日）",end));
        dates.add(entry("Priority (optional)","优先级（选填）",priority));
        type.setRenderer(new DefaultListCellRenderer(){
            @Override public Component getListCellRendererComponent(JList<?> l,Object v,int i,boolean selected,boolean focus){
                JLabel r=(JLabel)super.getListCellRendererComponent(l,v,i,selected,focus);
                r.setText(v==Promotion.Kind.PERCENT?PromotionPage.this.ui.t("Percentage payable","折扣"):PromotionPage.this.ui.t("Threshold reduction","满减"));return r;
            }
        });
        terms.add(entry("Offer type","类型",type));terms.add(entry("Pay (%)","支付比例（%）",percent));
        terms.add(entry("Threshold (¥)","门槛（元）",threshold));terms.add(entry("Reduction (¥)","减免（元）",reduction));
        products.add(entry("Eligible barcodes (comma-separated)","适用商品条码（用逗号分隔）",scope));
        JButton save=action("offer.save","Save promotion","保存活动",this::save);primary(save);buttons.add(save);
        buttons.add(action("offer.cancel","Cancel changes","取消修改",()->{
            if(ui.confirm("Discard unsaved promotion changes?","放弃尚未保存的活动修改？")){
                if(version==0) reset(); else load();
            }
        }));
        edit.add(select);edit.add(dates);edit.add(terms);edit.add(products);edit.add(buttons);shell.add(edit,BorderLayout.SOUTH);
        add(shell,BorderLayout.CENTER);
        offers.getSelectionModel().addListSelectionListener(e->{
            if(!e.getValueIsAdjusting()&&offers.getSelectedRow()>=0){id.setText(String.valueOf(offers.getValueAt(offers.getSelectedRow(),0)));load();}
        });
        type.addActionListener(e->toggle());
        ui.language(()->{type.repaint();versionLabel();refresh();});reset();
    }
    private void versionLabel(){current.setText(version==0?ui.t("New","新活动"):ui.t("Editing promotion","编辑活动"));}
    private void toggle(){boolean pct=type.getSelectedItem()==Promotion.Kind.PERCENT;percent.setEnabled(pct);threshold.setEnabled(!pct);reduction.setEnabled(!pct);}
    private void refresh(){
        List<Object[]> data=new ArrayList<>();
        for(var o:ui.sales.promotions(ui.session())){
            Promotion p=o.promotion();data.add(new Object[]{p.promotionId(),p.kind()==Promotion.Kind.PERCENT?ui.t("Percentage payable","折扣"):ui.t("Threshold reduction","满减"),p.startsOn(),p.endsOn(),String.join(", ",new TreeSet<>(p.barcodes()))});
        }rows(offers,data);
    }
    private void reset(){
        refresh();version=0;id.setEditable(true);id.setText("");start.setText(LocalDate.now(ZoneId.of("Asia/Shanghai")).toString());
        end.setText(start.getText());percent.setText("90");threshold.setText("");reduction.setText("");priority.setText("");scope.setText("");
        type.setSelectedItem(Promotion.Kind.PERCENT);versionLabel();toggle();
    }
    private void load(){
        var o=ui.sales.promotion(ui.session(),id.getText().trim());var p=o.promotion();version=o.version();
        id.setText(p.promotionId());id.setEditable(false);type.setSelectedItem(p.kind());
        start.setText(p.startsOn());end.setText(p.endsOn());percent.setText(p.payPercent()==null?"":p.payPercent().toPlainString());
        threshold.setText(p.threshold()==null?"":money(p.threshold()));reduction.setText(p.reduction()==null?"":money(p.reduction()));
        priority.setText(p.priority()==null?"":p.priority().toString());scope.setText(String.join(", ",new TreeSet<>(p.barcodes())));versionLabel();toggle();
    }
    private void save(){
        Promotion.Kind kind=(Promotion.Kind)type.getSelectedItem();
        Set<String> products=new TreeSet<>();for(String token:scope.getText().split("[,，\\s]+"))if(!token.isBlank())products.add(token);
        Promotion p;
        try {
            p=new Promotion(id.getText().trim(),kind,kind==Promotion.Kind.PERCENT?new BigDecimal(percent.getText().trim()):null,
                kind==Promotion.Kind.REDUCTION?new BigDecimal(threshold.getText().trim()):null,
                kind==Promotion.Kind.REDUCTION?new BigDecimal(reduction.getText().trim()):null,
                priority.getText().isBlank()?null:Integer.valueOf(priority.getText().trim()),start.getText().trim(),end.getText().trim(),products);
        }catch(RuntimeException invalid){throw new IllegalArgumentException("Check the promotion ID, dates, discount and eligible products. / 请核对活动编号、日期、折扣和适用商品。",invalid);}
        ui.sales.savePromotion(ui.session(),p,version,Store.key());refresh();load();
        ui.message("Promotion saved · "+p.promotionId(),"活动已保存 · "+p.promotionId());
    }
}
