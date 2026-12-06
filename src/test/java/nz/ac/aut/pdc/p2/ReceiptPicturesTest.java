package nz.ac.aut.pdc.p2;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import javax.swing.ImageIcon;
import org.junit.Test;
import static org.junit.Assert.*;

public class ReceiptPicturesTest {
    @Test public void previewFitsTheWholePageAtTheSameScaleAcrossFormatsAndResolutions() throws Exception {
        var small = new BufferedImage(60, 40, BufferedImage.TYPE_INT_RGB);
        var scan = new BufferedImage(1500, 1000, BufferedImage.TYPE_INT_ARGB);
        var ink = scan.createGraphics();
        try {
            ink.setColor(new java.awt.Color(0x223344));
            ink.fillRect(650, 400, 200, 200);
        } finally { ink.dispose(); }
        ImageIcon jpg = preview(small, "jpeg");
        ImageIcon png = preview(scan, "png");
        assertEquals(270, jpg.getIconWidth());
        assertEquals(180, jpg.getIconHeight());
        assertEquals(jpg.getIconWidth(), png.getIconWidth());
        assertEquals(jpg.getIconHeight(), png.getIconHeight());
        var rendered = (BufferedImage) png.getImage();
        assertEquals(0, rendered.getRGB(0, 0));
        assertEquals(0xff223344, rendered.getRGB(135, 90));
        var tall = preview(new BufferedImage(100, 2000, BufferedImage.TYPE_INT_RGB), "jpeg");
        assertEquals(9, tall.getIconWidth());
        assertEquals(180, tall.getIconHeight());
    }

    private ImageIcon preview(BufferedImage image, String format) throws Exception {
        var bytes = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(image, format, bytes));
        return ReceiptPictures.preview(bytes.toByteArray(), 300, 180);
    }
}
