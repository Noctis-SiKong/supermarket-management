package nz.ac.aut.pdc.p2;

import java.awt.Component;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.Rectangle;
import javax.swing.*;

/** Inventory fields use one column on a narrow desk; the page scrolls with the reading order. */
final class InventoryFormBody extends JPanel implements Scrollable {
    private final java.util.List<JPanel> fieldCards=new java.util.ArrayList<>();
    final JPanel fields=fieldCard();

    InventoryFormBody(){
        setLayout(new BoxLayout(this,BoxLayout.PAGE_AXIS));
        setOpaque(false);
    }

    JPanel fieldCard(){
        JPanel card=DeskForm.card(new GridLayout(0,2,12,7));
        fieldCards.add(card);
        return card;
    }

    @Override protected void addImpl(Component child,Object constraints,int index){
        if(child instanceof JComponent section)section.setAlignmentX(LEFT_ALIGNMENT);
        super.addImpl(child,constraints,index);
    }

    @Override public void doLayout(){
        // Use the viewport's available width, including its current vertical scrollbar.
        int columns=getWidth()<760?1:2;
        for(JPanel card:fieldCards){
            GridLayout grid=(GridLayout)card.getLayout();
            if(columns!=grid.getColumns()){
                grid.setColumns(columns);
                card.revalidate();
            }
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
