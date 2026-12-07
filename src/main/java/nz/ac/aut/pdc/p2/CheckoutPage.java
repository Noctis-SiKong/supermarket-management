package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.*;

/** Checkout keeps the accepted quote and sale-line IDs until payment or cancellation. */
final class CheckoutPage extends DeskForm {
    private final CheckoutSearch.Field search=named(new CheckoutSearch.Field(),"sale.search");
    private final JTextField qty=field("sale.qty",4);
    private final CheckoutSearch suggestions;
    private Inventory.CheckoutCatalog catalog=new Inventory.CheckoutCatalog(List.of(),Map.of());
    private final JComboBox<Inventory.Product> products = named(new JComboBox<>(), "sale.product");
    private final JLabel stock = named(new JLabel(" "),"sale.stock"), validation = named(new JLabel(" "), "sale.validation");
    private final JLabel state = new StatePill(), amount = named(new JLabel(), "sale.amount");
    private final JTextField doc = named(new JTextField(), "sale.document");
    private final JLabel offers = new JLabel(" ");
    private final JTable lines;
    private final JLabel receiptLabel;
    private final JButton commit, add, remove, cancel;
    private final JPanel controls = card(new BorderLayout(4, 5));
    private final Map<String,Sales.Item> basket = new LinkedHashMap<>();
    private final Map<String,String> stableLines = new LinkedHashMap<>();
    private List<Sales.Item> quoted = List.of();
    private Sales.Quote quote;
    private String target, key, replaces;
    private boolean posted, updating;


    private final JPanel workspace=new JPanel(new GridBagLayout());
    private final JPanel left=new JPanel(new GridBagLayout()),summary=card(new GridBagLayout());
    private final JPanel receipt=new JPanel(new GridBagLayout());
    private final JLabel basketTitle=new JLabel(),countText=new JLabel(),totalCaption=new JLabel();
    private final JLabel subtotal=new JLabel(),saving=new JLabel();
    private final JLabel emptyText;
    private final JScrollPane cartScroll;

