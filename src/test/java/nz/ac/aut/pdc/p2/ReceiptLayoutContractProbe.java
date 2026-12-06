package nz.ac.aut.pdc.p2;
import java.awt.*;
import java.util.List;
import javax.swing.*;
import java.util.Map;

/** Verify the previously accepted receipt layout against the retained review database. */
public final class ReceiptLayoutContractProbe {
    static Rectangle frame(Component component, Component target) {
        return SwingUtilities.convertRectangle(component, new Rectangle(component.getSize()), target);
    }
    static Rectangle text(GuiDriver g, JLabel label) throws Exception {
        Insets in = label.getInsets();
        Rectangle available = new Rectangle(in.left,in.top,label.getWidth()-in.left-in.right,label.getHeight()-in.top-in.bottom);
        Rectangle glyphs = new Rectangle();
        String drawn = SwingUtilities.layoutCompoundLabel(label,label.getFontMetrics(label.getFont()),label.getText(),label.getIcon(),
                label.getVerticalAlignment(),label.getHorizontalAlignment(),label.getVerticalTextPosition(),label.getHorizontalTextPosition(),
                available,new Rectangle(),glyphs,label.getIconTextGap());
        g.check(drawn.equals(label.getText()) && label.getVisibleRect().contains(glyphs), "Full text visible: "+label.getText());
        return SwingUtilities.convertRectangle(label,glyphs,g.ui);
    }
    public static void main(String[] args) {
        GuiDriver.launch(args,(g,stage)->{
            g.login("manager.demo");
            g.click("nav.inventory");g.tab("inventory.tabs",0);
            g.type("receipt.id","RCV-001030");g.click("receipt.open");
            for (String lang : List.of("zh","en")) {
                g.click("language."+lang);
                for (int width : List.of(740,1160)) {
                    int height=width==740?690:780;
                    g.edt(()->{g.ui.setSize(width,height);g.ui.validate();return null;});
                    if(width==740)g.tab("receipt.narrow",0);
                    g.edt(()->{
                        JTable table=g.table("receipt.lines");
                        table.setRowSelectionInterval(16,16);
                        JScrollPane grid=(JScrollPane)SwingUtilities.getAncestorOfClass(JScrollPane.class,table);
                        grid.getVerticalScrollBar().setValue(table.getCellRect(16,0,true).y);
                        g.ui.validate();return null;
                    });
                    g.edt(()->{
                        JTable t=g.table("receipt.lines");
                        JScrollPane grid=(JScrollPane)SwingUtilities.getAncestorOfClass(JScrollPane.class,t);
                        JViewport outer=((JScrollPane)SwingUtilities.getAncestorOfClass(JScrollPane.class,grid)).getViewport();
                        JComponent card=(JComponent)grid.getParent().getParent();
                        Point offset=SwingUtilities.convertPoint(card,0,0,outer.getView());
                        outer.setViewPosition(new Point(0,Math.max(0,offset.y-5)));return null;
                    });
                    g.edt(()->{
                        JTable t=g.table("receipt.lines");
                        JViewport v=(JViewport)t.getParent();
                        Rectangle row=t.getCellRect(16,0,true);
                        v.setViewPosition(new Point(0,Math.max(0,Math.min(row.y,t.getHeight()-v.getExtentSize().height))));
                        g.check(t.getVisibleRect().contains(row),"Selected barcode on screen at row 17");
                        return null;
                    });
                    g.edt(()->{
                        JLabel state=(JLabel)g.component("receipt.state");
                        Container meta=state.getParent();
                        while(!(meta.getLayout() instanceof BorderLayout)) meta=meta.getParent();
                        JLabel title=(JLabel)((BorderLayout)meta.getLayout()).getLayoutComponent(BorderLayout.WEST);
                        JPanel summary=(JPanel)meta.getParent().getComponent(1);
                        JLabel staff=(JLabel)((BorderLayout)summary.getLayout()).getLayoutComponent(BorderLayout.CENTER);
                        JLabel count=(JLabel)g.component("receipt.lineCount");
                        JTable table=g.table("receipt.lines");
                        JScrollPane grid=(JScrollPane)SwingUtilities.getAncestorOfClass(JScrollPane.class,table);
                        Component card=grid.getParent().getParent();
                        Rectangle badge=frame(state,g.ui), badgeText=text(g,state), name=text(g,title), subtitle=text(g,staff), footer=text(g,count);
                        Rectangle gridBounds=frame(grid,g.ui), cardBounds=frame(card,g.ui);
                        g.check(state.getText().equals(lang.equals("zh")?"待审核":"Pending review")
                                && staff.getText().contains(g.visibleId("RCV-001030")) && staff.getText().contains("2026-12-06"),
                                "Correct pending state and document identity");
                        g.check(name.x+name.width < badge.x && badge.y+badge.height <= subtitle.y
                                && state.getVisibleRect().equals(new Rectangle(state.getSize())) && badge.contains(badgeText),
                                "Complete pill, aligned title, accessible registration information");
                        g.check(table.getSelectedRow()==16 && table.getValueAt(16,1).equals("82108017") && table.getRowHeight(16)==30
                                && footer.y-gridBounds.y-gridBounds.height==2 && cardBounds.y+cardBounds.height-footer.y-footer.height==8,
                                "Row 17 and 30 px rows; footer gaps 2 and 8 px");
                        g.check(state.getFont().getSize2D()==14f && (!lang.equals("zh") || badge.getSize().equals(new Dimension(63,27))),
                                "Primary receipt badge matches the original size and font: "+badge.getSize()+", "+state.getFont().getSize2D());
                        if(lang.equals("zh")&&width==740) {
                            var c=table.getColumnModel();
                            g.check(c.getColumn(0).getWidth()==317 && c.getColumn(1).getWidth()==176 && c.getColumn(2).getWidth()==139,
                                    "Chinese narrow window product/barcode/quantity 317/176/139");
                        }
                        double scale=g.ui.getGraphicsConfiguration().getDefaultTransform().getScaleY();
                        g.check(scale==1.25, "Windows display scale "+scale);
                        g.log(lang+" "+width+"x"+height+" badge="+badge+" font="+state.getFont().getSize2D()+" text="+badgeText
                            +" heading="+name+" registration="+subtitle+" table="+gridBounds+" footer="+footer+" card="+cardBounds
                            +" colWidths="+table.getColumnModel().getColumn(0).getWidth()+"/"+table.getColumnModel().getColumn(1).getWidth()
                            +"/"+table.getColumnModel().getColumn(2).getWidth()+" range="+count.getText());
                        return null;
                    });
                    g.shot(stage+"-"+lang+"-"+width);
                }
            }
            var receipt=new Receipt(g.ui.store());
            var current=receipt.open(g.ui.session(),"RCV-001030");
            for(int units : List.of(5,6)){
                var lines=current.form().lines().subList(0,units).stream()
                        .map(line->new Receipt.Line(Store.id("RL"),line.barcode(),line.quantity())).toList();
                String target=g.ui.store().number("RCV");
                receipt.save(g.ui.session(),Store.key(),target,0,null,new Receipt.Form(lines,"",List.of()),Map.of());
                var draft=receipt.open(g.ui.session(),target);
                receipt.submit(g.ui.session(),Store.key(),target,draft.version(),draft.round());
                g.type("receipt.id",target);g.click("receipt.open");
                g.check(g.edt(()->g.table("receipt.lines").getRowCount()==units &&
                        ((GuiDriver.find(g.ui,"receipt.lineCount")!=null)==(units>=6))),
                        "Independent "+units+" line pending document: line count visible = "+(units>=6));
            }
            g.click("nav.checkout");
            g.edt(()->{
                Rectangle items=frame(g.component("sale.search"),g.ui);
                Rectangle total=frame(g.component("sale.amount"),g.ui);
                g.check(items.x+items.width<total.x && items.y<total.y+total.height+100,
                        "A checkout at 1160px: entry column "+items+", settlement column "+total);
                return null;
            });
        });
    }
}


