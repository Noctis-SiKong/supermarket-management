package nz.ac.aut.pdc.p2;

import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import javax.swing.*;

/** Records the actual operator, tabs and visible action bounds beside each captured workbench frame. */
final class DesktopScreenRecord {
    private DesktopScreenRecord() {}

    static void record(GuiDriver g,String image) throws Exception {
        String row=g.edt(()->{
            Desktop window=g.ui;
            Component identity=GuiDriver.find(window,"identity");
            String actor=identity instanceof JLabel label ? label.getText().replaceAll("<[^>]+>"," ") : "signed-out";
            var tabs=new ArrayList<String>();
            var controls=new ArrayList<String>();
            visit(window,window,tabs,controls);
            return String.join("\t",g.stage,image,actor,window.isChinese()?"zh":"en",
                    window.getWidth()+"x"+window.getHeight(),String.join(" / ",tabs),String.join(" | ",controls))
                    .replace("\r"," ").replace("\n"," ")+"\n";
        });
        Files.writeString(g.output.resolve("screens.tsv"),row,StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,StandardOpenOption.APPEND);
    }

    private static void visit(Component c,Desktop frame,List<String> tabs,List<String> controls) {
        if(!c.isShowing())return;
        if(c instanceof JTabbedPane panes && panes.getSelectedIndex()>=0)tabs.add(panes.getTitleAt(panes.getSelectedIndex()));
        if(c instanceof AbstractButton action && c.getName()!=null && action.getVisibleRect().height>0) {
            Rectangle r=SwingUtilities.convertRectangle(c.getParent(),c.getBounds(),frame);
            controls.add(c.getName()+"["+r.x+","+r.y+" "+r.width+"x"+r.height+(action.isEnabled()?"":" disabled")+"]");
        }
        if(c instanceof Container group)for(Component child:group.getComponents())visit(child,frame,tabs,controls);
    }
}
