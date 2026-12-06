package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.*;

/** Checkout keeps the accepted quote and sale-line IDs until payment or cancellation. */
final class CheckoutPage extends DeskForm {
    private final JTextField search = field("sale.search", 10), qty = field("sale.qty", 4);
    private final JComboBox<Inventory.Product> products = named(new JComboBox<>(), "sale.product");
    private final JLabel stock = new JLabel(" "), validation = named(new JLabel(" "), "sale.validation");
    private final JLabel state = new JLabel(), amount = named(new JLabel(), "sale.amount");
    private final JLabel doc = named(new JLabel(), "sale.document"), offers = new JLabel(" ");
    private final JTable lines;
    private final JCheckBox cash = named(new JCheckBox(), "sale.cash");
    private final JButton commit, add, remove, cancel;
    private final JPanel controls = card(new BorderLayout(4, 5));
    private final Map<String,Sales.Item> basket = new LinkedHashMap<>();
    private final Map<String,String> stableLines = new LinkedHashMap<>();
    private List<Sales.Item> quoted = List.of();
    private Sales.Quote quote;
    private String target, key, replaces;
    private boolean posted, updating;

    CheckoutPage(Desktop ui) {
        super(ui, "Checkout", "收银台");
        JPanel body = new JPanel(new BorderLayout(8, 8));
        body.setOpaque(false);
        JPanel picker = strip();
        products.setMaximumRowCount(12);
        products.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list,Object value,int index,boolean selected,boolean focus) {
                JLabel label=(JLabel)super.getListCellRendererComponent(list,value,index,selected,focus);
                if (value instanceof Inventory.Product p) label.setText(p.barcode() + "   " + p.name());
                return label;
            }
        });
        picker.add(entry("Barcode or name", "条码或名称", search));
        picker.add(action("sale.find", "Find", "查找", this::loadProducts));
        picker.add(entry("Product", "商品", products)); picker.add(entry("Quantity", "数量", qty));
        add = action("sale.add", "Add to basket", "加入购物篮", this::addItem);
        picker.add(add);
        controls.add(picker, BorderLayout.NORTH);
        JPanel feedback = strip(); feedback.add(stock); feedback.add(validation);
        validation.setForeground(ERROR); controls.add(feedback, BorderLayout.SOUTH);
        body.add(controls, BorderLayout.NORTH);
        lines = table("sale.lines", new String[]{"Product","Quantity","Unit price","Gross","Discount","Payable"},
                new String[]{"商品","数量","单价","原价合计","优惠","应付"});
        right(lines,1,2,3,4,5);
        lines.getColumnModel().getColumn(0).setPreferredWidth(190);
        JPanel items = card(new BorderLayout(4,4));
        items.add(new JScrollPane(lines), BorderLayout.CENTER);
        JPanel tools = strip();
        remove = action("sale.remove", "Remove selected", "移除选中行", this::removeItem);
        tools.add(remove); tools.add(offers); items.add(tools, BorderLayout.SOUTH);
        body.add(items, BorderLayout.CENTER);
        JPanel till = card(new BorderLayout(8, 6));
        JPanel total = stack();
        state.setFont(state.getFont().deriveFont(Font.BOLD, 16f));
        amount.setFont(amount.getFont().deriveFont(Font.BOLD, 32f));
        amount.setForeground(GREEN); doc.setName("sale.document");
        total.add(state); total.add(amount); total.add(doc); till.add(total, BorderLayout.WEST);
        JPanel choices = stack();
        cash.setOpaque(false);
        ui.language(() -> cash.setText(ui.t("Payment received from customer", "已收到顾客款项")));
        choices.add(cash);
        commit = action("sale.confirm", "Confirm payment and complete sale", "确认收款并完成销售", this::post);
        primary(commit); choices.add(commit);
        cancel = action("sale.cancel", "Cancel sale", "取消销售", this::cancelOrNew);
        choices.add(cancel); till.add(choices, BorderLayout.EAST); body.add(till, BorderLayout.SOUTH);
        add(body, BorderLayout.CENTER);
        products.addActionListener(e -> { if (!updating && !posted) recalculate(); });
        watch(qty, () -> { if (!updating && !posted) recalculate(); });
        search.addActionListener(e -> loadProducts());
        cash.addActionListener(e -> updatePayment());
        ui.language(this::render);
        reset(null, null);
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
        target = docId == null ? Store.id("SALE") : docId; key = Store.key(); replaces = previous;
        posted = false; quoted = List.of(); quote = null; basket.clear(); stableLines.clear();
        updating = true; qty.setText(""); search.setText(""); cash.setSelected(false); updating = false;
        controls.setVisible(true); cash.setVisible(true); commit.setVisible(true); remove.setVisible(true);
        loadProducts();
    }
    void closePostedTarget(String id) { if (!posted && id.equals(target)) reset(null, null); }
    void refreshStock() { if (!posted) loadProducts(); }
    private void loadProducts() {
        List<Inventory.Product> found = ui.inventory.products(ui.session(), search.getText());
        String previous=selected()==null?"":selected().barcode();
        updating=true;
        products.removeAllItems();
        for (var p : found) { products.addItem(p); if(p.barcode().equals(previous)) products.setSelectedItem(p); }
        updating=false; recalculate();
    }
    private Inventory.Product selected() { return (Inventory.Product)products.getSelectedItem(); }
    private void recalculate() {
        quote=null; quoted=List.of(); validation.setText(" "); cash.setSelected(false);
        try {
            Map<String,Sales.Item> current = new LinkedHashMap<>(basket);
            Inventory.Product p = selected();
            if (!qty.getText().isBlank() && p != null) {
                int n=quantity(qty.getText());
                Sales.Item old=current.get(p.barcode());
                if(old!=null) n += old.quantity();
                if(n>p.shelf()) {
                    String en = p.name()+" · Only "+p.shelf()+" "+p.unit()+" on shelf, "+n+" requested.";
                    String zh = p.name()+" · 在架仅 "+p.shelf()+" "+p.unit()+"，需要 "+n+" "+p.unit()+"。";
                    validation.putClientProperty("en",en); validation.putClientProperty("zh",zh);
                    throw new IllegalArgumentException(en+" / "+zh);
                }
                String line=stableLines.computeIfAbsent(p.barcode(), b -> Store.id("SL"));
                current.put(p.barcode(),new Sales.Item(line,p.barcode(),n));
            }
            if (!current.isEmpty()) {
                quoted=List.copyOf(current.values());
                quote=ui.sales.quote(ui.session(), quoted);
            }
            validation.putClientProperty("en"," "); validation.putClientProperty("zh"," ");
        } catch(RuntimeException invalid) {
            String[] msg=String.valueOf(invalid.getMessage()).split(" / ",2);
            validation.putClientProperty("en",msg[0]);
            validation.putClientProperty("zh",msg.length>1?msg[1]:msg[0]);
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
        stock.setText(p==null?ui.t("No matching product", "未找到商品"):ui.t("W · Warehouse ","W · 在仓 ")+p.warehouse()+
                ui.t("      S · On shelf ","      S · 在架可售 ")+p.shelf()+"      ¥ "+money(p.price())+" / "+p.unit());
        Object en=validation.getClientProperty("en"), zh=validation.getClientProperty("zh");
        validation.setText(en==null?" ":ui.t(en.toString(),zh.toString()));
        state.setText(posted?ui.t("Completed","已完成"):ui.t("Awaiting payment","待收款"));
        amount.setText((posted?ui.t("Received  ¥ ","实收  ¥ "):ui.t("Due  ¥ ","应收  ¥ "))+
                (quote==null?"0.00":money(quote.paid())));
        doc.setText(posted?target+"   ·   "+ui.actor().id():ui.t("Sale number   ","销售单号   ")+target);
        List<Object[]> data=new ArrayList<>();
        if(quote!=null) for(var line:quote.lines()) data.add(new Object[]{line.name(),line.quantity()+" "+line.unit(),
                money(line.price()),money(line.gross()),money(line.discount()),money(line.paid())});
        if(quote==null) for(var item:quoted)
            data.add(new Object[]{item.barcode(),item.quantity(),"","","",""});
        rows(lines,data);
        boolean hasOffer=quote!=null && !quote.candidates().isEmpty();
        offers.setText(hasOffer?ui.t("Offer comparison","优惠比较")+"  "+
                String.join("   ·   ",quote.candidates().stream().map(c->c.promotion()+" ¥"+money(c.paid())).toList())
                +"   →   "+quote.promotion():ui.t("No promotion", "无促销"));
        cancel.setText(posted?ui.t("New sale","新销售"):ui.t("Cancel sale","取消销售"));
        updatePayment();
    }
    private void updatePayment() { commit.setEnabled(!posted && quote!=null && cash.isSelected()); }
    private void post() {
        if(quote==null || !cash.isSelected() || posted) return;
        commit.setEnabled(false);
        try {
            ui.sales.confirm(ui.session(),target,quoted,quote,true,key,replaces);
            posted=true; controls.setVisible(false); cash.setVisible(false); remove.setVisible(false); commit.setVisible(false);
            render(); ui.message("Sale completed · "+target,"销售已完成 · "+target);
        } catch(RuntimeException problem) {
            ui.error(problem);
            ui.recover("SALE_CONFIRM",target,key);
        }
    }
    private void cancelOrNew() {
        if(posted || ui.confirm("Discard the unsubmitted sale?","放弃本次未提交的销售？")) reset(null,null);
    }
}
