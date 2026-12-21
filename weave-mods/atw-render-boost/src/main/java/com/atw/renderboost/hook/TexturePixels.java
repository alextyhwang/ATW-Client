package com.atw.renderboost.hook;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.awt.image.PixelInterleavedSampleModel;
import java.awt.image.Raster;
import java.util.concurrent.atomic.AtomicBoolean;

/** Convert standard sRGB upload strips into Minecraft's existing non-premultiplied ARGB array. */
public final class TexturePixels {
    private static final AtomicBoolean reported = new AtomicBoolean();

    private TexturePixels() {}

    public static int[] read(BufferedImage image, int x, int y, int w, int h, int[] out, int offset, int stride) {
        if (image.getClass() == BufferedImage.class && x == 0 && w == image.getWidth()
                && y >= 0 && h > 0 && h <= image.getHeight() - y && offset == 0 && stride == w
                && out != null && h <= out.length / w && image.getColorModel().getColorSpace().isCS_sRGB()
                && !image.isAlphaPremultiplied() && convert(image, y, w, h, out)) {
            if (reported.compareAndSet(false, true)) {
                System.out.println("[ATW Render Boost] Fast texture read active, image type=" + image.getType());
            }
            return out;
        }
        return image.getRGB(x, y, w, h, out, offset, stride);
    }

    private static boolean convert(BufferedImage image, int y, int w, int h, int[] out) {
        Raster raster = image.getRaster();
        int type = image.getType();
        if (type == BufferedImage.TYPE_INT_ARGB || type == BufferedImage.TYPE_INT_RGB) {
            raster.getDataElements(0, y, w, h, out);
            if (type == BufferedImage.TYPE_INT_RGB) {
                for (int i = 0; i < w * h; i++) out[i] |= 0xff000000;
            }
            return true;
        }

        // ImageIO PNGs commonly use ABGR or BGR. Never expose the backing array
        // via getData(), which disables Java2D's change tracking for that image.
        if (type != BufferedImage.TYPE_4BYTE_ABGR && type != BufferedImage.TYPE_3BYTE_BGR) return false;
        if (!(raster.getDataBuffer() instanceof DataBufferByte)
                || !(raster.getSampleModel() instanceof PixelInterleavedSampleModel)) return false;
        DataBufferByte bytes = (DataBufferByte)raster.getDataBuffer();
        PixelInterleavedSampleModel model = (PixelInterleavedSampleModel)raster.getSampleModel();
        int step = type == BufferedImage.TYPE_4BYTE_ABGR ? 4 : 3;
        if (bytes.getNumBanks() != 1 || model.getPixelStride() != step) return false;
        int start = model.getOffset(-raster.getSampleModelTranslateX(), y - raster.getSampleModelTranslateY(), 0);
        int row = model.getScanlineStride();
        int red = model.getOffset(0, 0, 0);
        if (model.getOffset(0, 0, 1) != red - 1 || model.getOffset(0, 0, 2) != red - 2
                || (step == 4 && model.getOffset(0, 0, 3) != red - 3) || start < step - 1
                || start + (long)(h - 1) * row + (long)(w - 1) * step >= bytes.getSize()) return false;
        int dst = 0;
        for (int line = 0; line < h; line++, start += row) {
            int p = start;
            for (int col = 0; col < w; col++, p += step) {
                int alpha = step == 4 ? bytes.getElem(p - 3) : 255;
                out[dst++] = alpha << 24 | bytes.getElem(p) << 16 | bytes.getElem(p - 1) << 8 | bytes.getElem(p - 2);
            }
        }
        return true;
    }
}
