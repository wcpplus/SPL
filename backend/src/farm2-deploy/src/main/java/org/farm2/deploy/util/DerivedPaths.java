package org.farm2.deploy.util;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 从工具自身运行位置推导前后端源码默认路径。
 * IDE 里跑 Main 时工作目录通常是 farm2-deploy 模块目录或工程根，
 * 向上查找包含 farm2-main/pom.xml 的目录即为后端 Maven 根工程（backend/src），
 * 再取其工作区同级的 frontend 目录（须含 package.json）为前端工程。
 */
public class DerivedPaths {

    private DerivedPaths() {
    }

    /** 推导后端源码路径（backend/src），推导不到返回 null。 */
    public static Path deriveBackendSrc() {
        Path dir = Paths.get(System.getProperty("user.dir")).toAbsolutePath();
        for (int i = 0; i < 6 && dir != null; i++, dir = dir.getParent()) {
            if (isBackendSrc(dir)) {
                return dir;
            }
            // 兼容从工作区根目录运行的情况（D:\splWorkSpace\backend\src）
            Path nested = dir.resolve("backend").resolve("src");
            if (isBackendSrc(nested)) {
                return nested;
            }
        }
        return null;
    }

    /** 推导前端源码路径（backend/src 所在工作区下的 frontend），推导不到返回 null。 */
    public static Path deriveFrontend(Path backendSrc) {
        if (backendSrc == null) {
            return null;
        }
        Path parent = backendSrc.getParent();
        Path workspace = parent == null ? null : parent.getParent();
        if (workspace == null) {
            return null;
        }
        Path frontend = workspace.resolve("frontend");
        if (Files.exists(frontend.resolve("package.json"))) {
            return frontend;
        }
        return null;
    }

    private static boolean isBackendSrc(Path dir) {
        return Files.exists(dir.resolve("pom.xml"))
                && Files.exists(dir.resolve("farm2-main").resolve("pom.xml"));
    }
}
