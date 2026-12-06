package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.nio.file.*;
import java.util.List;
import javax.swing.*;

/** Compare the same two saved deliveries at fixed logical sizes and scroll offsets. */
public final class ReceiptWorkspaceProbe {
    private record Geometry(int top, int height, int rows, Rectangle firstLine, Rectangle approve) {}

    public static void main(String[] args) {
        GuiDriver.launch(args, (g, stage) -> {
            boolean before = stage.equals("receipt-workspace-before");
            g.login("manager.demo");
            g.click("nav.inventory");
            g.tab("inventory.tabs", 0);
            var service = new Receipt(g.ui.store());
            Path metrics = g.output.resolve("workspace.csv");
            Files.writeString(metrics, "language,width,height,receipt,fixedTop,bodyHeight,completeRows,scale\n");
            for (boolean chinese : List.of(true, false)) {
                g.click(chinese ? "language.zh" : "language.en");
                for (int width : List.of(1160, 740)) {
                    int height = width == 1160 ? 780 : 690;
                    g.edt(() -> {g.ui.setSize(width, height); g.ui.validate(); return null;});
                    if (!before && width == 740) {
                        g.check(g.edt(() -> {
                            JComboBox<?> nav = (JComboBox<?>) g.component("nav.modules");
                            return nav.isEnabled() && nav.getVisibleRect().equals(new Rectangle(nav.getSize()))
                                    && nav.getItemCount() >= 5 && "inventory".equals(nav.getSelectedItem());
                        }), "Narrow window has an unobstructed work-area selector with Inventory selected");
                        g.click("nav.history");
                        g.click("nav.inventory");
                        g.check(g.edt(() -> g.component("receipt.queue").isShowing()), "Returned from History using the compact selector");
                    }
                    for (String id : List.of("RCV-001029", "RCV-001030")) {
                        int expected = id.endsWith("30") ? 24 : 1;
                        var saved = service.open(g.ui.session(), id);
                        g.check(saved.status().equals("PENDING_REVIEW") && saved.form().lines().size() == expected
                                && saved.form().images().size() == (expected == 1 ? 2 : 3), "Opened sample " + id
                                + " version " + saved.version() + ", lines " + expected + ", images " + saved.form().images().size());
                        g.type("receipt.id", id);
                        g.click("receipt.open");
                        if (width == 740) g.tab("receipt.narrow", 0);
                        top(g);
                        Geometry atRest = geometry(g);
                        double scale = g.edt(() -> g.ui.getGraphicsConfiguration().getDefaultTransform().getScaleY());
                        String lang = chinese ? "zh" : "en";
                        String prefix = lang + "-" + width + "-" + expected;
                        Files.writeString(metrics, String.join(",", lang, ""+width, ""+height, id, ""+atRest.top(),
                                ""+atRest.height(), ""+atRest.rows(), ""+scale)+"\n", StandardOpenOption.APPEND);
                        g.log("  " + prefix + " top " + atRest.top() + " body " + atRest.height() + " complete rows " + atRest.rows());
                        g.shot(prefix);
                        if (!before) lineCount(g, chinese, expected, prefix);
                        if (expected == 24) feedback(g, before, id, prefix);
                    }
                }
            }
        });
    }

    private static void lineCount(GuiDriver g, boolean chinese, int total, String prefix) throws Exception {
        if (total == 1) {
            g.check(g.edt(() -> GuiDriver.find(g.ui, "receipt.lineCount") == null),
                    "The single-line receipt hides the range indicator");
            return;
        }
        g.edt(() -> {
            JLabel count = (JLabel) g.component("receipt.lineCount");
            // Scroll the receipt page to include the last table rows, the count and the card's bottom edge.
            count.scrollRectToVisible(new Rectangle(0, -60, count.getWidth(), 60 + count.getHeight() + 10));
            return null;
        });
        checkLineCount(g, chinese, total, false);
        JScrollPane scroll = g.edt(() -> (JScrollPane) SwingUtilities.getAncestorOfClass(
                JScrollPane.class, g.table("receipt.lines")));
        int initial = g.edt(() -> scroll.getVerticalScrollBar().getValue());
        g.edt(() -> {
            JTable lines = g.table("receipt.lines");
            scroll.getVerticalScrollBar().setValue(lines.getCellRect(16, 0, true).y);
            return null;
        });
        checkLineCount(g, chinese, total, true);
        g.shot(prefix + "-scrolled");
        g.edt(() -> { scroll.getVerticalScrollBar().setValue(initial); return null; });
        top(g);
    }

