package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.util.List;
import java.util.Locale;
import javax.swing.*;

/** Navigation within the complete, ordered set of lines on the open receipt. */
final class ReceiptLineNavigator extends JPanel {
    private final Desktop ui;
    private final JTable table;
    private final List<Receipt.Line> lines;
    private final List<Inventory.Product> products;
    private final JTextField query=DeskForm.field("receipt.findLine",14);
    private final JPanel search=new JPanel(new BorderLayout(8,0));
    private final JScrollPane scroll;
    private final JLabel range=DeskForm.named(new JLabel(),"receipt.lineCount");
    private String previousQuery="";

    ReceiptLineNavigator(Desktop ui,JTable table,List<Receipt.Line> lines,List<Inventory.Product> products) {
        super(new BorderLayout(0,7));
        this.ui=ui;this.table=table;this.lines=lines;this.products=products;
        setOpaque(false);
        search.setOpaque(false);
        search.add(query,BorderLayout.CENTER);
        JButton next=DeskForm.named(ui.button("Find next","定位下一项",this::findNext),"receipt.nextMatch");
        search.add(next,BorderLayout.EAST);
        add(search,BorderLayout.NORTH);
        scroll=new JScrollPane(table);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        add(scroll,BorderLayout.CENTER);
        range.setForeground(DeskForm.MUTED);
        scroll.getViewport().addChangeListener(event->updateRange());
        query.addActionListener(event->findNext());
        DeskForm.watch(query,()->previousQuery="");
        ui.language(()->{
            String prompt=ui.t("Find a product name or barcode on this receipt","输入本单商品名或条码");
            query.putClientProperty("JTextField.placeholderText",prompt);
            query.getAccessibleContext().setAccessibleName(prompt);
            updateRange();
        });
    }

    JLabel rangeLabel(){return range;}

    void resizeForReceipt(boolean narrow,int pageHeight) {
        int rowHeight=table.getRowHeight();
        int capacity=Math.max(narrow?5:7,Math.min(narrow?8:12,(pageHeight-340)/rowHeight));
        int visibleRows=Math.max(1,Math.min(table.getRowCount(),capacity));
        int height=table.getTableHeader().getPreferredSize().height+visibleRows*rowHeight;
        scroll.setPreferredSize(new Dimension(380,height));
        search.setVisible(table.getRowCount()>=6);
        updateRange();
        revalidate();
    }

    void reset(){query.setText("");scroll.getViewport().setViewPosition(new Point());}
    Point position(){return scroll.getViewport().getViewPosition();}
    void restorePosition(Point position){scroll.getViewport().setViewPosition(position);}

    void select(int row) {
        if(row<0 || row>=table.getRowCount())return;
        table.setRowSelectionInterval(row,row);
        scroll.getViewport().scrollRectToVisible(SwingUtilities.convertRectangle(table,table.getCellRect(row,0,true),scroll.getViewport()));
    }

    private void updateRange() {
        int count=table.getRowCount();
        Rectangle view=scroll.getViewport().getViewRect();
        int rowHeight=table.getRowHeight();
        if(view.height>0 && count*rowHeight>view.height){
            int first=Math.min(count,view.y/rowHeight+1);
            int last=Math.min(count,(view.y+view.height-1)/rowHeight+1);
            range.setText(ui.t("Lines "+first+"–"+last+" of "+count,"第 "+first+"–"+last+" 行，共 "+count+" 行"));
        } else {
            range.setText(ui.t(count+(count==1?" line":" lines"),"共 "+count+" 行"));
        }
    }

    private void findNext() {
        String term=query.getText().strip().toLowerCase(Locale.ROOT);
        if(term.isEmpty()){query.requestFocusInWindow();return;}
        int start=term.equals(previousQuery)?table.getSelectedRow()+1:0;
        previousQuery=term;
        for(int i=0;i<lines.size();i++){
            int row=(start+i)%lines.size();
            Inventory.Product product=products.get(row);
            if(matches(lines.get(row).barcode(),term) || product!=null && (matches(product.name(),term)
                    || matches(product.enName(),term) || matches(product.zhName(),term))){
                select(row);
                ui.message(" "," ");
                return;
            }
        }
        ui.message("No matching line on this receipt.","本单没有匹配的明细。");
    }

    private static boolean matches(String value,String term){
        return value!=null && value.toLowerCase(Locale.ROOT).contains(term);
    }
}
