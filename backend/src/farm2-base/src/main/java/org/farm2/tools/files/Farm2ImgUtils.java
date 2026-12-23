package org.farm2.tools.files;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.Iterator;

public class Farm2ImgUtils {

    /**
     * 获取图片宽度，增加空值检查和详细错误信息
     *
     * @param imageFile 图片文件
     * @return 图片宽度
     * @throws IOException              当文件读取失败时抛出
     * @throws IllegalArgumentException 当文件无效时抛出
     */
    public static int getImageWidth(File imageFile) throws IOException {
        // 1. 检查文件是否存在
        if (imageFile == null) {
            throw new IllegalArgumentException("图片文件不能为null");
        }

        if (!imageFile.exists()) {
            throw new IOException("图片文件不存在: " + imageFile.getAbsolutePath());
        }

        // 2. 检查文件是否可读
        if (!imageFile.canRead()) {
            throw new IOException("图片文件不可读: " + imageFile.getAbsolutePath());
        }

        // 3. 检查文件大小
        if (imageFile.length() == 0) {
            throw new IOException("图片文件为空: " + imageFile.getAbsolutePath());
        }

        // 4. 尝试读取图片
        BufferedImage bufferedImage = ImageIO.read(imageFile);

        // 5. 检查ImageIO是否能正确读取
        if (bufferedImage == null) {
            // 图片读取失败，进行详细诊断
            return getImageWidthWithDiagnosis(imageFile);

        }

        // 6. 返回宽度
        return bufferedImage.getWidth();
    }

    /**
     * 当图片无法正常读取时，进行详细诊断并抛出异常
     */
    private static int getImageWidthWithDiagnosis(File imageFile) throws IOException {
        try (FileInputStream fis = new FileInputStream(imageFile)) {
            // 读取文件头进行检查
            byte[] header = new byte[Math.min((int) imageFile.length(), 32)];
            int readBytes = fis.read(header);

            if (readBytes > 0) {
                String fileHeader = bytesToHex(header, Math.min(readBytes, 16));

                // 检查是否为有效的图片文件头
                if (!isValidImageHeader(fileHeader, imageFile.getName())) {
                    throw new IOException("无效的图片文件头：" + fileHeader +
                            "，文件名：" + imageFile.getName() +
                            "。可能是假图片或文件头损坏");
                }

                // 文件头看起来正常，可能是文件不完整或格式不支持
                throw new IOException("文件头正常但无法解析 [文件头：" + fileHeader +
                        "]。可能原因：1) 文件不完整 2) 格式不支持 (如 WebP/HEIC) 3) 编码异常");
            } else {
                throw new IOException("无法读取文件内容，文件可能已损坏或被占用");
            }
        } catch (IOException e) {
            // 重新抛出，带上更详细的错误信息
            throw new IOException(e.getMessage() +
                    " - 无法读取图片文件：" + imageFile.getAbsolutePath() +
                    " (文件大小：" + imageFile.length() + " bytes)" +
                    "，最后修改时间：" + new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new java.util.Date(imageFile.lastModified())), e);
        }
    }

    /**
     * 将字节数组转换为十六进制字符串
     */
    private static String bytesToHex(byte[] bytes, int length) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < length; i++) {
            sb.append(String.format("%02X ", bytes[i]));
        }
        return sb.toString().trim();
    }

    /**
     * 检查文件头是否为有效的图片格式
     */
    private static boolean isValidImageHeader(String header, String fileName) {
        // JPEG: FF D8 FF
        if (header.startsWith("FF D8 FF")) return true;
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if (header.startsWith("89 50 4E 47 0D 0A 1A 0A")) return true;
        // GIF: 47 49 46 38
        if (header.startsWith("47 49 46 38")) return true;
        // BMP: 42 4D
        if (header.startsWith("42 4D")) return true;
        // WEBP
        if (header.startsWith("52 49 46 46") && fileName.toLowerCase().endsWith(".webp")) return true;

        String lowerName = fileName.toLowerCase();
        if (lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg") ||
                lowerName.endsWith(".png") || lowerName.endsWith(".gif") ||
                lowerName.endsWith(".bmp")) {
            return false;
        }

        return true;
    }

    /**
     * 获取图片高度
     *
     * @param imageFile 图片文件
     * @return 图片高度
     * @throws IOException 当文件读取失败时抛出
     */
    public static int getImageHeight(File imageFile) throws IOException {
        if (imageFile == null) {
            throw new IllegalArgumentException("图片文件不能为null");
        }

        if (!imageFile.exists()) {
            throw new IOException("图片文件不存在: " + imageFile.getAbsolutePath());
        }

        BufferedImage bufferedImage = ImageIO.read(imageFile);
        if (bufferedImage == null) {
            throw new IOException("无法读取图片文件: " + imageFile.getAbsolutePath());
        }

        return bufferedImage.getHeight();
    }

    /**
     * 验证文件是否为有效的图片文件
     *
     * @param imageFile 待验证的文件
     * @return true 如果是有效图片，false otherwise
     */
    public static boolean isValidImage(File imageFile) {
        if (imageFile == null || !imageFile.exists() || !imageFile.canRead() || imageFile.length() == 0) {
            return false;
        }

        try {
            BufferedImage bufferedImage = ImageIO.read(imageFile);
            return bufferedImage != null;
        } catch (Exception e) {
            return false;
        }
    }


    // 【升级版本】GIF 取中间帧，非GIF不动
    public static InputStream convertToSafeJpgStream(File imageFile) throws IOException {
        BufferedImage frame = null;
        int MAX_SIZE = 2000;
        // 尝试读取 GIF 所有帧
        try (ImageInputStream in = ImageIO.createImageInputStream(imageFile)) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (readers.hasNext()) {
                ImageReader reader = readers.next();
                reader.setInput(in);

                int totalFrames = reader.getNumImages(true);
                if (totalFrames > 1) {
                    // ✅ 关键：取中间帧
                    int middleFrame = totalFrames / 2;
                    frame = reader.read(middleFrame);
                } else {
                    frame = reader.read(0); // 只有1帧就取第0帧
                }
                reader.dispose();
            }
        }

        // 如果不是GIF，或读取失败，用普通方式读取
        if (frame == null) {
            frame = ImageIO.read(imageFile);
        }

        if (frame == null) {
            throw new IOException("无效图片");
        }

        // 等比缩放
        BufferedImage scaled = scaleWithMaxSize(frame, MAX_SIZE);

        // 转JPG
        BufferedImage jpgImg = new BufferedImage(
                scaled.getWidth(), scaled.getHeight(),
                BufferedImage.TYPE_INT_RGB
        );
        Graphics2D g = jpgImg.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, jpgImg.getWidth(), jpgImg.getHeight());
        g.drawImage(scaled, 0, 0, null);
        g.dispose();

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(jpgImg, "jpg", baos);
        return new ByteArrayInputStream(baos.toByteArray());
    }

    private static BufferedImage scaleWithMaxSize(BufferedImage img, int max) {
        int w = img.getWidth();
        int h = img.getHeight();
        if (w <= max && h <= max) return img;

        double ratio = Math.min((double) max / w, (double) max / h);
        int newW = (int) (w * ratio);
        int newH = (int) (h * ratio);

        BufferedImage resized = new BufferedImage(newW, newH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = resized.createGraphics();
        g.drawImage(img, 0, 0, newW, newH, null);
        g.dispose();
        return resized;
    }


}

