package org.farm2.perf.archive;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** 归档包内部 SHA-256 工具；仅接受字节流，不拼接业务 JSON。 */
final class ArchiveDigestUtils {
    private ArchiveDigestUtils() {
    }

    static MessageDigest newDigest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("当前 JDK 不支持 SHA-256", e);
        }
    }

    static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            out.append(String.format("%02x", b));
        }
        return out.toString();
    }

    static String hash(Path file) throws IOException {
        MessageDigest digest = newDigest();
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) >= 0) {
                if (read > 0) {
                    digest.update(buffer, 0, read);
                }
            }
        }
        return hex(digest.digest());
    }

    static String safeEntryName(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("归档条目名称不能为空");
        }
        String value = name.trim();
        if (value.startsWith("/") || value.startsWith("\\") || value.contains("\\")
                || value.contains(":") || "manifest.json".equals(value)) {
            throw new IllegalArgumentException("归档条目名称不合法：" + name);
        }
        for (String segment : value.split("/")) {
            if (segment.isBlank() || ".".equals(segment) || "..".equals(segment)) {
                throw new IllegalArgumentException("归档条目名称不合法：" + name);
            }
        }
        return value;
    }
}
