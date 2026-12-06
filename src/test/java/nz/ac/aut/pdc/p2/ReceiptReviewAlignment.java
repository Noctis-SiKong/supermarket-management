package nz.ac.aut.pdc.p2;

import java.awt.Component;
import java.awt.Container;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JViewport;
import javax.swing.SwingUtilities;

/** Checks actual review controls in the pending receipt used for the bilingual AC02 route. */
final class ReceiptReviewAlignment {
    static void checkLayouts(GuiDriver g) throws Exception {
        checkLayouts(g,"receipt-review-actions");
    }

    static void checkLayouts(GuiDriver g,String filename) throws Exception {
        List<String> failures=new ArrayList<>();
        for (String locale : List.of("zh", "en")) {
            g.click("language."+locale);
            for (boolean narrow : List.of(false, true)) {
                g.edt(()->{g.ui.setSize(narrow?740:1160,narrow?690:780);g.ui.validate();return null;});
                if (narrow) g.tab("receipt.narrow",0);
                String name=filename+"-"+(narrow?"narrow":"wide")+"-"+locale;
                String error=g.edt(()->measure(g,locale,narrow,name));
                g.shot(name);
                if (!error.isEmpty()) failures.add(name+" "+error);
            }
        }
        g.check(failures.isEmpty(),"Review fields and decisions align in all four views. "+String.join(" | ",failures));
    }

    private static String measure(GuiDriver g,String locale,boolean narrow,String name) throws Exception {
        g.ui.validate();
        JComponent opinion=(JComponent)g.component("receipt.reviewOpinion");
        JComponent assignee=(JComponent)g.component("receipt.assignee");
        JButton sendBack=(JButton)g.component("receipt.return");
        JButton approve=(JButton)g.component("receipt.approve");
        JViewport port=(JViewport)SwingUtilities.getAncestorOfClass(JViewport.class,opinion);
        JComponent page=(JComponent)port.getView();
        ReceiptPage receipt=(ReceiptPage)SwingUtilities.getAncestorOfClass(ReceiptPage.class,opinion);
        JLabel opinionLabel=labelFor(page,opinion), assigneeLabel=labelFor(page,assignee);
        if (opinionLabel==null || assigneeLabel==null) throw new AssertionError("Missing review field caption");
        List<JComponent> group=List.of(opinionLabel,assigneeLabel,opinion,assignee,sendBack,approve);

        // A single normal vertical scroll must reveal both field captions, inputs and decisions.
        Rectangle region=bounds(opinion,page);
        for (JComponent control : group) region.add(bounds(control,page));
        if (!narrow) {
            Rectangle withCard=region.union(bounds(receipt.imagePanel,page));
            if(withCard.height<=port.getExtentSize().height)region=withCard;
        }
        int maxY=Math.max(0,page.getHeight()-port.getExtentSize().height);
        int centerY=(int)Math.round(region.getCenterY()-port.getExtentSize().height/2.0);
        port.setViewPosition(new Point(port.getViewPosition().x,Math.min(maxY,Math.max(0,centerY))));
        Rectangle field=bounds(opinion,g.ui), combo=bounds(assignee,g.ui);
        Rectangle back=bounds(sendBack,g.ui), post=bounds(approve,g.ui);
        Rectangle view=SwingUtilities.convertRectangle(port,new Rectangle(port.getExtentSize()),g.ui);
        Rectangle decisions=back.union(post);
        g.log("  "+name+" opinion="+field+" assignee="+combo+" return="+back+" approve="+post+" viewport="+view
                +" decisions="+decisions);

        List<String> errors=new ArrayList<>();
        for (JComponent control : group) {
            Rectangle outer=bounds(control,g.ui);
            if (outer.isEmpty() || !view.contains(outer) || !control.getVisibleRect().equals(new Rectangle(control.getSize())))
                errors.add("clipped "+(control instanceof JLabel label?label.getText():control.getName()));
        }
        if (!sameEdges(field,combo) || field.x+field.width>combo.x) errors.add("fields do not share a row");
        if (!sameEdges(back,post)) errors.add("decision top or bottom edges differ");
        int gap=post.x-back.x-back.width;
        if (gap<0 || gap>24) errors.add("decisions separated or overlapping");
        if (narrow) {
            g.log("  Narrow decisions left="+decisions.x+", opinion left="+field.x);
            if (Math.abs(decisions.x-field.x)>1) errors.add("decision row must start at the opinion field's left edge");
            int rowGap=back.y-field.y-field.height;
            if (rowGap<0 || rowGap>24 || Math.abs(field.height-back.height)>1)
                errors.add("actions do not form a full, equal-height row below the fields");
        } else {
            Rectangle card=bounds(receipt.imagePanel,g.ui);
            int cardGap=decisions.y-card.y-card.height;
            g.log("  Delivery image card="+card+", center="+card.getCenterX()+", decision center="+decisions.getCenterX()+", gap="+cardGap);
            if (!receipt.imagePanel.isShowing() || card.isEmpty() || (region.contains(bounds(receipt.imagePanel,page)) && !view.contains(card))
                    || Math.abs(card.getCenterX()-decisions.getCenterX())>2 || decisions.y<card.y+card.height)
                errors.add("decisions must be centered beneath the visible delivery image card");
            if(receipt.view.form().note().isBlank() && receipt.view.opinion()==null
                    && cardGap>opinionLabel.getHeight()+24)
                errors.add("gap below the image card exceeds the review captions and margins");
            if (!sameEdges(field,back) || !sameEdges(field,post) || combo.x+combo.width>back.x)
                errors.add("actions float above, below or over the input row");
        }
        boolean zh="zh".equals(locale);
        if (!opinionLabel.getText().equals(zh?"审核意见":"Review opinion") ||
                !assigneeLabel.getText().equals(zh?"补正经办人":"Correction assigned to") ||
                !sendBack.getText().equals(zh?"退回补正":"Return for correction") ||
                !approve.getText().equals(zh?"审核通过并入仓":"Approve into warehouse"))
            errors.add("unexpected field or decision label");
        for (JButton button : List.of(sendBack,approve)) {
            Insets inset=button.getInsets();
            if (!button.isEnabled() || button.getFontMetrics(button.getFont()).stringWidth(button.getText())
                    >button.getWidth()-inset.left-inset.right+1) errors.add("disabled or clipped "+button.getText());
        }
        return String.join(", ",errors);
    }

    private static Rectangle bounds(Component component,Component relativeTo) {
        return SwingUtilities.convertRectangle(component,new Rectangle(component.getSize()),relativeTo);
    }

    private static boolean sameEdges(Rectangle first,Rectangle second) {
        return Math.abs(first.y-second.y)<=1 && Math.abs(first.y+first.height-second.y-second.height)<=1;
    }

    private static JLabel labelFor(Container parent,JComponent target) {
        for (Component child : parent.getComponents()) {
            if (child instanceof JLabel label && label.getLabelFor()==target) return label;
            if (child instanceof Container container) {
                JLabel found=labelFor(container,target);
                if (found!=null) return found;
            }
        }
        return null;
    }
}
