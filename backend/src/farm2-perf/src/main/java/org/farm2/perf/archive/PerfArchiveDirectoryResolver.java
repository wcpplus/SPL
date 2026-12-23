package org.farm2.perf.archive;

import org.farm2.base.parameter.FarmParameterInter;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

/** 解析并校验参数设置中的绩效周期归档根目录。 */
@Component
public class PerfArchiveDirectoryResolver {
    public static final String PARAM_ARCHIVE_DIR = "farm2.config.perf.cycle.archive.dir";
    private static final String CYCLE_ID_PATTERN = "[A-Za-z0-9_-]{1,64}";

    private final FarmParameterInter parameterService;

    public PerfArchiveDirectoryResolver(FarmParameterInter parameterService) {
        this.parameterService = parameterService;
    }

    public Path requireRoot() {
        String configured = parameterService.getStringParameter(PARAM_ARCHIVE_DIR);
        if (configured == null || configured.isBlank()) {
            throw new IllegalStateException("请先在参数设置中配置绩效周期归档目标目录");
        }
        final Path path;
        try {
            path = Path.of(configured.trim());
        } catch (InvalidPathException e) {
            throw new IllegalStateException("绩效周期归档目标目录格式不正确", e);
        }
        if (!path.isAbsolute()) {
            throw new IllegalStateException("绩效周期归档目标目录必须使用绝对路径");
        }
        final Path root;
        try {
            root = path.toRealPath();
        } catch (IOException e) {
            throw new IllegalStateException("绩效周期归档目标目录不存在或不可访问", e);
        }
        if (!Files.isDirectory(root) || !Files.isWritable(root)) {
            throw new IllegalStateException("绩效周期归档目标目录不存在或不可写");
        }
        return root;
    }

    public void requireUsableSpace(Path root, long estimatedBytes) {
        if (estimatedBytes < 0) {
            throw new IllegalArgumentException("归档预估值不能为负数");
        }
        final long usable;
        try {
            usable = Files.getFileStore(root).getUsableSpace();
        } catch (IOException e) {
            throw new IllegalStateException("无法读取归档目录剩余空间", e);
        }
        if (usable <= 0 || (estimatedBytes > 0 && usable < estimatedBytes)) {
            throw new IllegalStateException("归档目录剩余空间不足");
        }
    }

    public ArchivePackagePaths createPaths(String cycleId) {
        if (cycleId == null || !cycleId.matches(CYCLE_ID_PATTERN)) {
            throw new IllegalArgumentException("周期标识不合法，不能用于归档文件名");
        }
        Path root = requireRoot();
        String baseName = "perf-cycle-" + cycleId;
        Path finalFile = root.resolve(baseName + ".zip").normalize();
        Path temporaryFile = root.resolve("." + baseName + "-" + UUID.randomUUID() + ".tmp").normalize();
        ensureInside(root, finalFile);
        ensureInside(root, temporaryFile);
        if (Files.isDirectory(finalFile)) {
            throw new IllegalStateException("归档目标位置被同名目录占用");
        }
        return new ArchivePackagePaths(root, temporaryFile, finalFile);
    }

    /** 已独立校验的临时包原子发布；只有周期仍非归档时调用方才能执行到这里。 */
    public void publish(Path temporaryFile, Path finalFile) throws IOException {
        Path root = requireRoot();
        ensureInside(root, temporaryFile);
        ensureInside(root, finalFile);
        try {
            Files.move(temporaryFile, finalFile, StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temporaryFile, finalFile, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private void ensureInside(Path root, Path target) {
        if (!target.toAbsolutePath().normalize().startsWith(root.toAbsolutePath().normalize())) {
            throw new IllegalStateException("归档文件路径越出配置目录");
        }
    }
}
