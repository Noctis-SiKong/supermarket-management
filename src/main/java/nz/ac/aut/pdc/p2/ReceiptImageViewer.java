package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.function.IntFunction;
import javax.swing.*;

/** One resizable window for the authorized originals of one receipt version. */
final class ReceiptImageViewer extends JFrame {
    private final Desktop ui;
    private final IntFunction<byte[]> readPage;
    private final int count;
    private final JLabel position = DeskForm.named(new JLabel(), "receipt.originalPage");
    private final JLabel magnification = DeskForm.named(new JLabel(), "receipt.originalScale");
    private final JLabel focusHint = new JLabel();
    private final ImageCanvas canvas;
    private final JScrollPane scroll;
    private final JButton previous, next, smaller, larger, restoreFit;
    private static final double MIN_ZOOM = 0.01, MAX_ZOOM = 16;
    private int page;
    private boolean fitting = true;
    private RuntimeException failure;

    static int showOriginal(DeskForm owner, int count, int start, IntFunction<byte[]> readPage) {
        if (start < 0 || start >= count) throw new IllegalArgumentException("Image unavailable / 图片不可用");
        var viewer = new ReceiptImageViewer(owner, count, readPage);
        var loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
        viewer.addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent e) { loop.exit(); }
        });
        boolean enabled = owner.ui.isEnabled();
        try {
            viewer.load(start);
            // Keep the receipt and its edit session in place while the native frame can maximize.
            owner.ui.setEnabled(false);
            viewer.setVisible(true);
            loop.enter();
            if (viewer.failure != null) throw viewer.failure;
            return viewer.page;
        } finally {
            viewer.dispose();
            owner.ui.setEnabled(enabled);
            owner.ui.toFront();
            viewer.canvas.release();
        }
    }

    private ReceiptImageViewer(DeskForm owner, int count, IntFunction<byte[]> readPage) {
        super(owner.ui.t("Original delivery images", "票据原图"), owner.ui.getGraphicsConfiguration());
        this.ui = owner.ui;
        this.count = count;
        this.readPage = readPage;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setResizable(true);
        setIconImages(ui.getIconImages());
        canvas = DeskForm.named(new ImageCanvas(ui.t("Cannot display image", "无法显示图片")), "receipt.originalView");
        scroll = DeskForm.named(new JScrollPane(canvas), "receipt.originalScroll");
        scroll.getViewport().setBackground(DeskForm.CANVAS);
        scroll.getHorizontalScrollBar().setUnitIncrement(32);
        scroll.getVerticalScrollBar().setUnitIncrement(32);
        scroll.getViewport().addComponentListener(new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent e) { if (fitting) fit(); }
        });

        previous = button(new PageArrow(false), "Previous image", "上一张", "previous", () -> load(page - 1));
        next = button(new PageArrow(true), "Next image", "下一张", "next", () -> load(page + 1));
        JLayeredPane imageArea = new JLayeredPane() {
            @Override public void doLayout() {
                scroll.setBounds(0, 0, getWidth(), getHeight());
                scroll.doLayout();
                Rectangle area = scroll.getViewport().getBounds();
                int y = area.y + (area.height - PageArrow.HEIGHT) / 2;
                previous.setBounds(area.x + 8, y, PageArrow.WIDTH, PageArrow.HEIGHT);
                next.setBounds(area.x + area.width - 8 - PageArrow.WIDTH, y, PageArrow.WIDTH, PageArrow.HEIGHT);
            }
        };
        imageArea.add(scroll, JLayeredPane.DEFAULT_LAYER);
        imageArea.add(previous, JLayeredPane.PALETTE_LAYER);
        imageArea.add(next, JLayeredPane.PALETTE_LAYER);
        add(imageArea, BorderLayout.CENTER);

        Box status = Box.createHorizontalBox();
        status.add(Box.createHorizontalStrut(8));
        position.setFont(position.getFont().deriveFont(Font.BOLD));
        status.add(position);
        status.add(Box.createHorizontalStrut(12));
        status.add(magnification);
        status.add(Box.createHorizontalStrut(12));
        focusHint.setForeground(DeskForm.MUTED);
        status.add(focusHint);
        status.add(Box.createHorizontalGlue());
        JPanel zoom = new JPanel(new FlowLayout(FlowLayout.TRAILING, 3, 0));
        zoom.add(restoreFit = button(new JButton(ToolIcon.FIT), "Fit to window", "恢复整张", "fit", this::fit));
        zoom.add(smaller = button(new JButton(ToolIcon.SMALLER), "Zoom out", "缩小", "smaller", () -> zoom(canvas.scale / 1.5)));
        zoom.add(larger = button(new JButton(ToolIcon.LARGER), "Zoom in", "放大", "larger", () -> zoom(canvas.scale * 1.5)));
        zoom.add(button(new JButton("100%"), "Original size (100%)", "原始大小（100%）", "actual", () -> zoom(1)));
        for (Component item : zoom.getComponents()) {
            JButton tool = (JButton)item;
            tool.putClientProperty("JButton.buttonType", "toolBarButton");
            tool.setMargin(new Insets(4, 7, 4, 7));
            int width = 33;
            if (tool.getIcon() == null) {
                Insets insets = tool.getInsets();
                int textWidth = tool.getFontMetrics(tool.getFont()).stringWidth(tool.getText());
                // Allow for fractional display scaling when the text is painted on screen.
                width = Math.max(tool.getPreferredSize().width, textWidth + insets.left + insets.right + 8);
            }
            tool.setPreferredSize(new Dimension(width, 32));
        }
        JPanel controls = new JPanel(new BorderLayout(8, 0));
        controls.setBorder(BorderFactory.createEmptyBorder(3, 4, 3, 5));
        controls.add(status, BorderLayout.CENTER);
        controls.add(zoom, BorderLayout.LINE_END);
        add(controls, BorderLayout.SOUTH);
        Rectangle usable = screenArea();
        setMinimumSize(new Dimension(Math.min(520, usable.width), Math.min(320, usable.height)));
        setSize(Math.min(usable.width, Math.min(950, Math.max(600, ui.getWidth() - 40))),
                Math.min(usable.height, Math.min(700, Math.max(420, ui.getHeight() - 60))));
        setLocationRelativeTo(ui);
        getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        bindPageKey(KeyEvent.VK_LEFT, previous);
        bindPageKey(KeyEvent.VK_RIGHT, next);
    }

    private void bindPageKey(int key, JButton button) {
        KeyStroke stroke = KeyStroke.getKeyStroke(key, 0);
        java.awt.event.ActionListener turn = event -> { if (button.isEnabled()) button.doClick(0); };
        getRootPane().registerKeyboardAction(turn, stroke, JComponent.WHEN_IN_FOCUSED_WINDOW);
        // The scroll pane normally consumes these keys when the image viewport has focus.
        scroll.registerKeyboardAction(turn, stroke, JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
        scroll.registerKeyboardAction(turn, stroke, JComponent.WHEN_FOCUSED);
        scroll.getHorizontalScrollBar().registerKeyboardAction(turn, stroke, JComponent.WHEN_FOCUSED);
        scroll.getVerticalScrollBar().registerKeyboardAction(turn, stroke, JComponent.WHEN_FOCUSED);
    }

    private JButton button(JButton result, String en, String zh, String name, Runnable action) {
        DeskForm.named(result, "receipt.original." + name);
        String label = ui.t(en, zh);
        result.setToolTipText(label);
        result.getAccessibleContext().setAccessibleName(label);
        result.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent e) { focusHint.setText(label); }
            @Override public void focusLost(FocusEvent e) { focusHint.setText(""); }
        });
        result.addActionListener(e -> {
            try { action.run(); }
            catch (RuntimeException ex) { failure = ex; dispose(); }
        });
        return result;
    }

    private void load(int index) {
        // Never paginate from cached BLOBs. A clerk's correction round can close while this window is open.
        canvas.release();
        try { canvas.setSource(new ReceiptPictures.Source(readPage.apply(index))); }
        catch (IOException e) { throw new IllegalArgumentException("Cannot display image / 无法显示图片", e); }
        page = index;
        position.setText((page + 1) + " / " + count);
        boolean leavePrevious = previous.isFocusOwner() && page == 0;
        boolean leaveNext = next.isFocusOwner() && page == count - 1;
        previous.setEnabled(page > 0);
        next.setEnabled(page + 1 < count);
        previous.setVisible(previous.isEnabled());
        next.setVisible(next.isEnabled());
        fit();
        scroll.getViewport().setViewPosition(new Point());
        if (leavePrevious && next.isVisible()) next.requestFocusInWindow();
        if (leaveNext && previous.isVisible()) previous.requestFocusInWindow();
    }

    private void fit() {
        if (canvas.source == null) return;
        fitting = true;
        boolean leaveRestore = restoreFit.isFocusOwner();
        restoreFit.setVisible(false);
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_NEVER);
        scroll.doLayout();
        Dimension port = scroll.getViewport().getExtentSize();
        if (port.width < 1 || port.height < 1) return;
        Dimension image = canvas.source.size();
        canvas.scaleTo(Math.min((double)port.width / image.width, (double)port.height / image.height));
        scroll.getViewport().setViewPosition(new Point());
        showScale();
        if (leaveRestore) (larger.isEnabled() ? larger : smaller).requestFocusInWindow();
    }

    private void zoom(double newScale) {
        fitting = false;
        restoreFit.setVisible(true);
        Rectangle old = canvas.imageBounds(), visible = canvas.getVisibleRect();
        double x = (visible.getCenterX() - old.x) / canvas.scale;
        double y = (visible.getCenterY() - old.y) / canvas.scale;
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        scroll.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        canvas.scaleTo(Math.max(MIN_ZOOM, Math.min(newScale, MAX_ZOOM)));
        validate();
        Rectangle image = canvas.imageBounds();
        Dimension port = scroll.getViewport().getExtentSize();
        canvas.scrollRectToVisible(new Rectangle((int)Math.round(image.x + x * canvas.scale - port.width / 2.0),
                (int)Math.round(image.y + y * canvas.scale - port.height / 2.0), port.width, port.height));
        showScale();
    }

    private void showScale() {
        String percent = Math.round(100 * canvas.scale) + "%";
        magnification.setText(fitting ? ui.t("Fit", "适应") + " · " + percent : percent);
        smaller.setEnabled(canvas.scale > MIN_ZOOM);
        larger.setEnabled(canvas.scale < MAX_ZOOM);
    }

    private Rectangle screenArea() {
        GraphicsConfiguration gc = getGraphicsConfiguration();
        Rectangle screen = gc.getBounds();
        Insets in = Toolkit.getDefaultToolkit().getScreenInsets(gc);
        return new Rectangle(screen.x + in.left, screen.y + in.top,
                screen.width - in.left - in.right, screen.height - in.top - in.bottom);
    }

    /** A stable hit target beside the image, including when the scroll bars appear. */
    private static final class PageArrow extends JButton {
        static final int WIDTH = 44, HEIGHT = 48;
        private final boolean forward;

        PageArrow(boolean forward) {
            this.forward = forward;
            setOpaque(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setRolloverEnabled(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D)graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.translate(getWidth() / 2, getHeight() / 2);
                boolean active = isFocusOwner() || getModel().isRollover();
                g.setColor(new Color(21, 55, 48, getModel().isPressed() ? 246 : active ? 222 : 155));
                g.fillOval(-19, -19, 38, 38);
                g.setColor(Color.WHITE);
                if (isFocusOwner()) {
                    g.setStroke(new BasicStroke(1.5f));
                    g.drawOval(-16, -16, 32, 32);
                }
                g.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                int direction = forward ? 1 : -1;
                g.drawPolyline(new int[]{-3 * direction, 4 * direction, -3 * direction}, new int[]{-7, 0, 7}, 3);
            } finally { g.dispose(); }
        }
    }

    private enum ToolIcon implements Icon {
        SMALLER, LARGER, FIT;

        @Override public int getIconWidth() { return 20; }
        @Override public int getIconHeight() { return 20; }
        @Override public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D g = (Graphics2D)graphics.create();
            try {
                g.translate(x, y);
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(component.isEnabled() ? DeskForm.INK : DeskForm.MUTED);
                g.setStroke(new BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                if (this == FIT) {
                    for (int i = 0; i < 4; i++) {
                        g.drawPolyline(new int[]{2, 2, 6}, new int[]{6, 2, 2}, 3);
                        g.rotate(Math.PI / 2, 10, 10);
                    }
                    g.drawRect(6, 7, 8, 6);
                } else {
                    g.drawOval(2, 2, 12, 12);
                    g.drawLine(13, 13, 18, 18);
                    g.drawLine(5, 8, 11, 8);
                    if (this == LARGER) g.drawLine(8, 5, 8, 11);
                }
            } finally { g.dispose(); }
        }
    }

    /** Render only the visible source rectangle. Large compressed scans need no full-size raster. */
    static final class ImageCanvas extends JPanel {
        private final String readError;
        private ReceiptPictures.Source source;
        private double scale = 1;
        private Rectangle decoded;
        private BufferedImage pixels;

        ImageCanvas(String readError) {
            this.readError = readError;
            setBackground(DeskForm.CANVAS);
        }

        private void setSource(ReceiptPictures.Source source) {
            this.source = source;
            scaleTo(1);
        }

        private void release() {
            decoded = null;
            pixels = null;
            if (source != null) {
                try { source.close(); }
                catch (IOException e) { throw new IllegalStateException("Cannot close image / 无法关闭图片", e); }
                finally { source = null; }
            }
            repaint();
        }

        private void scaleTo(double factor) {
            scale = factor;
            decoded = null;
            pixels = null;
            setPreferredSize(new Dimension(scaled(source.size().width), scaled(source.size().height)));
            revalidate();
            repaint();
        }

        private int scaled(int original) {
            return (int)Math.max(1, Math.min(Integer.MAX_VALUE, Math.round(original * scale)));
        }

        Rectangle imageBounds() {
            Dimension image = getPreferredSize();
            return new Rectangle(Math.max(0, (getWidth() - image.width) / 2),
                    Math.max(0, (getHeight() - image.height) / 2), image.width, image.height);
        }

        @Override protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (source == null) return;
            Rectangle frame = imageBounds();
            Rectangle visible = getVisibleRect().intersection(frame);
            if (visible.isEmpty()) return;
            Dimension original = source.size();
            double sx = (double) original.width / frame.width, sy = (double) original.height / frame.height;
            int left = (int)Math.floor((visible.x - frame.x) * sx);
            int top = (int)Math.floor((visible.y - frame.y) * sy);
            int right = Math.min(original.width, (int)Math.ceil((visible.getMaxX() - frame.x) * sx));
            int bottom = Math.min(original.height, (int)Math.ceil((visible.getMaxY() - frame.y) * sy));
            Rectangle piece = new Rectangle(left, top, right - left, bottom - top);
            if (!piece.equals(decoded)) {
                try { pixels = source.read(piece, scale); }
                catch (IOException e) { pixels = null; }
                decoded = piece;
            }
            if (pixels == null) { graphics.drawString(readError, visible.x + 8, visible.y + 24); return; }
            Graphics2D g = (Graphics2D)graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                int x1 = frame.x + (int)Math.round(left / sx), y1 = frame.y + (int)Math.round(top / sy);
                int x2 = frame.x + (int)Math.round(right / sx), y2 = frame.y + (int)Math.round(bottom / sy);
                g.drawImage(pixels, x1, y1, x2 - x1, y2 - y1, null);
            } finally { g.dispose(); }
        }
    }
}
