package org.farm2.deploy.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Comparator;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * 目录拷贝/删除工具。写操作只允许针对新部署包目录，调用方保证源目录只读。
 */
public class FileCopyUtils {

    private static final Logger log = LoggerFactory.getLogger(FileCopyUtils.class);

    private FileCopyUtils() {
    }

    /**
     * 递归拷贝目录。
     *
     * @param source          源目录（只读）
     * @param target          目标目录（自动创建）
     * @param skipRelativePath 相对路径过滤，返回 true 的目录/文件被跳过（目录跳过时整棵子树不拷）；可为 null 表示不过滤
     */
    public static void copyTree(Path source, Path target, Predicate<Path> skipRelativePath) throws IOException {
        if (!Files.exists(source) || !Files.isDirectory(source)) {
            throw new IOException("源路径不存在或不是目录: " + source);
        }
        Files.walkFileTree(source, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                Path relative = source.relativize(dir);
                if (skipRelativePath != null && !relative.toString().isEmpty() && skipRelativePath.test(relative)) {
                    log.debug("跳过目录: {}", relative);
                    return FileVisitResult.SKIP_SUBTREE;
                }
                Files.createDirectories(target.resolve(relative));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Path relative = source.relativize(file);
                if (skipRelativePath != null && skipRelativePath.test(relative)) {
                    return FileVisitResult.CONTINUE;
                }
                Files.copy(file, target.resolve(relative),
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    /** 统计目录总字节数（符号链接按自身计，失败文件跳过）。目录不存在返回 0。 */
    public static long dirSize(Path dir) {
        if (!Files.isDirectory(dir)) {
            return 0;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            return walk.filter(Files::isRegularFile).mapToLong(path -> {
                try {
                    return Files.size(path);
                } catch (IOException e) {
                    log.debug("读取文件大小失败（跳过）: {}", path);
                    return 0;
                }
            }).sum();
        } catch (IOException e) {
            log.warn("统计目录大小失败: {}", e.getMessage());
            return 0;
        }
    }

    /** 统计目录下文件总数。目录不存在返回 0。 */
    public static long fileCount(Path dir) {
        if (!Files.isDirectory(dir)) {
            return 0;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            return walk.filter(Files::isRegularFile).count();
        } catch (IOException e) {
            log.warn("统计文件数失败: {}", e.getMessage());
            return 0;
        }
    }

    /** 字节数格式化为人类可读（B/KB/MB/GB，保留一位小数）。 */
    public static String formatSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        String[] units = {"KB", "MB", "GB", "TB"};
        double value = bytes;
        int unit = -1;
        do {
            value /= 1024;
            unit++;
        } while (value >= 1024 && unit < units.length - 1);
        return String.format("%.1f %s", value, units[unit]);
    }

    /** 递归删除目录（仅用于用户确认后清理已存在的新部署包目录）。目录不存在时静默返回。 */
    public static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.delete(path);
                } catch (IOException e) {
                    throw new RuntimeException("删除失败: " + path, e);
                }
            });
        }
    }
}
