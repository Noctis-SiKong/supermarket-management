package nz.ac.aut.pdc.p2;

import java.awt.Component;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import javax.swing.*;
import javax.swing.table.*;

/** Document lists keep every heading legible and reveal the full text of clipped, visible cells. */
final class DocumentTable extends JTable {
    DocumentTable(TableModel model) {
        super(model);
        ToolTipManager.sharedInstance().registerComponent(this);
    }

    void fitHeadings() {
        JTableHeader header=getTableHeader();
        for(int index=0;index<getColumnCount();index++){
            TableColumn column=getColumnModel().getColumn(index);
            TableCellRenderer renderer=column.getHeaderRenderer();
            if(renderer==null)renderer=header.getDefaultRenderer();
            Component label=renderer.getTableCellRendererComponent(this,column.getHeaderValue(),false,false,-1,index);
            // The header UI paints its own cell padding. Leave text room at both ends,
            // including when the desktop and the printed Swing image use different font contexts.
            int padding=2*label.getFontMetrics(label.getFont()).charWidth(' ');
            column.setMinWidth(label.getPreferredSize().width+padding+getColumnModel().getColumnMargin());
        }
        revalidate();
    }

    @Override public boolean getScrollableTracksViewportWidth() {
        if(getParent() instanceof JViewport viewport)
            return viewport.getWidth()>=getMinimumSize().width;
        return super.getScrollableTracksViewportWidth();
    }

    @Override public String getToolTipText(MouseEvent event) {
        int row=rowAtPoint(event.getPoint()),column=columnAtPoint(event.getPoint());
        if(row>=0 && column>=0){
            Component rendered=prepareRenderer(getCellRenderer(row,column),row,column);
            Rectangle cell=getCellRect(row,column,false);
            if(rendered instanceof JLabel label && label.getPreferredSize().width>cell.width)
                return label.getText();
        }
        return super.getToolTipText(event);
    }
}
