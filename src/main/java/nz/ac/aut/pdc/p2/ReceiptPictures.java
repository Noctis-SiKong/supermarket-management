package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.swing.*;

/** Draw the saved receipt at a uniform preview scale; inspect its original pixels on demand. */
final class ReceiptPictures {
    private ReceiptPictures() {}

    static ImageIcon preview(byte[] bytes, int width, int height) {
        try (Source source = new Source(bytes)) {
            Dimension original = source.size();
            double scale = Math.min((double) width / original.width, (double) height / original.height);
            int w = Math.max(1, (int) Math.round(original.width * scale));
            int h = Math.max(1, (int) Math.round(original.height * scale));
            var options = source.reader.getDefaultReadParam();
            int sample = Math.max(1, (int) (0.5 / scale));
            options.setSourceSubsampling(sample, sample, 0, 0);
            BufferedImage sampled = source.reader.read(0, options);
            BufferedImage result = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = result.createGraphics();
            try {
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                g.drawImage(sampled, 0, 0, w, h, null);
            } finally { g.dispose(); }
            return new ImageIcon(result);
        } catch (IOException e) {
            throw new IllegalArgumentException("Cannot display image / 无法显示图片", e);
        }
    }

    static void showOriginal(DeskForm owner, byte[] bytes, String title) {
        try (Source source = new Source(bytes)) {
            Dimension original = source.size();
            OriginalView view = new OriginalView(source, original, owner.ui.t("Cannot display image", "无法显示图片"));
            JScrollPane scroll = DeskForm.named(new JScrollPane(view), "receipt.originalScroll");
            Dimension window = owner.ui.getSize();
            scroll.setPreferredSize(new Dimension(Math.min(original.width, Math.min(900, window.width - 130)) + 20,
                    Math.min(original.height, Math.min(650, window.height - 180)) + 20));
            scroll.getVerticalScrollBar().setUnitIncrement(32);
            scroll.getHorizontalScrollBar().setUnitIncrement(32);
            String close = owner.ui.t("Close", "关闭");
            JOptionPane.showOptionDialog(owner, scroll, title, JOptionPane.DEFAULT_OPTION,
                    JOptionPane.PLAIN_MESSAGE, null, new Object[]{close}, close);
        } catch (IOException e) {
            throw new IllegalArgumentException("Cannot display image / 无法显示图片", e);
        }
    }

    private static final class Source implements AutoCloseable {
        private final MemoryCacheImageInputStream stream;
        private final ImageReader reader;

        Source(byte[] bytes) throws IOException {
            stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes));
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                stream.close();
                throw new IOException("Unrecognized image");
            }
            reader = readers.next();
            reader.setInput(stream, false, true);
        }

        Dimension size() throws IOException { return new Dimension(reader.getWidth(0), reader.getHeight(0)); }

        @Override public void close() throws IOException {
            try { reader.dispose(); } finally { stream.close(); }
        }
    }

    /** Decode only the piece being inspected. A long compressed scan can be much larger in memory. */
    private static final class OriginalView extends JPanel {
        private final Source source;
        private final Rectangle bounds;
        private final String readError;
        private Rectangle region;
        private BufferedImage pixels;

        OriginalView(Source source, Dimension original, String readError) {
            this.source = source;
            this.readError = readError;
            bounds = new Rectangle(original);
            setName("receipt.originalView");
            setPreferredSize(original);
            setBackground(Color.WHITE);
        }

        @Override protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Rectangle visible = getVisibleRect().intersection(bounds);
            if (visible.isEmpty()) return;
            if (!visible.equals(region)) {
                var options = source.reader.getDefaultReadParam();
                options.setSourceRegion(visible);
                try { pixels = source.reader.read(0, options); }
                catch (IOException e) { pixels = null; }
                region = visible;
            }
            if (pixels == null) g.drawString(readError, visible.x + 8, visible.y + 24);
            else g.drawImage(pixels, region.x, region.y, null);
        }
    }
}