    private static void checkLineCount(GuiDriver g, boolean chinese, int total, boolean scrolled) throws Exception {
        g.edt(() -> {
            JTable lines = g.table("receipt.lines");
            JLabel count = (JLabel) g.component("receipt.lineCount");
            Rectangle viewport = ((JViewport) lines.getParent()).getViewRect();
            int first = 0, last = 0;
            for (int row = 0; row < total; row++) {
                if (viewport.intersects(lines.getCellRect(row, 0, true))) {
                    if (first == 0) first = row + 1;
                    last = row + 1;
                }
            }
            String expected = chinese ? "第 " + first + "–" + last + " 行，共 " + total + " 行"
                    : "Lines " + first + "–" + last + " of " + total;
            g.check(first > 0 && (scrolled ? first > 1 : first == 1)
                    && expected.equals(count.getText()) && matchingLabels(g.ui, expected) == 1,
                    "Single receipt line indicator matches table viewport: " + expected + ", displayed " + count.getText());
            var page = (ReceiptPage) SwingUtilities.getAncestorOfClass(ReceiptPage.class, lines);
            var tableScroll = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, lines);
            Rectangle tableBounds = SwingUtilities.convertRectangle(tableScroll, new Rectangle(tableScroll.getSize()), page.linePanel);
            Rectangle indicator = SwingUtilities.convertRectangle(count, new Rectangle(count.getSize()), page.linePanel);
            Insets in = count.getInsets();
            Rectangle area = new Rectangle(in.left, in.top, count.getWidth() - in.left - in.right,
                    count.getHeight() - in.top - in.bottom);
            Rectangle text = new Rectangle();
            String drawn = SwingUtilities.layoutCompoundLabel(count, count.getFontMetrics(count.getFont()), expected, null,
                    count.getVerticalAlignment(), count.getHorizontalAlignment(), count.getVerticalTextPosition(),
                    count.getHorizontalTextPosition(), area, new Rectangle(), text, 0);
            int above = indicator.y + text.y - (tableBounds.y + tableBounds.height);
            int below = page.linePanel.getHeight() - (indicator.y + text.y + text.height);
            g.check(drawn.equals(expected) && count.getVisibleRect().contains(text)
                            && indicator.x + text.x + text.width == tableBounds.x + tableBounds.width,
                    "The full range text is visible at the right edge of the receipt table");
            g.check(above == 2 && below == 8, "Table to range text: " + above + " px; text to card bottom: " + below + " px");
            return null;
        });
    }

    private static int matchingLabels(Component c, String text) {
        if (!c.isShowing()) return 0;
        int matches = c instanceof JLabel label && text.equals(label.getText()) ? 1 : 0;
        if (c instanceof Container group) {
            for (Component child : group.getComponents()) matches += matchingLabels(child, text);
        }
        return matches;
    }

    private static JScrollPane outer(JTable table) {
        JScrollPane scroll = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, table);
        return (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, scroll);
    }

    private static void top(GuiDriver g) throws Exception {
        g.edt(() -> {outer(g.table("receipt.lines")).getViewport().setViewPosition(new Point()); return null;});
        g.edt(() -> {g.ui.validate(); return null;});
    }

    private static Geometry geometry(GuiDriver g) throws Exception {
        return g.edt(() -> {
            JTable table = g.table("receipt.lines");
            JViewport body = outer(table).getViewport();
            Rectangle viewport = SwingUtilities.convertRectangle(body, new Rectangle(body.getSize()), g.ui);
            Rectangle clip = table.getVisibleRect();
            int count = 0;
            for (int row = 0; row < table.getRowCount(); row++) {
                Rectangle cell = table.getCellRect(row, 0, true);
                if (cell.y >= clip.y && cell.y + cell.height <= clip.y + clip.height) count++;
            }
            Component approve = g.component("receipt.approve");
            return new Geometry(viewport.y, viewport.height, count, SwingUtilities.convertRectangle(table,
                    table.getCellRect(0, 0, true), g.ui), SwingUtilities.convertRectangle(approve,
                    new Rectangle(approve.getSize()), g.ui));
        });
    }

    private static void feedback(GuiDriver g, boolean before, String id, String prefix) throws Exception {
        g.edt(() -> {
            JComponent action = (JComponent) g.component("receipt.lookup");
            action.scrollRectToVisible(new Rectangle(action.getSize()));
            g.ui.validate(); return null;
        });
        Geometry quiet = geometry(g);
        g.click("receipt.lookup");
        g.edt(() -> {g.ui.validate(); return null;});
        Geometry shown = geometry(g);
        g.check(g.read("status").contains(before?id:g.visibleId(id)), "Retrieved original " + id + ", before " + quiet + ", shown " + shown);
        g.shot(prefix + "-result");
        if (!before) {
            g.check(quiet.equals(shown), "Showing feedback kept the viewport, first row and approval coordinates");
            g.click("notice.dismiss");
            g.edt(() -> {g.ui.validate(); return null;});
            g.check(geometry(g).equals(shown) && GuiDriver.find(g.ui,"status")==null,
                    "Dismissal kept the row and approval coordinates; receipt " + g.read("receipt.id"));
            g.check(g.read("receipt.id").equals(g.visibleId(id)) && g.table("receipt.lines").getRowCount()==24,
                    "Original details remain available");
            g.edt(() -> {
                JComponent approve = (JComponent) g.component("receipt.approve");
                approve.scrollRectToVisible(new Rectangle(approve.getSize()));
                g.ui.validate(); return null;
            });
            for (String name : List.of("receipt.return", "receipt.approve")) {
                g.check(g.edt(() -> {
                    JComponent b = (JComponent) g.component(name);
                    return b.isEnabled() && b.getVisibleRect().contains(new Rectangle(b.getSize()));
                }), name + " enabled and fully visible");
            }
            g.shot(prefix + "-review");
        }
    }
}
