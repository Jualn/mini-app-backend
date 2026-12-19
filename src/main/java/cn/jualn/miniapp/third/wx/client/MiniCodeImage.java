package cn.jualn.miniapp.third.wx.client;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

/** 校验微信小程序码的格式、大小与尺寸，统一输出 PNG。 */
public final class MiniCodeImage {
    private MiniCodeImage() {}

    public static byte[] normalize(byte[] body) {
        boolean png = body.length >= 8 && body[0] == (byte) 0x89 && body[1] == 'P' && body[2] == 'N' && body[3] == 'G';
        boolean jpeg = body.length >= 3 && body[0] == (byte) 0xff && body[1] == (byte) 0xd8 && body[2] == (byte) 0xff;
        if ((!png && !jpeg) || body.length > 2097152) throw new IllegalStateException("Invalid code image signature");
        try (ImageInputStream stream = ImageIO.createImageInputStream(new ByteArrayInputStream(body))) {
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) throw new IllegalStateException("Unreadable code image");
            ImageReader reader = readers.next();
            try {
                reader.setInput(stream, true, true);
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || width > 2048 || height > 2048 || (long) width * height > 4194304) {
                    throw new IllegalStateException("Code image dimensions exceeded");
                }
                var image = reader.read(0);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                if (!ImageIO.write(image, "png", out) || out.size() > 2097152) throw new IllegalStateException("Invalid normalized code size");
                return out.toByteArray();
            } finally { reader.dispose(); }
        } catch (java.io.IOException e) { throw new IllegalStateException("Damaged code image"); }
    }
}
