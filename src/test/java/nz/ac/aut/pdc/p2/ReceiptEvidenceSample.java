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
import java.time.LocalDate;
import javax.imageio.ImageIO;

/** Known original delivery notes with four small registration marks for checking the rendered edges. */
record ReceiptEvidenceSample(String title, int width, int height, ReceiptImage original,LocalDate printedDate) {
    private static final Color INK = new Color(0x20433D);
    private static final Color RULE = new Color(0xACC3BB);
    private static final Color[] CORNERS = {
        new Color(0x186955), new Color(0x9E5839), new Color(0x3A6488), new Color(0x795782)
    };

    static List<ReceiptEvidenceSample> create() {
        return create(false);
    }

    static List<ReceiptEvidenceSample> create(boolean oneLine) {
        var items=ReceiptDrinks.GOODS;
        var first=new java.util.ArrayList<>(items.subList(0,ReceiptDrinks.MANGO_B));
        first.remove(ReceiptDrinks.MANGO_A);
        var mangos=List.of(items.get(ReceiptDrinks.MANGO_A),items.get(ReceiptDrinks.MANGO_B));
        var last=items.subList(ReceiptDrinks.MANGO_B+1,items.size());
        var shortDelivery=List.of(items.get(0));
        return List.of(make("横式送货单",1000,600,oneLine?shortDelivery:first),
                make("小幅横式送货单",200,120,oneLine?shortDelivery:mangos),
                make("竖式送货单",600,1000,oneLine?shortDelivery:last));
    }

    static ReceiptEvidenceSample make(String title, int width, int height,List<ReceiptDrinks.Good> goods) {
        boolean landscape = width > height;
        LocalDate printedDate=LocalDate.now(Startup.BUSINESS_ZONE);
        int pageWidth = landscape ? 1000 : 600;
        int pageHeight = landscape ? 600 : 1000;
        var page = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = page.createGraphics();
        try {
            g.scale((double) width / pageWidth, (double) height / pageHeight);
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, pageWidth, pageHeight);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int left = 42;
            int right = pageWidth - left;
            int tableTop=landscape?135:175;
            int quantityColumn=right-(width==200?158:100);
            int headingHeight=width==200?68:45;
            int rowHeight=Math.min(150,(pageHeight-tableTop-headingHeight-70)/goods.size());
            label(g,"饮品送货单",left,landscape?60:78,landscape?44:51,Font.BOLD);
            label(g,"澄州配送  ·  门店收货联",left,landscape?108:138,landscape?32:24,Font.PLAIN);
            label(g,printedDate.toString(),landscape?right-255:right-150,landscape?108:138,landscape?36:24,Font.PLAIN);
            g.setColor(new Color(0xE6F0EB));
            g.fillRect(left,tableTop,right-left,headingHeight);
            label(g,"品牌及品名",left+8,tableTop+headingHeight*3/4,width==200?43:26,Font.BOLD);
            label(g,"到货量",quantityColumn,tableTop+headingHeight*3/4,width==200?43:26,Font.BOLD);
            for(int i=0;i<goods.size();i++){
                var item=goods.get(i);
                int rowTop=tableTop+headingHeight+i*rowHeight;
                boolean twoLines=rowHeight>=52;
                int baseline=rowTop+(twoLines?rowHeight*2/5:rowHeight*3/4);
                int font=width==200?48:rowHeight<50?22:27;
                label(g,item.zh(),left+8,baseline,font,Font.BOLD);
                label(g,item.quantity()+" 瓶",quantityColumn,baseline,font,Font.PLAIN);
                if(twoLines)label(g,item.code(),left+8,rowTop+rowHeight*4/5,width==200?38:19,Font.PLAIN);
                else label(g,item.code(),pageWidth/2,baseline,19,Font.PLAIN);
                g.setColor(RULE);
                g.fillRect(left, rowTop + rowHeight - 2, right - left, 2);
            }
            label(g,"送货员签名   林青",left,pageHeight-28,width==200?34:24,Font.PLAIN);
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
        return new ReceiptEvidenceSample(title,width,height,new ReceiptImage(title+".png",png.toByteArray()),printedDate);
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
