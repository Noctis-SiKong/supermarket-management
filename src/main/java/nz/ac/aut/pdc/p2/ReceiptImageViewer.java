package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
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
    private final ImageCanvas canvas;
    private final JScrollPane scroll;
    private final JButton previous, next, smaller, larger;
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

        JPanel pages = new JPanel(new FlowLayout(FlowLayout.LEADING, 6, 4));
        pages.add(previous = button("Previous", "上一张", "previous", () -> load(page - 1)));
        pages.add(position);
        pages.add(next = button("Next", "下一张", "next", () -> load(page + 1)));
        JPanel zoom = new JPanel(new FlowLayout(FlowLayout.LEADING, 6, 4));
        zoom.add(smaller = button("Zoom out", "缩小", "smaller", () -> zoom(canvas.scale / 1.5)));
        zoom.add(larger = button("Zoom in", "放大", "larger", () -> zoom(canvas.scale * 1.5)));
        zoom.add(button("Fit to window", "适应窗口", "fit", this::fit));
        zoom.add(button("100%", "100%", "actual", () -> zoom(1)));
        zoom.add(magnification);
        add(pages, BorderLayout.NORTH);
        add(scroll, BorderLayout.CENTER);
        add(zoom, BorderLayout.SOUTH);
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
    }

    private JButton button(String en, String zh, String name, Runnable action) {
        var result = DeskForm.named(new JButton(ui.t(en, zh)), "receipt.original." + name);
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
        previous.setEnabled(page > 0);
        next.setEnabled(page + 1 < count);
        fit();
        scroll.getViewport().setViewPosition(new Point());
    }

    private void fit() {
        if (canvas.source == null) return;
        fitting = true;
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_NEVER);
        Dimension port = scroll.getViewport().getExtentSize();
        if (port.width < 1 || port.height < 1) return;
        Dimension image = canvas.source.size();
        canvas.scaleTo(Math.min((double)port.width / image.width, (double)port.height / image.height));
        scroll.getViewport().setViewPosition(new Point());
        showScale();
    }

    private void zoom(double newScale) {
        fitting = false;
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
