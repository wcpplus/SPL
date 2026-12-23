package org.farm2.deploy.service;

import org.farm2.deploy.util.CmdRunner;
import org.farm2.deploy.util.FileCopyUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/**
 * 前端构建与部署：npm run build（含 type-check）后，把 dist 拷贝到新部署包 webs/ROOT。
 */
public class FrontendBuildService {

    private static final Logger log = LoggerFactory.getLogger(FrontendBuildService.class);

    /** 前端构建超时（type-check + vite build 较慢，留足余量） */
    private static final long BUILD_TIMEOUT_SECONDS = 1200;

    private FrontendBuildService() {
    }

    public static boolean buildAndDeploy(Path frontendSrc, Path newPackage) {
        if (!CmdRunner.run("[npm]", List.of("npm", "run", "build"), frontendSrc.toFile(), BUILD_TIMEOUT_SECONDS)) {
            log.error("前端 npm 构建失败");
            return false;
        }
        Path dist = frontendSrc.resolve("dist");
        if (!Files.isDirectory(dist)) {
            log.error("构建成功但未找到 dist 目录: {}", dist);
            return false;
        }
        Path target = newPackage.resolve(Paths.get("webs", "ROOT"));
        try {
            log.info("部署前端: {} -> {}", dist, target);
            FileCopyUtils.copyTree(dist, target, null);
            return true;
        } catch (IOException e) {
            log.error("拷贝前端产物失败: {}", e.getMessage(), e);
            return false;
        }
    }
}
