package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.util.List;
import java.util.Locale;
import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;

/** Navigation within the complete, ordered set of lines on the open receipt. */
final class ReceiptLineNavigator extends JPanel {
    static final int SEARCH_THRESHOLD=6;
    private final Desktop ui;
    private final JTable table;
    private final List<Receipt.Line> lines;
    private final List<Inventory.Product> products;
    private final JTextField query=DeskForm.field("receipt.findLine",14);
    private final JPanel search=new JPanel(new BorderLayout(8,0));
    private final JScrollPane scroll;
    private final JLabel range=DeskForm.named(new JLabel(),"receipt.lineCount");
    private final int normalRowHeight;
    private int unusedRowSpace;
    private final ProductNameCells names;
    private String previousQuery="";

    ReceiptLineNavigator(Desktop ui,JTable table,List<Receipt.Line> lines,List<Inventory.Product> products) {
        super(new BorderLayout());
        this.ui=ui;this.table=table;this.lines=lines;this.products=products;
        normalRowHeight=table.getRowHeight();
        table.setIntercellSpacing(new Dimension(0,1));
        names=new ProductNameCells(table,0);
        table.getTableHeader().setDefaultRenderer(new ReceiptCell(true));
        table.getColumnModel().getColumn(1).setCellRenderer(new ReceiptCell(false));
        table.getColumnModel().getColumn(2).setCellRenderer(new ReceiptCell(false));
        setOpaque(false);
        search.setOpaque(false);
        search.setBorder(BorderFactory.createEmptyBorder(0,0,7,0));
        search.add(query,BorderLayout.CENTER);
        JButton next=DeskForm.named(ui.button("Find next","定位下一项",this::findNext),"receipt.nextMatch");
        search.add(next,BorderLayout.EAST);
        add(search,BorderLayout.NORTH);
        scroll=new JScrollPane(table);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        add(scroll,BorderLayout.CENTER);
        range.setForeground(DeskForm.MUTED);
        range.setFont(range.getFont().deriveFont(Font.PLAIN,12f));
        range.setHorizontalAlignment(SwingConstants.TRAILING);
        range.setBorder(BorderFactory.createEmptyBorder(2,0,0,0));
        add(range,BorderLayout.SOUTH);
        scroll.getViewport().addChangeListener(event->updateRange());
        scroll.getViewport().addComponentListener(new ComponentAdapter(){
            @Override public void componentResized(ComponentEvent event){
                fitValueColumns();
                revealSelection();
            }
        });
        query.addActionListener(event->findNext());
        DeskForm.watch(query,()->previousQuery="");
        ui.language(()->{
            String prompt=ui.t("Brand, product or full barcode","输入品牌、品名或完整条码");
            query.putClientProperty("JTextField.placeholderText",prompt);
            query.getAccessibleContext().setAccessibleName(prompt);
            updateRange();
        });
    }

    private static final class ReceiptCell extends DefaultTableCellRenderer {
        private final boolean header;
        ReceiptCell(boolean header){this.header=header;}
        @Override public Component getTableCellRendererComponent(JTable t,Object value,boolean selected,boolean focus,int row,int col){
            super.getTableCellRendererComponent(t,value,selected,false,row,col);
            setHorizontalAlignment(col==2?SwingConstants.RIGHT:SwingConstants.LEFT);
            setBorder(BorderFactory.createEmptyBorder(0,ProductNameCells.PAD,0,ProductNameCells.PAD));
            if(header){
                setFont(t.getFont().deriveFont(Font.PLAIN,12f));setForeground(DeskForm.MUTED);setBackground(DeskForm.CANVAS);
            } else {
                setFont(col==2?t.getFont().deriveFont(Font.BOLD):t.getFont());
                setForeground(selected?t.getSelectionForeground():(col==2?DeskForm.INK:DeskForm.MUTED));
            }
            return this;
        }
    }

    private void fitValueColumns(){
        int available=scroll.getViewport().getExtentSize().width;
        if(available<=0)return;
        int nameWidth=available;
        for(int col=1;col<=2;col++){
            var column=table.getColumnModel().getColumn(col);
            FontMetrics text=table.getFontMetrics(col==2?table.getFont().deriveFont(Font.BOLD):table.getFont());
            FontMetrics heading=table.getFontMetrics(table.getFont().deriveFont(Font.PLAIN,12f));
            int width=heading.stringWidth(String.valueOf(column.getHeaderValue()));
            for(int i=0;i<table.getRowCount();i++)width=Math.max(width,text.stringWidth(String.valueOf(table.getValueAt(i,col))));
            int minimum=width+2*ProductNameCells.PAD+2;
            int percent=col==1?28:22;
            int preferred=Math.max(minimum,available*percent/100);
            column.setMinWidth(minimum);
            column.setPreferredWidth(preferred);
            nameWidth-=preferred;
        }
        table.getColumnModel().getColumn(0).setPreferredWidth(nameWidth);
    }

