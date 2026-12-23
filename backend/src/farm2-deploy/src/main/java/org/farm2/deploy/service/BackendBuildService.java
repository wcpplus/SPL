package org.farm2.deploy.service;

import org.farm2.deploy.util.CmdRunner;
import org.farm2.deploy.util.FileCopyUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * 后端构建与部署：mvn clean install 后，把 farm2-main/target 下的 war 爆炸目录
 * 拷贝到新部署包 webs/farm2（部署口径：前端 ROOT、后端 /farm2 上下文，与 skc 一致）。
 */
public class BackendBuildService {

    private static final Logger log = LoggerFactory.getLogger(BackendBuildService.class);

    /** 后端全量构建超时（17 个模块，留足余量） */
    private static final long BUILD_TIMEOUT_SECONDS = 1800;

    private BackendBuildService() {
    }

    public static boolean buildAndDeploy(Path backendSrc, Path newPackage, boolean skipTests) {
        List<String> command = new ArrayList<>(List.of("mvn", "clean", "install"));
        if (skipTests) {
            command.add("-DskipTests=true");
        }
        if (!CmdRunner.run("[mvn]", command, backendSrc.toFile(), BUILD_TIMEOUT_SECONDS)) {
            log.error("后端 Maven 构建失败");
            return false;
        }
        Path explodedWar = findExplodedWarDir(backendSrc);
        if (explodedWar == null) {
            log.error("构建成功但未找到 war 爆炸目录（farm2-main/target/farm2-main-* 含 WEB-INF）");
            return false;
        }
        Path target = newPackage.resolve(Paths.get("webs", "farm2"));
        try {
            log.info("部署后端: {} -> {}", explodedWar, target);
            FileCopyUtils.copyTree(explodedWar, target, null);
            return true;
        } catch (IOException e) {
            log.error("拷贝后端产物失败: {}", e.getMessage(), e);
            return false;
        }
    }

    /** 在 farm2-main/target 下找 war 爆炸目录（目录名 farm2-main-* 且含 WEB-INF；多个取最新）。 */
    static Path findExplodedWarDir(Path backendSrc) {
        Path targetDir = backendSrc.resolve(Paths.get("farm2-main", "target"));
        if (!Files.isDirectory(targetDir)) {
            return null;
        }
        try (Stream<Path> files = Files.list(targetDir)) {
            return files.filter(Files::isDirectory)
                    .filter(d -> d.getFileName().toString().startsWith("farm2-main-"))
                    .filter(d -> Files.isDirectory(d.resolve("WEB-INF")))
                    .max(Comparator.comparingLong(d -> d.toFile().lastModified()))
                    .orElse(null);
        } catch (IOException e) {
            log.error("查找 war 爆炸目录失败: {}", e.getMessage(), e);
            return null;
        }
    }
}
