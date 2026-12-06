package nz.ac.aut.pdc.p2;

import java.awt.*;
import javax.swing.*;

/** Keeps the selected record and its form mounted when the available work area changes. */
final class ListDetailPane extends JPanel {
    private final JComponent list;
    private final JComponent detail;

    ListDetailPane(JComponent list,JComponent detail) {
        super(null);
        this.list=list;
        this.detail=detail;
        setOpaque(false);
        add(list);
        add(detail);
    }

    @Override public void doLayout() {
        int width=getWidth(),height=getHeight(),gap=14;
        if(width>=830) {
            int left=(width-gap)*44/100;
            list.setBounds(0,0,left,height);
            detail.setBounds(left+gap,0,width-left-gap,height);
        } else {
            int top=Math.min(210,Math.max(110,(height-gap)*42/100));
            list.setBounds(0,0,width,top);
            detail.setBounds(0,top+gap,width,Math.max(0,height-top-gap));
        }
    }
}
