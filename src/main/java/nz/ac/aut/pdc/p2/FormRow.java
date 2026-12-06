package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import javax.swing.*;

/** Wraps a form in reading order, aligning buttons with the controls below their labels. */
final class FormRow extends JPanel {
    private static final int H_GAP = 8, V_GAP = 4;

    FormRow() {
        super(null);
        setOpaque(false);
        setAlignmentX(LEFT_ALIGNMENT);
    }

    @Override public Dimension getPreferredSize() {
        return rows(getWidth() > 0 ? getWidth() : Integer.MAX_VALUE, false);
    }

    @Override public Dimension getMinimumSize() {
        return new Dimension(0, getPreferredSize().height);
    }

    @Override public Dimension getMaximumSize() {
        return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
    }

    @Override public void doLayout() {
        rows(getWidth(), true);
    }

    private Dimension rows(int width, boolean place) {
        Insets in = getInsets();
        int left = in.left + H_GAP;
        int available = Math.max(1, width - left - in.right - H_GAP);
        int y = in.top + V_GAP, occupied = 0, natural = 0;
        List<Component> line = new ArrayList<>();
        for (Component child : getComponents()) {
            if (!child.isVisible()) continue;
            int preferred = child.getPreferredSize().width;
            natural += (natural == 0 ? 0 : H_GAP) + preferred;
            int childWidth = Math.min(available, preferred);
            if (!line.isEmpty() && occupied + H_GAP + childWidth > available) {
                y += layoutLine(line, left, y, available, place) + V_GAP;
                line.clear();
                occupied = 0;
            }
            occupied += (line.isEmpty() ? 0 : H_GAP) + childWidth;
            line.add(child);
        }
        y += layoutLine(line, left, y, available, place);
        return new Dimension(left + natural + H_GAP + in.right, y + V_GAP + in.bottom);
    }

    private static int controlCenter(Component child, int height) {
        if (child instanceof JComponent field && field.getClientProperty("fieldLabel") instanceof JLabel label) {
            int caption = label.getPreferredSize().height + ((BorderLayout) field.getLayout()).getVgap();
            return caption + (height - caption) / 2;
        }
        return height / 2;
    }

    private static int layoutLine(List<Component> line, int x, int y, int available, boolean place) {
        int above = 0, below = 0;
        for (Component child : line) {
            int height = child.getPreferredSize().height;
            int center = controlCenter(child, height);
            above = Math.max(above, center);
            below = Math.max(below, height - center);
        }
        if (place) for (Component child : line) {
            Dimension size = child.getPreferredSize();
            int width = Math.min(available, size.width);
            child.setBounds(x, y + above - controlCenter(child, size.height), width, size.height);
            x += width + H_GAP;
        }
        return above + below;
    }
}
