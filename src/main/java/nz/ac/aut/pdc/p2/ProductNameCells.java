package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import javax.swing.*;
import javax.swing.table.TableCellRenderer;

/** Let a long catalogue name occupy a second line while its barcode remains a single identifier. */
final class ProductNameCells extends JTextArea implements TableCellRenderer {
    static final int PAD=6;
    private final JTable table;
    private final int column;
    private boolean scheduled;

    ProductNameCells(JTable table,int column) {
        this.table=table;
        this.column=column;
        setLineWrap(true);
        setWrapStyleWord(true);
        setEditable(false);
        setBorder(BorderFactory.createEmptyBorder(4,PAD,4,PAD));
        table.getColumnModel().getColumn(column).setCellRenderer(this);
        table.addComponentListener(new ComponentAdapter(){
            @Override public void componentResized(ComponentEvent e){scheduleSizing();}
        });
        table.getColumnModel().getColumn(column).addPropertyChangeListener(e->{
            if("width".equals(e.getPropertyName()))scheduleSizing();
        });
        table.getModel().addTableModelListener(e->scheduleSizing());
    }

    private void scheduleSizing(){
        if(scheduled)return;
        scheduled=true;
        SwingUtilities.invokeLater(()->{scheduled=false;sizeRows();});
    }

    void sizeRows(){
        int width=table.getColumnModel().getColumn(column).getWidth()-table.getColumnModel().getColumnMargin();
        if(width<=2*PAD)return;
        setFont(table.getFont().deriveFont(Font.BOLD));
        // The common one-line path also avoids measuring a wrapped text view for every catalogue entry.
        FontMetrics metrics=getFontMetrics(getFont());
        for(int row=0;row<table.getRowCount();row++){
            String name=String.valueOf(table.getValueAt(row,column));
            int height=table.getRowHeight();
            if(metrics.stringWidth(name)>width-2*PAD || name.contains("\n")){
                setText(name);
                setSize(width,Short.MAX_VALUE);
                height=Math.max(height,getPreferredSize().height+table.getRowMargin());
            }
            if(height!=table.getRowHeight(row))table.setRowHeight(row,height);
        }
    }

    @Override public Component getTableCellRendererComponent(JTable t,Object value,boolean selected,boolean focus,int row,int col){
        setFont(t.getFont().deriveFont(Font.BOLD));
        setText(String.valueOf(value));
        setForeground(selected?t.getSelectionForeground():DeskForm.INK);
        setBackground(selected?t.getSelectionBackground():t.getBackground());
        return this;
    }
}
