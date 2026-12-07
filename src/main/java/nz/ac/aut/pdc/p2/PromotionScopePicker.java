package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import nz.ac.aut.pdc.supermarket.promotion.Promotion;
import nz.ac.aut.pdc.supermarket.promotion.Promotion.ScopeKind;

/** An explicit selection is edited locally. Category and store previews read current membership. */
final class PromotionScopePicker extends JPanel {
    private final DeskForm form;
    private final Desktop ui;
    private final JComboBox<ScopeKind> mode=DeskForm.named(new JComboBox<>(ScopeKind.values()),"offer.scopeKind");
    private final JComboBox<Inventory.Category> category=DeskForm.named(new JComboBox<>(),"offer.category");
    private final JTextField codes=DeskForm.field("offer.scope",20);
    private final JLabel summary=DeskForm.named(new JLabel(),"offer.scopeSummary");
    private final CardLayout cardLayout=new CardLayout();
    private final JPanel cards=new JPanel(cardLayout);
    private boolean loading;

    PromotionScopePicker(DeskForm form) {
        super(new BorderLayout(0,6));
        this.form=form;
        this.ui=form.ui;
        setOpaque(false);
        cards.setOpaque(false);
        mode.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list,Object value,int index,boolean selected,boolean focus) {
                super.getListCellRendererComponent(list,value,index,selected,focus);
                if(value instanceof ScopeKind kind)setText(switch(kind){
                    case PRODUCTS -> PromotionScopePicker.this.ui.t("Selected products","指定商品");
                    case CATEGORY -> PromotionScopePicker.this.ui.t("Product category","商品大类");
                    case STORE -> PromotionScopePicker.this.ui.t("Whole store","全店商品");
                });
                return this;
            }
        });
        CategoryChoices.configure(category,ui,"Choose a category","请选择大类");
        var manual=DeskForm.stack();
        manual.add(form.action("offer.chooseProducts","Find and select products","查找并勾选商品",this::open));
        manual.add(form.entry("Selected barcodes","入选商品条码",codes));
        cards.add(manual,ScopeKind.PRODUCTS.name());
        var group=DeskForm.stack();
        group.add(form.entry("Category","商品大类",category));
        group.add(form.action("offer.previewCategory","View matching products","预览本类商品",this::open));
        cards.add(group,ScopeKind.CATEGORY.name());
        cards.add(form.action("offer.previewStore","View store products","预览全店商品",this::open),ScopeKind.STORE.name());
        add(form.entry("Promotion applies to","活动适用范围",mode),BorderLayout.NORTH);
        add(cards,BorderLayout.CENTER);add(summary,BorderLayout.SOUTH);
        mode.addActionListener(e->{
            if(loading)return;
            if(kind()==ScopeKind.CATEGORY)reloadCategories(CategoryChoices.id(category));
            render();
        });
        category.addActionListener(e->{if(!loading)render();});
        DeskForm.watch(codes,this::render);
        ui.language(()->{mode.repaint();category.repaint();render();});
    }
    private ScopeKind kind(){return (ScopeKind)mode.getSelectedItem();}
    List<String> fields(){return List.of(kind().name(),CategoryChoices.id(category),codes.getText());}
    Set<String> barcodes(){
        if(kind()!=ScopeKind.PRODUCTS)return Set.of();
        var result=new TreeSet<String>();
        for(String value:codes.getText().split("[,，\\s]+"))if(!value.isEmpty())result.add(value);
        return result;
    }
    Promotion.DynamicScope dynamicScope(){
        return switch(kind()){
            case PRODUCTS -> null;
            case CATEGORY -> new Promotion.DynamicScope(ScopeKind.CATEGORY,CategoryChoices.id(category));
            case STORE -> new Promotion.DynamicScope(ScopeKind.STORE,null);
        };
    }
    void load(Promotion offer){
        loading=true;
        try{
            ScopeKind kind=offer==null?ScopeKind.PRODUCTS:offer.scopeKind();
            mode.setSelectedItem(kind);
            if(kind==ScopeKind.CATEGORY)CategoryChoices.refresh(category,ui,offer.dynamicScope().categoryId());
            else category.setSelectedItem(null);
            codes.setText(offer==null?"":String.join(", ",new TreeSet<>(offer.barcodes())));
        }finally{loading=false;}
        render();
    }
    private void reloadCategories(String selected){
        loading=true;
        try{CategoryChoices.refresh(category,ui,selected);}finally{loading=false;}
    }
    private void render(){
        if(loading)return;
        cardLayout.show(cards,kind().name());
        summary.setText(switch(kind()){
            case PRODUCTS -> ui.t("Distinct products selected: ","已选商品种数：")+barcodes().size();
            case CATEGORY -> ui.t("Uses category membership on the sale date.","核价时按当时的大类归属匹配。");
            case STORE -> ui.t("Includes new and unclassified products.","包含新商品和未归类商品。");
        });
        revalidate();
    }
    private void open(){
        boolean edit=kind()==ScopeKind.PRODUCTS;
        String group=CategoryChoices.id(category);
        if(kind()==ScopeKind.CATEGORY && group.isEmpty())
            throw new IllegalArgumentException("Select a category / 请先选择商品大类");
        var products=ui.inventory.products(ui.session(),"").stream()
                .filter(p->kind()!=ScopeKind.CATEGORY || group.equals(p.categoryId())).toList();
        var selection=new TreeSet<>(barcodes());
        var browser=new Browser(ui,products,selection,edit);
        String title=switch(kind()){
            case PRODUCTS -> ui.t("Select products","勾选商品");
            case CATEGORY -> ((Inventory.Category)category.getSelectedItem()).display(ui.isChinese());
            case STORE -> ui.t("Whole store","全店商品");
        };
        String[] buttons=edit?new String[]{ui.t("Use selection","使用所选商品"),ui.t("Cancel","取消")}:
                new String[]{ui.t("Close","关闭")};
        int result=JOptionPane.showOptionDialog(form,browser,title,JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE,null,buttons,buttons[0]);
        if(edit && result==0)codes.setText(String.join(", ",selection));
    }

    private static final class Browser extends JPanel {
        private static final int PAGE_SIZE=10;
        private final List<Inventory.Product> products;
        private List<Inventory.Product> matches=List.of();
        private final Set<String> selected;
        private final boolean editable;
        private final Desktop ui;
        private final JTextField search=DeskForm.field("offer.productSearch",22);
        private final JCheckBox selectedOnly=DeskForm.named(new JCheckBox(),"offer.selectedOnly");
        private final JLabel count=DeskForm.named(new JLabel(),"offer.selectionCount");
        private final JButton previous=DeskForm.named(new JButton(),"offer.previousProducts");
        private final JButton next=DeskForm.named(new JButton(),"offer.nextProducts");
        private final AbstractTableModel model;
        private int page;

        Browser(Desktop ui,List<Inventory.Product> products,Set<String> selected,boolean editable){
            super(new BorderLayout(6,6));
            this.ui=ui;this.products=products;this.selected=selected;this.editable=editable;
            var find=new JPanel(new BorderLayout(8,4));
            var label=new JLabel(ui.t("Brand, product or barcode","品牌、品名或条码"));label.setLabelFor(search);
            find.add(label,BorderLayout.WEST);find.add(search,BorderLayout.CENTER);
            if(editable){
                selectedOnly.setText(ui.t("Selected only","只看已选"));find.add(selectedOnly,BorderLayout.EAST);
                var all=DeskForm.named(new JButton(ui.t("Select all matches","勾选全部匹配商品")),"offer.allMatches");
                all.addActionListener(e->{for(var p:matches)selected.add(p.barcode());refresh(false);});
                find.add(all,BorderLayout.SOUTH);
            }
            add(find,BorderLayout.NORTH);
            model=new AbstractTableModel(){
                private final String[] headings={ui.t("Selected","已选"),ui.t("Brand and product","品牌及品名"),ui.t("Pack / unit","规格／单位"),ui.t("Barcode","条码")};
                @Override public int getColumnCount(){return editable?4:3;}
                @Override public int getRowCount(){return Math.min(PAGE_SIZE,matches.size()-page*PAGE_SIZE);}
                @Override public String getColumnName(int col){return headings[editable?col:col+1];}
                @Override public Class<?> getColumnClass(int col){return editable && col==0?Boolean.class:String.class;}
                @Override public boolean isCellEditable(int row,int col){return editable && col==0;}
                @Override public Object getValueAt(int row,int col){
                    var p=matches.get(page*PAGE_SIZE+row);
                    return switch(editable?col:col+1){
                        case 0 -> selected.contains(p.barcode());
                        case 1 -> p.displayName(ui.isChinese());
                        case 2 -> p.displayUnit(ui.isChinese());
                        default -> p.barcode();
                    };
                }
                @Override public void setValueAt(Object value,int row,int col){
                    String code=matches.get(page*PAGE_SIZE+row).barcode();
                    if(Boolean.TRUE.equals(value))selected.add(code);else selected.remove(code);
                    refresh(false);
                }
            };
            var table=DeskForm.named(new JTable(model),"offer.productChoices");
            table.setRowHeight(28);table.getTableHeader().setReorderingAllowed(false);
            if(editable)table.getColumnModel().getColumn(0).setMaxWidth(80);
            table.getColumnModel().getColumn(editable?1:0).setPreferredWidth(270);
            table.getColumnModel().getColumn(table.getColumnCount()-1).setPreferredWidth(145);
            table.setPreferredScrollableViewportSize(new Dimension(550,280));add(new JScrollPane(table),BorderLayout.CENTER);
            previous.setText(ui.t("Previous","上一页"));next.setText(ui.t("Next","下一页"));
            previous.addActionListener(e->{page--;refresh(false);});next.addActionListener(e->{page++;refresh(false);});
            var footer=new JPanel(new FlowLayout(FlowLayout.TRAILING));footer.add(count);footer.add(previous);footer.add(next);add(footer,BorderLayout.SOUTH);
            selectedOnly.addActionListener(e->refresh(true));DeskForm.watch(search,()->refresh(true));refresh(true);
        }
        private void refresh(boolean firstPage){
            String query=search.getText().trim().toLowerCase(Locale.ROOT);
            matches=products.stream().filter(p->!selectedOnly.isSelected() || selected.contains(p.barcode()))
                    .filter(p->p.barcode().contains(query) || p.displayName(false).toLowerCase(Locale.ROOT).contains(query)
                            || p.displayName(true).toLowerCase(Locale.ROOT).contains(query)
                            || p.name().toLowerCase(Locale.ROOT).contains(query)).toList();
            int last=Math.max(0,(matches.size()-1)/PAGE_SIZE);
            page=firstPage?0:Math.max(0,Math.min(page,last));
            model.fireTableDataChanged();previous.setEnabled(page>0);next.setEnabled(page<last);
            count.setText(ui.t(matches.size()+" matches","匹配 "+matches.size()+" 种")
                    +(editable?ui.t(" · "+selected.size()+" selected"," · 已选 "+selected.size()+" 种"):"")
                    +"   "+(page+1)+" / "+(last+1));
        }
    }
}
