package nz.ac.aut.pdc.p2;

import java.awt.Dimension;
import java.awt.Component;
import java.awt.GridLayout;
import java.awt.Rectangle;
import javax.swing.*;

/** Inventory fields use one column on a narrow desk; the page scrolls with the reading order. */
final class InventoryFormBody extends JPanel implements Scrollable {
    private final GridLayout fieldGrid=new GridLayout(0,2,12,7);
    final JPanel fields=DeskForm.card(fieldGrid);

    InventoryFormBody(){
        setLayout(new BoxLayout(this,BoxLayout.PAGE_AXIS));
        setOpaque(false);
    }

    @Override protected void addImpl(Component child,Object constraints,int index){
        if(child instanceof JComponent section)section.setAlignmentX(LEFT_ALIGNMENT);
        super.addImpl(child,constraints,index);
    }

    @Override public void doLayout(){
        // Use the viewport's available width, including its current vertical scrollbar.
        int columns=getWidth()<760?1:2;
        if(columns!=fieldGrid.getColumns()){
            fieldGrid.setColumns(columns);
            fields.revalidate();
        }
        super.doLayout();
    }
    @Override public Dimension getPreferredScrollableViewportSize(){return getPreferredSize();}
    @Override public boolean getScrollableTracksViewportWidth(){return true;}
    @Override public boolean getScrollableTracksViewportHeight(){return false;}
    @Override public int getScrollableUnitIncrement(Rectangle visible,int axis,int direction){return 20;}
    @Override public int getScrollableBlockIncrement(Rectangle visible,int axis,int direction){return Math.max(20,visible.height-20);}

    static void showResult(JTextArea area,String value){
        area.setText(value);
        area.setVisible(!value.isBlank());
    }
}
