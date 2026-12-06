package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.swing.*;

/** Decode a saved receipt from its bytes, independent of the original workstation path. */
final class ReceiptPictures {
    private ReceiptPictures() {}

    static ImageIcon preview(byte[] bytes, int width, int height) {
        try (Source source = new Source(bytes)) {
            Dimension original = source.size();
            double scale = Math.min((double) width / original.width, (double) height / original.height);
            int w = Math.max(1, (int) Math.round(original.width * scale));
            int h = Math.max(1, (int) Math.round(original.height * scale));
            BufferedImage sampled = source.read(new Rectangle(original), scale);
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

    /** The short and long receipt tiers keep their height when switching among images. */
    static final class Preview extends JLabel {
        private byte[] original;
        private int fittedWidth, fittedHeight;

        Preview() {
            super(" ", SwingConstants.CENTER);
            setPreferredSize(new Dimension(250, 154));
            setOpaque(true);
            setBackground(DeskForm.CANVAS);
            setForeground(DeskForm.MUTED);
            setBorder(BorderFactory.createLineBorder(DeskForm.RULE));
        }

        void sizeFor(int lineCount, boolean narrow, int pageHeight) {
            int height = 154;
            if (lineCount >= ReceiptLineNavigator.SEARCH_THRESHOLD) {
                height = narrow ? Math.max(200, Math.min(282, (pageHeight - 88) / 2))
                        : Math.max(240, Math.min(440, pageHeight - 202));
            }
            if (getPreferredSize().height != height) {
                setPreferredSize(new Dimension(250, height));
                revalidate();
            }
        }

        void display(byte[] bytes) {
            original = bytes;
            rescale();
        }

        @Override public void setBounds(int x, int y, int width, int height) {
            super.setBounds(x, y, width, height);
            if (original != null && (width != fittedWidth || height != fittedHeight)) rescale();
        }

        private void rescale() {
            fittedWidth = getWidth();
            fittedHeight = getHeight();
            int margin = 16;
            setIcon(original != null && fittedWidth > margin && fittedHeight > margin
                    ? preview(original, fittedWidth - margin, fittedHeight - margin) : null);
        }
    }

    static final class Source implements AutoCloseable {
        private final MemoryCacheImageInputStream stream;
        private final ImageReader reader;
        private final Dimension size;

        Source(byte[] bytes) throws IOException {
            stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes));
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                stream.close();
                throw new IOException("Unrecognized image");
            }
            reader = readers.next();
            try {
                reader.setInput(stream, false, true);
                size = new Dimension(reader.getWidth(0), reader.getHeight(0));
            } catch (IOException | RuntimeException e) {
                close();
                throw e;
            }
        }

        Dimension size() { return size; }

        BufferedImage read(Rectangle region, double scale) throws IOException {
            var options = reader.getDefaultReadParam();
            options.setSourceRegion(region);
            int sample = Math.max(1, (int) (0.5 / scale));
            options.setSourceSubsampling(sample, sample, 0, 0);
            return reader.read(0, options);
        }

        @Override public void close() throws IOException {
            try { reader.dispose(); } finally { stream.close(); }
        }
    }
}