    CheckoutPage(Desktop ui) {
        super(ui, "Checkout", "收银台");
        workspace.setOpaque(false);left.setOpaque(false);
        products.setMaximumRowCount(10);
        products.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list,Object value,int index,boolean selected,boolean focus) {
                JLabel label=(JLabel)super.getListCellRendererComponent(list,value,index,selected,focus);
                if(value instanceof Inventory.Product p){
                    boolean zh=CheckoutPage.this.ui.isChinese();
                    label.setText(p.displayName(zh)+"  ·  "+p.barcode()+"  ·  ¥"+money(p.price())+"/"+p.displayUnit(zh)
                            +"  ·  "+(zh?"在架 ":"On shelf ")+p.shelf()+heldText(p));
                }
                return label;
            }
        });
        suggestions=new CheckoutSearch(search,products.getRenderer(),p->selectFresh(p.barcode()));
        add=action("sale.add","Add to basket","加入购物篮",this::addItem);
        JButton find=action("sale.find","Find","查找",this::findCurrent);
        for(JComponent c:List.of(search,products,qty,find,add)){
            int width=c==find||c==add?135:c==qty?74:c==products?206:172;
            c.setPreferredSize(new Dimension(width,38));
        }
        JPanel picker=new JPanel(new GridBagLayout());picker.setOpaque(false);
        grid(picker,entry("Barcode, name or pinyin","条码、品名或拼音",search),0,0,2,1,0,10);
        grid(picker,find,2,0,1,0,8,10);
        grid(picker,entry("Product","商品",products),0,1,1,1,0,0);
        grid(picker,entry("Quantity","数量",qty),1,1,1,0,8,0);
        grid(picker,add,2,1,1,0,8,0);
        controls.add(picker,BorderLayout.CENTER);
        JPanel info=new JPanel(new GridLayout(0,1,0,4));info.setOpaque(false);
        stock.setForeground(MUTED);validation.setForeground(ERROR);
        info.add(stock);info.add(validation);controls.add(info,BorderLayout.SOUTH);

        lines=table("sale.lines",new String[]{"Product","Qty","Unit price","Subtotal","Discount","Payable"},
                new String[]{"商品","数量","单价","小计","优惠","应付"});
        right(lines,1,2,3,4,5);
        lines.setRowHeight(48);lines.setShowHorizontalLines(true);lines.setShowVerticalLines(false);
        lines.setGridColor(RULE);lines.setIntercellSpacing(new Dimension(0,1));
        lines.setFillsViewportHeight(false);
        lines.getTableHeader().setPreferredSize(new Dimension(1,38));
        lines.getTableHeader().setDefaultRenderer(new javax.swing.table.DefaultTableCellRenderer(){
            @Override public Component getTableCellRendererComponent(JTable t,Object v,boolean selected,boolean focus,int row,int column){
                JLabel label=(JLabel)super.getTableCellRendererComponent(t,v,false,false,row,column);
                label.setFont(t.getFont().deriveFont(Font.PLAIN,12f));label.setForeground(MUTED);
                label.setBackground(CANVAS);label.setHorizontalAlignment(column==0?SwingConstants.LEADING:SwingConstants.RIGHT);
                label.setBorder(BorderFactory.createEmptyBorder(0,7,0,4));return label;
            }
        });
        int[] widths={178,62,74,65,72,75};
        for(int col=0;col<widths.length;col++)lines.getColumnModel().getColumn(col).setPreferredWidth(widths[col]);
        lines.getColumnModel().getColumn(0).setCellRenderer(new javax.swing.table.DefaultTableCellRenderer(){
            @Override public Component getTableCellRendererComponent(JTable t,Object v,boolean select,boolean focus,int row,int col){
                JLabel label=(JLabel)super.getTableCellRendererComponent(t,v,select,focus,row,col);
                label.setFont(t.getFont().deriveFont(Font.BOLD));label.setBorder(BorderFactory.createEmptyBorder(0,7,0,5));return label;
            }
        });
        cartScroll=new JScrollPane(lines);
        cartScroll.setBorder(BorderFactory.createEmptyBorder());cartScroll.getViewport().setBackground(PAPER);
        JPanel cart=card(new BorderLayout(0,12));
        JPanel cartHeader=new JPanel(new BorderLayout());cartHeader.setOpaque(false);
        basketTitle.setFont(basketTitle.getFont().deriveFont(Font.BOLD,19f));
        countText.setForeground(MUTED);cartHeader.add(basketTitle);cartHeader.add(countText,BorderLayout.EAST);
        cart.add(cartHeader,BorderLayout.NORTH);
        JPanel detail=new JPanel(new BorderLayout(0,7));detail.setOpaque(false);
        detail.add(cartScroll,BorderLayout.CENTER);emptyText=ui.label("Choose a product and enter a quantity.","选择商品并输入数量。");
        emptyText.setForeground(MUTED);detail.add(emptyText,BorderLayout.SOUTH);cart.add(detail,BorderLayout.CENTER);
        remove=action("sale.remove","Remove selected","移除选中商品",this::removeItem);
        JPanel cartActions=new JPanel(new BorderLayout());cartActions.setOpaque(false);cartActions.add(remove,BorderLayout.EAST);
        cart.add(cartActions,BorderLayout.SOUTH);
        lines.getSelectionModel().addListSelectionListener(e->remove.setVisible(!posted&&lines.getSelectedRow()>=0));

        receipt.setOpaque(false);receiptLabel=ui.label("Receipt number","小票号");receiptLabel.setForeground(MUTED);
        doc.setEditable(false);doc.setOpaque(false);doc.setBorder(null);
        doc.setFont(doc.getFont().deriveFont(Font.BOLD,20f));doc.setForeground(INK);
        JPanel receiptText=new JPanel(new GridLayout(0,1,0,2));receiptText.setOpaque(false);
        receiptText.add(receiptLabel);receiptText.add(doc);
        JLabel badge=new JLabel(new Mark());badge.setBorder(BorderFactory.createEmptyBorder(0,0,0,14));
        grid(receipt,badge,0,0,1,0,0,0);grid(receipt,receiptText,1,0,1,1,0,0);
        grid(left,controls,0,0,1,1,0,14);grid(left,cart,0,1,1,1,0,0);

        totalCaption.setForeground(MUTED);
        amount.setFont(amount.getFont().deriveFont(Font.BOLD,48f));amount.setForeground(INK);
        state.setFont(state.getFont().deriveFont(Font.BOLD,14f));state.setForeground(GREEN);
        JPanel statusLine=new JPanel(new FlowLayout(FlowLayout.LEADING,0,0));statusLine.setOpaque(false);statusLine.add(state);
        grid(summary,statusLine,0,0,1,1,0,20);
        grid(summary,totalCaption,0,1,1,1,0,3);grid(summary,amount,0,2,1,1,0,18);
        JSeparator rule=new JSeparator();rule.setForeground(RULE);grid(summary,receipt,0,3,1,1,0,16);grid(summary,rule,0,4,1,1,0,15);
        grid(summary,pair(ui.label("Item subtotal","商品小计"),subtotal),0,5,1,1,0,8);
        grid(summary,pair(ui.label("Discount","优惠金额"),saving),0,6,1,1,0,8);
        offers.setForeground(MUTED);grid(summary,offers,0,7,1,1,0,20);
        commit=action("sale.confirm","Confirm payment and finish sale","确认收款并完成销售",this::post);
        primary(commit);commit.setPreferredSize(new Dimension(295,46));
        cancel=action("sale.cancel","Cancel sale","取消本单",this::cancelOrNew);cancel.setPreferredSize(new Dimension(285,38));
        grid(summary,commit,0,8,1,1,0,6);grid(summary,cancel,0,9,1,1,0,0);
        summary.setMinimumSize(new Dimension(300,1));
        JPanel flow=new JPanel(new BorderLayout());flow.setOpaque(false);flow.add(workspace,BorderLayout.NORTH);
        JScrollPane pageScroll=new JScrollPane(flow);pageScroll.setBorder(BorderFactory.createEmptyBorder());
        pageScroll.setOpaque(false);pageScroll.getViewport().setOpaque(false);
        pageScroll.getVerticalScrollBar().setUnitIncrement(22);add(pageScroll,BorderLayout.CENTER);
        arrange();
        addComponentListener(new java.awt.event.ComponentAdapter(){@Override public void componentResized(java.awt.event.ComponentEvent e){arrange();}});
        products.addActionListener(e->{
            if(updating||posted)return;
            if(selected()!=null)selectFresh(selected().barcode());
        });
        watch(qty,()->{if(!updating&&!posted)recalculate();});
        watch(search,()->{if(!updating&&!posted)filterProducts(true,selected()==null?null:selected().barcode());});
        ui.language(this::render);reset(null,null);
    }

    /** A responsive basket and payment summary keep the total close to its confirmation action. */
    private void arrange(){
        boolean narrow=getWidth()>0&&getWidth()<910;workspace.removeAll();
        GridBagConstraints c=new GridBagConstraints();c.gridx=0;c.gridy=0;c.weightx=1;c.fill=GridBagConstraints.HORIZONTAL;
        c.anchor=GridBagConstraints.NORTHWEST;workspace.add(left,c);
        c=new GridBagConstraints();c.gridx=narrow?0:1;c.gridy=narrow?1:0;c.weightx=narrow?1:0;
        c.insets=new Insets(narrow?12:0,narrow?0:16,0,0);c.fill=GridBagConstraints.HORIZONTAL;
        c.anchor=GridBagConstraints.NORTHWEST;workspace.add(summary,c);workspace.revalidate();workspace.repaint();
    }
    private static void grid(JPanel panel,JComponent item,int x,int y,int span,double weight,int left,int bottom){
        GridBagConstraints c=new GridBagConstraints();c.gridx=x;c.gridy=y;c.gridwidth=span;c.weightx=weight;
        c.anchor=GridBagConstraints.SOUTHWEST;c.fill=GridBagConstraints.HORIZONTAL;c.insets=new Insets(0,left,bottom,0);
        panel.add(item,c);
    }
    private static JPanel pair(JLabel label,JLabel value){
        JPanel row=new JPanel(new BorderLayout(14,0));row.setOpaque(false);label.setForeground(MUTED);value.setForeground(INK);
        row.add(label,BorderLayout.WEST);row.add(value,BorderLayout.EAST);return row;
    }
    private static final class StatePill extends JLabel {
        StatePill(){setBorder(BorderFactory.createEmptyBorder(4,11,4,11));setOpaque(false);}
        @Override protected void paintComponent(Graphics graphics){
            Graphics2D g=(Graphics2D)graphics.create();
            try{g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(getBackground());g.fillRoundRect(0,0,getWidth(),getHeight(),16,16);
            }finally{g.dispose();}
            super.paintComponent(graphics);
        }
    }
    private static final class Mark implements Icon {
        public int getIconWidth(){return 48;} public int getIconHeight(){return 48;}
        public void paintIcon(Component c,Graphics graphics,int x,int y){
            Graphics2D g=(Graphics2D)graphics.create();
            try{
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(new Color(220,246,234));g.fillOval(x,y,48,48);
                g.setColor(GREEN);g.setStroke(new BasicStroke(3.2f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
                var path=new java.awt.geom.Path2D.Float();path.moveTo(x+13,y+24);path.lineTo(x+21,y+32);path.lineTo(x+35,y+16);g.draw(path);
            }finally{g.dispose();}
        }
    }
    void resume(Finance.Check original) {
        reset(original.target(), original.state().equals("UNPOSTED") ? original.key() : null);
        if (original.input().isBlank()) return;
        try {
            var input = Store.JSON.readTree(original.input()).required("input");
            var saved = Store.JSON.treeToValue(input, Sales.ConfirmInput.class);
            for (Sales.Item item : saved.items()) {
                stableLines.put(item.barcode(), item.lineId());
                basket.put(item.barcode(), item);
            }
            recalculate();
        } catch (java.io.IOException invalid) {
            throw new IllegalStateException("Unable to read the saved sale. / 无法读取已保存的销售内容。", invalid);
        }
    }
    private void reset(String docId, String previous) {
        target = docId == null ? ui.store().number("SALE") : docId; key = Store.key(); replaces = previous;
        posted = false; quoted = List.of(); quote = null; basket.clear(); stableLines.clear();
        updating = true; products.setSelectedIndex(-1); qty.setText(""); search.setText(""); updating = false;
        controls.setVisible(true); commit.setVisible(true); remove.setVisible(true);
        loadProducts();
    }
    void closePostedTarget(String id) { if (!posted && id.equals(target)) reset(null, null); }
    void refreshStock() { if (!posted) loadProducts(); }
    private void loadProducts() {
        String selectedCode=selected()==null?null:selected().barcode();
        filterProducts(false,selectedCode);
    }
    private void filterProducts(boolean edited,String retainedCode) {
        try {
            catalog=ui.inventory.checkoutCatalog(ui.session(),search.getText(),retainedCode);
        } catch(RuntimeException unavailable) {
            // A failed read must not leave a stale candidate or its quote actionable.
            catalog=new Inventory.CheckoutCatalog(List.of(),Map.of());
            suggestions.catalog(List.of());
            updating=true;
            try {products.removeAllItems();qty.setText("");} finally {updating=false;}
            suggestions.display(List.of(),false);quote=null;quoted=List.of();render();
            ui.error(unavailable);return;
        }
        suggestions.catalog(catalog.products());
        var found=suggestions.matches(search.getText());
        updating=true;
        if(edited)qty.setText("");
        products.setModel(new DefaultComboBoxModel<>(found.toArray(Inventory.Product[]::new)));
        products.setSelectedIndex(-1);
        if(retainedCode!=null)for(var product:catalog.products()){
            if(product.barcode().equals(retainedCode)){products.getModel().setSelectedItem(product);break;}
        }
        updating=false;
        suggestions.display(found,edited);recalculate();
    }
    private void findCurrent() {
        String highlighted=suggestions.highlightedBarcode();
        filterProducts(true,selected()==null?null:selected().barcode());
        if(products.getItemCount()==0)return;
        String code=products.getItemAt(0).barcode();
        for(int i=0;i<products.getItemCount();i++){
            if(products.getItemAt(i).barcode().equals(highlighted)){code=highlighted;break;}
        }
        selectFresh(code);
    }
    private void selectFresh(String barcode) {
        updating=true;qty.setText("");updating=false;
        filterProducts(false,barcode);
        if(selected()!=null)qty.requestFocusInWindow();
    }
    private String heldText(Inventory.Product p){
        return catalog.onHold().containsKey(p.barcode()) ? ui.t("  ·  Available ","  ·  可售 ")+catalog.available(p) : "";
    }
    private Inventory.Product selected() { return (Inventory.Product)products.getSelectedItem(); }
    private void recalculate() {
        quote=null; quoted=List.of(); validation.setText(" ");
        try {
            Map<String,Sales.Item> current = new LinkedHashMap<>(basket);
            Inventory.Product p = selected();
            if (!qty.getText().isBlank() && p != null) {
                int n=quantity(qty.getText());
                Sales.Item old=current.get(p.barcode());
                if(old!=null) n += old.quantity();
                if(n>catalog.available(p)) {
                    String en = p.displayName(false)+" · Only "+p.displayQuantity(Math.toIntExact(catalog.available(p)),false)+" available on shelf, "+n+" requested.";
                    String zh = p.displayName(true)+" · 在架可售仅 "+catalog.available(p)+" "+p.displayUnit(true)+"，需要 "+n+" "+p.displayUnit(true)+"。";
                    validation.putClientProperty("en",en); validation.putClientProperty("zh",zh);
                    throw new IllegalArgumentException(en+" / "+zh);
                }
                String line=stableLines.computeIfAbsent(p.barcode(), b -> ui.store().number("SL"));
                current.put(p.barcode(),new Sales.Item(line,p.barcode(),n));
            }
            if (!current.isEmpty()) {
                quoted=List.copyOf(current.values());
                quote=ui.sales.quote(ui.session(), quoted);
            }
            validation.putClientProperty("en"," "); validation.putClientProperty("zh"," ");
        } catch(RuntimeException invalid) {
            String[] msg=ui.operatorError(invalid,"Could not check this basket. Check the products and try again.",
                    "暂时无法核对购物篮，请检查商品后重试。");
            validation.putClientProperty("en",msg[0]);
            validation.putClientProperty("zh",msg[1]);
        }
        render();
    }
    private void addItem() {
        if (qty.getText().isBlank() || quote==null) return;
        basket.clear(); for(var item:quoted) basket.put(item.barcode(),item);
        updating=true; qty.setText(""); updating=false; recalculate();
    }
    private void removeItem() {
        int row=lines.getSelectedRow(); if(row<0 || row>=quoted.size()) return;
        basket.remove(quoted.get(row).barcode());
        updating=true; qty.setText(""); updating=false; recalculate();
    }
    private void render() {
        if (commit==null) return;
        Inventory.Product p=selected();
        stock.setText(p==null?(products.getItemCount()==0?ui.t("No matching product", "未找到商品"):ui.t("Choose a product", "请选择商品")):ui.t("In warehouse (W)  ","仓库中（W） ")+p.warehouse()+
                ui.t("      On shelf (S)  ","      在架（S） ")+p.shelf()+heldText(p)+"      ¥ "+money(p.price())+" / "+p.displayUnit(ui.isChinese()));
        if(p!=null && products.getItemCount()==0)stock.setText(ui.t("No matches. Selected: ","无匹配结果。已选：")+p.displayName(ui.isChinese())+" · "+stock.getText());
        Object en=validation.getClientProperty("en"), zh=validation.getClientProperty("zh");
        validation.setText(en==null?" ":ui.t(en.toString(),zh.toString()));
        state.setForeground(posted?GREEN:new Color(120,75,9));state.setBackground(posted?new Color(222,244,231):new Color(255,240,205));
        state.setText(posted?ui.t("Completed","已完成"):ui.t("Awaiting payment","待收款"));
        receipt.setVisible(posted);validation.setVisible(!validation.getText().isBlank());
        totalCaption.setText(posted?ui.t("Amount received","实收金额"):ui.t("Amount due","应收金额"));
        totalCaption.setName("sale.amountLabel");
        basketTitle.setText(posted?ui.t("Items purchased","本次购买"):ui.t("Basket","购物篮"));
        boolean unchecked=quote==null&&!validation.getText().isBlank();
        subtotal.setText(unchecked?"—":"¥ "+(quote==null?"0.00":money(quote.gross())));
        saving.setText(unchecked?"—":(quote!=null && quote.discount().signum()>0?"− ¥ ":"¥ ")+(quote==null?"0.00":money(quote.discount())));
        amount.setText(unchecked?"—":"¥ "+(quote==null?"0.00":money(quote.paid())));
        receiptLabel.setVisible(posted);doc.setVisible(posted);doc.setText(posted?ui.number(target):"");
        List<Object[]> data=new ArrayList<>();
        if(quote!=null) for(var line:quote.lines()) data.add(new Object[]{line.displayName(ui.isChinese()),units(line.quantity(),line.displayUnit(ui.isChinese()),ui.isChinese()),
                money(line.price()),money(line.gross()),money(line.discount()),money(line.paid())});
        if(quote==null) for(var item:quoted)
            data.add(new Object[]{item.barcode(),item.quantity(),"","","",""});
        rows(lines,data);
        int count=data.size();
        cartScroll.setPreferredSize(new Dimension(380,lines.getTableHeader().getPreferredSize().height+Math.min(count,5)*lines.getRowHeight()+2));
        emptyText.setVisible(count==0);remove.setVisible(!posted && lines.getSelectedRow()>=0);
        countText.setText(ui.t(count==1?"1 product":count+" products",count+" 种商品"));
        workspace.revalidate();
        boolean hasOffer=quote!=null && !quote.candidates().isEmpty();
        offers.setText(hasOffer?ui.t("Offer comparison","优惠比较")+"  "+
                String.join("   ·   ",quote.candidates().stream().map(c->"¥"+money(c.paid())).toList())
                +"   →   "+quote.promotion():unchecked?ui.t("Awaiting valid quote","待核对金额"):ui.t("No promotion", "无促销"));
        cancel.setText(posted?ui.t("Start next sale","开始下一笔销售"):ui.t("Cancel sale","取消本单"));
        products.repaint();updatePayment();
    }
    private void updatePayment() {
        String total=quote==null?"":money(quote.paid());
        commit.setText(quote==null?ui.t("Confirm payment and finish sale","确认收款并完成销售"):
                ui.t("Confirm ¥"+total+" and finish sale","确认收款 ¥"+total+" 并完成销售"));
        commit.setEnabled(!posted && quote!=null);
    }
    private void post() {
        if(quote==null || posted) return;
        commit.setEnabled(false);
        try {
            ui.sales.confirm(ui.session(),target,quoted,quote,true,key,replaces);
            posted=true; controls.setVisible(false); remove.setVisible(false); commit.setVisible(false);
            render(); ui.message(" ", " ");
        } catch(RuntimeException problem) {
            ui.error(problem);
            ui.recover("SALE_CONFIRM",target,key);
        }
    }
    private void cancelOrNew() {
        if(posted || ui.confirm("Discard the unsubmitted sale?","放弃本次未提交的销售？")) reset(null,null);
    }
}
