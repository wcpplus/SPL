package org.farm2.wdap.utils;

import net.coobird.thumbnailator.Thumbnails;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;

/**
 * 缩略图工具类
 */
public class ThumbnailUtils {

    public static void creatThumbnail(int width, File imgFile, File thumbnailFile) {
        try {
            thumbnailFile.getParentFile().mkdirs();
            Thumbnails.of(imgFile)
                    .size(width, width)
                    .toFile(thumbnailFile);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    public static BufferedImage resize(BufferedImage originalImage, int targetWidth) {
        int originalWidth = originalImage.getWidth();
        if (targetWidth >= originalWidth) {
            return originalImage; // 不放大
        }
        int targetHeight = (int) ((double) originalImage.getHeight() * targetWidth / originalWidth);

        BufferedImage resized = new BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = resized.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.drawImage(originalImage, 0, 0, targetWidth, targetHeight, null);
        g.dispose();
        return resized;
    }
}
