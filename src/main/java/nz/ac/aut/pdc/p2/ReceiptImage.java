package nz.ac.aut.pdc.p2;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.Locale;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

/** A selected original stays bound to these exact bytes even if its path changes. */
public final class ReceiptImage {
    public static final int MAX_BYTES = 5_000_000;
    private final byte[] content;
    private final String name;
    private final String format;
    private final String digest;

    public static ReceiptImage select(Path path) throws IOException {
        try (InputStream in = Files.newInputStream(path)) {
            return new ReceiptImage(path.getFileName().toString(), in.readNBytes(MAX_BYTES + 1));
        }
    }

    public ReceiptImage(String name, byte[] input) {
        this.name = name;
        if (input == null || input.length == 0 || input.length > MAX_BYTES)
            throw invalid(name, "Image must contain 1 to 5,000,000 bytes", "图片大小须为 1 至 5,000,000 字节");
        content = input.clone();
        String ext = name.toLowerCase(Locale.ROOT);
        format = ext.endsWith(".jpg") || ext.endsWith(".jpeg") ? "JPEG" : ext.endsWith(".png") ? "PNG" : "";
        // Read the signature through the decoder, without trusting the filename.
        try (ImageInputStream stream = ImageIO.createImageInputStream(new ByteArrayInputStream(content))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) throw invalid(name, "Invalid image signature", "图片签名无效");
            ImageReader reader = readers.next();
            try {
                reader.setInput(stream);
                if (!reader.getFormatName().equalsIgnoreCase(format) || reader.getWidth(0) < 1 || reader.getHeight(0) < 1)
                    throw invalid(name, "Choose a readable JPG or PNG", "请选择可读取的 JPG 或 PNG");
            } finally { reader.dispose(); }
        } catch (IOException e) { throw invalid(name, "Cannot read image", "无法读取图片"); }
        digest = hash(content);
    }

    private static IllegalArgumentException invalid(String name, String en, String zh) {
        return new IllegalArgumentException(name + " — " + en + " / " + zh);
    }

    static String hash(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
    public String name() { return name; }
    public String format() { return format; }
    public String digest() { return digest; }
    public int length() { return content.length; }
    public byte[] bytes() { return content.clone(); }
}

