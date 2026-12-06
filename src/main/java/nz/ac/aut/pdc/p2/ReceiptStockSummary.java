package nz.ac.aut.pdc.p2;

import java.awt.*;
import javax.swing.*;

/** Identify whose current balances are being read, including after a search, language switch or image visit. */
final class ReceiptStockSummary extends JPanel {
    private final Desktop ui;
    private final JTextArea name=DeskForm.named(new JTextArea(),"receipt.selectedProduct");
    private final JLabel warehouse=DeskForm.named(new JLabel(),"receipt.warehouse");
    private final JLabel shelf=DeskForm.named(new JLabel(),"receipt.shelf");
    private final JLabel warehouseUnit=DeskForm.named(new JLabel(),"receipt.warehouse.unit"),shelfUnit=DeskForm.named(new JLabel(),"receipt.shelf.unit");

    ReceiptStockSummary(Desktop ui){
        super(new BorderLayout(12,0));
        this.ui=ui;
        setBackground(new Color(0xE9F3ED));
        setBorder(BorderFactory.createEmptyBorder(5,9,5,9));
        name.setLineWrap(true);name.setWrapStyleWord(true);name.setEditable(false);name.setFocusable(false);
        name.setFont(warehouse.getFont().deriveFont(Font.BOLD));name.setForeground(DeskForm.INK);name.setOpaque(false);
        name.setBorder(BorderFactory.createEmptyBorder());
        add(group("Selected product","所选商品",name),BorderLayout.CENTER);
        JPanel counts=new JPanel(new FlowLayout(FlowLayout.TRAILING,10,0));counts.setOpaque(false);
        counts.add(group("Warehouse · W","在仓余额 · W",quantity(warehouse,warehouseUnit)));
        counts.add(group("On shelf · S","在架可售 · S",quantity(shelf,shelfUnit)));
        add(counts,BorderLayout.EAST);
    }

    private JPanel group(String en,String zh,JComponent value){
        JPanel group=new JPanel(new BorderLayout(0,1));group.setOpaque(false);
        JLabel label=ui.label(en,zh);label.setFont(label.getFont().deriveFont(Font.PLAIN,12f));
        label.setName(value.getName()+".caption");
        label.setBorder(BorderFactory.createEmptyBorder(0,0,0,4));
        label.setForeground(DeskForm.MUTED);label.setLabelFor(value);
        group.add(label,BorderLayout.NORTH);group.add(value,BorderLayout.CENTER);
        return group;
    }

    private JPanel quantity(JLabel value,JLabel unit){
        JPanel group=DeskForm.named(new JPanel(new FlowLayout(FlowLayout.LEADING,0,0)),value.getName()+".quantity");group.setOpaque(false);
        value.setFont(value.getFont().deriveFont(Font.BOLD,16f));value.setForeground(DeskForm.INK);
        unit.setForeground(DeskForm.MUTED);group.add(value);group.add(Box.createHorizontalStrut(3));group.add(unit);
        return group;
    }

    void display(Inventory.Product product){
        setVisible(product!=null);
        if(product==null)return;
        boolean zh=ui.isChinese();
        name.setText(product.displayName(zh));warehouse.setText(Long.toString(product.warehouse()));shelf.setText(Long.toString(product.shelf()));
        warehouseUnit.setText(product.quantityUnit(product.warehouse(),zh));shelfUnit.setText(product.quantityUnit(product.shelf(),zh));
    }
}
