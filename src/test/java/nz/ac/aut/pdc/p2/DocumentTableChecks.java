package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import javax.swing.*;
import javax.swing.table.*;

/** Check the rendered header, the two ends of each table viewport, and the user's authorized cell text. */
final class DocumentTableChecks {
    private DocumentTableChecks(){}

    static void onPage(GuiDriver g,String state,String capture,boolean showRight) throws Exception {
        String id=switch(state){
            case "voucher" -> "after.scope";
            case "aftersale-lines" -> "after.items";
            case "history-documents" -> "history.list";
            case "history-movements" -> "history.movements";
            case "reconcile" -> "recovery.results";
            default -> null;
        };
        if(id==null)return;
        JTable table=g.table(id);
        JScrollPane pane=g.edt(()->(JScrollPane)SwingUtilities.getAncestorOfClass(JScrollPane.class,table));
        Point start=g.edt(()->pane.getViewport().getViewPosition());
        Rectangle outer=g.edt(()->SwingUtilities.convertRectangle(pane,pane.getVisibleRect(),g.ui));
        g.edt(()->{
            JTableHeader header=table.getTableHeader();
            for(int i=0;i<table.getColumnCount();i++){
                TableColumn column=table.getColumnModel().getColumn(i);
                TableCellRenderer renderer=column.getHeaderRenderer()==null?header.getDefaultRenderer():column.getHeaderRenderer();
                Component label=renderer.getTableCellRendererComponent(table,column.getHeaderValue(),false,false,-1,i);
                g.check(column.getWidth()>=label.getPreferredSize().width,capture+" "+column.getHeaderValue()
                        +" heading "+label.getPreferredSize().width+" px in "+column.getWidth()+" px");
                int width=column.getWidth();
                String title=column.getHeaderValue().toString();
                int actual=headerInk(header,i,width),full=headerInk(header,i,width+64);
                g.check(actual>0&&actual==full,capture+" "+title+" painted the complete header glyphs ("+actual+"/"+full+" pixels)");
            }
            return null;
        });
        for(boolean last:new boolean[]{false,true}){
            g.edt(()->{
                var bar=pane.getHorizontalScrollBar();
                bar.setValue(last?bar.getMaximum():bar.getMinimum());
                return null;
            });
            g.edt(()->{
                int i=last?table.getColumnCount()-1:0;
                var header=table.getTableHeader();
                Rectangle column=header.getHeaderRect(i), visible=header.getVisibleRect();
                int x=pane.getViewport().getViewPosition().x;
                g.check(column.x>=visible.x&&column.x+column.width<=visible.x+visible.width
                                &&x==pane.getColumnHeader().getViewPosition().x
                                &&outer.equals(SwingUtilities.convertRectangle(pane,pane.getVisibleRect(),g.ui)),
                        capture+" "+(last?"last":"first")+" heading "+table.getColumnModel().getColumn(i).getHeaderValue()
                                +" fully accessible at table offset "+x+", stationary pane "+outer);
                if(table.getRowCount()>0)checkVisibleCells(g,table,capture);
                return null;
            });
            if(last&&showRight&&(state.equals("voucher")||state.equals("aftersale-lines")))g.shot(capture+"-last-columns");
        }
        g.edt(()->{pane.getViewport().setViewPosition(start);return null;});
    }

    private static int headerInk(JTableHeader header,int index,int width) {
        // Paint the attached, themed header (including FlatLaf's paint-time insets)
        // at the real width and expanded, restoring it before returning to the EDT.
        TableColumn column=header.getColumnModel().getColumn(index);
        int height=header.getHeight(),original=column.getWidth();
        Dimension size=header.getSize();
        BufferedImage image=new BufferedImage(width,height,BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics=image.createGraphics();
        try{
            column.setWidth(width);header.setSize(size.width+width-original,height);
            graphics.translate(-header.getHeaderRect(index).x,0);
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            header.paint(graphics);
        }finally{graphics.dispose();column.setWidth(original);header.setSize(size);}
        int threshold=(header.getForeground().getGreen()+header.getBackground().getGreen())/2;
        int pixels=0;
        for(int y=2;y<height-2;y++)for(int x=1;x<width-1;x++)
            if(((image.getRGB(x,y)>>8)&255)<threshold)pixels++;
        return pixels;
    }

    private static void checkVisibleCells(GuiDriver g,JTable table,String capture)throws Exception {
        Rectangle visible=table.getVisibleRect();
        for(int col=0;col<table.getColumnCount();col++){
            Rectangle cell=table.getCellRect(0,col,false),area=cell.intersection(visible);
            if(area.isEmpty())continue;
            Component rendered=table.prepareRenderer(table.getCellRenderer(0,col),0,col);
            if(!(rendered instanceof JLabel label)||label.getPreferredSize().width<=cell.width)continue;
            MouseEvent hover=new MouseEvent(table,MouseEvent.MOUSE_MOVED,0,0,area.x+area.width/2,area.y+area.height/2,0,false);
            String tooltip=table.getToolTipText(hover);
            g.check(label.getText().equals(tooltip),capture+" full authorized text for "
                    +table.getColumnModel().getColumn(col).getHeaderValue()+": "+tooltip);
        }
    }
}
