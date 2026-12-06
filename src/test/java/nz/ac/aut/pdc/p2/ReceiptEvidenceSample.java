package nz.ac.aut.pdc.p2;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import javax.imageio.ImageIO;

/** Known original delivery notes with four small registration marks for checking the rendered edges. */
record ReceiptEvidenceSample(String title, int width, int height, ReceiptImage original) {
    private static final Color INK = new Color(0x20433D);
    private static final Color RULE = new Color(0xACC3BB);
    private static final Color[] CORNERS = {
        new Color(0x186955), new Color(0x9E5839), new Color(0x3A6488), new Color(0x795782)
    };

    static List<ReceiptEvidenceSample> create() {
        return List.of(make("横式送货单", 1000, 600), make("小幅横式送货单", 200, 120), make("竖式送货单", 600, 1000));
    }

    private static ReceiptEvidenceSample make(String title, int width, int height) {
        boolean landscape = width > height;
        int pageWidth = landscape ? 1000 : 600;
        int pageHeight = landscape ? 600 : 1000;
        var page = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = page.createGraphics();
        try {
            g.scale((double) width / pageWidth, (double) height / pageHeight);
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, pageWidth, pageHeight);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int left = 52;
            int right = pageWidth - left;
            int quantityColumn = right - 110;
            int rowHeight = landscape ? 73 : 104;
            int tableTop = landscape ? 188 : 238;
            label(g, "饮品送货单", left, landscape ? 83 : 109, 58, Font.BOLD);
            label(g, "青禾配送  ·  门店收货联", left, landscape ? 145 : 172, 32, Font.PLAIN);
            g.setColor(new Color(0xE6F0EB));
            g.fillRect(left, tableTop, right - left, rowHeight);
            label(g, "商品", left + 18, tableTop + rowHeight * 2 / 3, 34, Font.BOLD);
            label(g, "送货量", quantityColumn, tableTop + rowHeight * 2 / 3, 32, Font.BOLD);
            String[] names = {"苹果汁", "橙汁", "茉莉花茶"};
            String[] counts = {"1 瓶", "2 瓶", "12 瓶"};
            for (int i = 0; i < names.length; i++) {
                int rowTop = tableTop + (i + 1) * rowHeight;
                label(g, names[i], left + 18, rowTop + rowHeight * 2 / 3, 36, Font.PLAIN);
                label(g, counts[i], quantityColumn, rowTop + rowHeight * 2 / 3, 33, Font.PLAIN);
                g.setColor(RULE);
                g.fillRect(left, rowTop + rowHeight - 2, right - left, 2);
            }
            label(g, "送货员签名   林青", left, pageHeight - 60, 32, Font.PLAIN);
            for (int i = 0; i < CORNERS.length; i++) {
                int mark = Math.min(pageWidth, pageHeight) / 20;
                g.setColor(CORNERS[i]);
                g.fillRect((i % 2 == 0) ? 0 : pageWidth - mark, i < 2 ? 0 : pageHeight - mark, mark, mark);
            }
        } finally {
            g.dispose();
        }
        var png = new ByteArrayOutputStream();
        try {
            if (!ImageIO.write(page, "png", png)) throw new IllegalStateException("Missing PNG writer");
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        return new ReceiptEvidenceSample(title, width, height, new ReceiptImage(title + ".png", png.toByteArray()));
    }

    private static void label(Graphics2D g, String text, int x, int y, int size, int style) {
        g.setColor(INK);
        g.setFont(new Font(Font.DIALOG, style, size));
        g.drawString(text, x, y);
    }

    /** Area is the displayed image's bounds in the supplied raster, excluding its surrounding matte. */
    void checkCorners(BufferedImage image, Rectangle area) {
        var bounds = new Rectangle(0, 0, image.getWidth(), image.getHeight());
        if (area.width < 3 || area.height < 3 || !bounds.contains(area))
            throw new AssertionError(title + " image bounds " + area + " exceed " + bounds);
        double scale = Math.min((double) area.width / width, (double) area.height / height);
        if (Math.abs(width * scale - area.width) > 2 || Math.abs(height * scale - area.height) > 2)
            throw new AssertionError(title + " lost its source aspect ratio at " + area);
        int inset = Math.max(1, Math.min(area.width, area.height) / 60);
        for (int i = 0; i < CORNERS.length; i++) {
            int x = area.x + (i % 2 == 0 ? inset : area.width - 1 - inset);
            int y = area.y + (i < 2 ? inset : area.height - 1 - inset);
            Color seen = new Color(image.getRGB(x, y));
            Color expected = CORNERS[i];
            if (Math.abs(seen.getRed() - expected.getRed()) > 24 ||
                Math.abs(seen.getGreen() - expected.getGreen()) > 24 ||
                Math.abs(seen.getBlue() - expected.getBlue()) > 24)
                throw new AssertionError(title + " missing corner " + i + " at " + x + "," + y + " in " + area);
        }
    }
}