    void resizeForReceipt(boolean narrow,int pageHeight) {
        boolean longReceipt=table.getRowCount()>=SEARCH_THRESHOLD;
        int rowHeight=longReceipt?Math.max(table.getFontMetrics(table.getFont()).getHeight()+8,normalRowHeight-3):normalRowHeight;
        if(table.getRowHeight()!=rowHeight)table.setRowHeight(rowHeight);
        fitValueColumns();names.sizeRows();
        int capacity=Math.max(narrow?5:7,Math.min(narrow?8:12,(pageHeight-340)/rowHeight));
        int visibleRows=Math.max(1,Math.min(table.getRowCount(),capacity));
        unusedRowSpace=(capacity-visibleRows)*rowHeight;
        int height=table.getTableHeader().getPreferredSize().height+visibleRows*rowHeight;
        scroll.setPreferredSize(new Dimension(380,height));
        search.setVisible(longReceipt);
        range.setVisible(longReceipt);
        updateRange();
        revalidate();
    }

    int unusedRowSpace(){return unusedRowSpace;}

    void reset(){query.setText("");scroll.getViewport().setViewPosition(new Point());}
    Point position(){return scroll.getViewport().getViewPosition();}
    boolean selectionInView(){
        int row=table.getSelectedRow();
        return row>=0&&scroll.getViewport().getViewRect().intersects(table.getCellRect(row,0,true));
    }
    void restorePosition(Point position,boolean keepSelectionVisible){
        scroll.getViewport().setViewPosition(position);
        if(keepSelectionVisible)SwingUtilities.invokeLater(()->{names.sizeRows();revealOnPage();});
    }

    void select(int row) {
        if(row<0 || row>=table.getRowCount())return;
        table.setRowSelectionInterval(row,row);
        revealSelection();
    }

    void revealSelection() {
        int row=table.getSelectedRow();
        if(row<0 || !table.isShowing())return;
        JViewport viewport=scroll.getViewport();
        viewport.scrollRectToVisible(SwingUtilities.convertRectangle(table,table.getCellRect(row,0,true),viewport));
    }

    /** A scrolled table cell may still sit below the outer receipt viewport on a short window. */
    private void revealOnPage(){
        revealSelection();
        int row=table.getSelectedRow();
        JViewport page=(JViewport)SwingUtilities.getAncestorOfClass(JViewport.class,scroll);
        if(row>=0 && page!=null && table.isShowing())
            page.scrollRectToVisible(SwingUtilities.convertRectangle(table,table.getCellRect(row,0,true),page));
    }

    private void updateRange() {
        int count=table.getRowCount();
        Rectangle view=scroll.getViewport().getViewRect();
        int first=table.rowAtPoint(new Point(0,view.y))+1;
        int last=table.rowAtPoint(new Point(0,view.y+Math.max(0,view.height-1)))+1;
        if(last==0)last=count;
        if(view.height>0 && first>0 && (first>1||last<count)){
            range.setText(ui.t("Lines "+first+"–"+last+" of "+count,"第 "+first+"–"+last+" 行，共 "+count+" 行"));
        } else {
            range.setText(ui.t(count+(count==1?" line":" lines"),"共 "+count+" 行"));
        }
    }

    private void findNext() {
        String term=query.getText().strip().toLowerCase(Locale.ROOT);
        if(term.isEmpty()){query.requestFocusInWindow();return;}
        int start=term.equals(previousQuery)?table.getSelectedRow()+1:0;
        boolean exactBarcode=term.matches("[0-9]{8,14}");
        previousQuery=term;
        for(int i=0;i<lines.size();i++){
            int row=(start+i)%lines.size();
            Inventory.Product product=products.get(row);
            String barcode=lines.get(row).barcode();
            boolean matched=exactBarcode?barcode.equals(term):matches(barcode,term)
                    || product!=null && (matches(product.name(),term)||matches(product.enName(),term)||matches(product.zhName(),term));
            if(matched){
                select(row);
                revealOnPage();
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
