package org.farm2.deploy.service;

import org.farm2.deploy.DeployParams;
import org.farm2.deploy.util.DerivedPaths;
import org.farm2.deploy.util.FileCopyUtils;
import org.farm2.deploy.util.LastRunStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;

/**
 * 交互向导：逐项收集打包参数。
 * 默认值优先级：自动推导（前后端源码路径）&gt; 上次运行记忆 &gt; 无（必填现场输入）。
 */
public class DeployWizard {

    private static final Logger log = LoggerFactory.getLogger(DeployWizard.class);

    private final PromptService prompt;
    private final Map<String, String> memory;
    /** 自动推导的后端源码路径（可为 null）；构造注入便于单测隔离真实工作区 */
    private final Path derivedBackend;
    /** 自动推导的前端源码路径（可为 null） */
    private final Path derivedFrontend;

    public DeployWizard(PromptService prompt, Map<String, String> memory) {
        this(prompt, memory, DerivedPaths.deriveBackendSrc(), null);
    }

    DeployWizard(PromptService prompt, Map<String, String> memory, Path derivedBackend, Path derivedFrontend) {
        this.prompt = prompt;
        this.memory = memory;
        this.derivedBackend = derivedBackend;
        this.derivedFrontend = derivedFrontend != null ? derivedFrontend
                : DerivedPaths.deriveFrontend(derivedBackend);
    }

    /**
     * 收集参数并在确认后返回；用户放弃确认时返回 null。
     */
    public DeployParams collect() {
        System.out.println("请逐项确认打包参数（回车采纳 [方括号] 内的默认值）\n");

        String prev = prompt.ask("① 原部署包路径",
                memory.get(LastRunStore.KEY_PREV_PACKAGE),
                v -> Files.isDirectory(Paths.get(v)),
                "目录不存在，请输入有效的部署包目录");

        // ② 后端源码路径 + 从其 info.properties 读取发布版本号（版本号唯一事实源，不人工输入）
        String backend;
        String version;
        while (true) {
            backend = prompt.ask("② 后端源码路径",
                    firstNonEmpty(derivedBackend == null ? null : derivedBackend.toString(),
                            memory.get(LastRunStore.KEY_BACKEND_PATH)),
                    v -> Files.exists(Paths.get(v).resolve("farm2-main").resolve("pom.xml")),
                    "该目录下未找到 farm2-main/pom.xml，请输入后端 Maven 根工程目录（backend/src）");
            version = PackageFilesService.readSourceVersion(Paths.get(backend));
            if (version != null) {
                System.out.println("  ℹ️ 检测到发布版本号: v" + version
                        + "（取自 info.properties 的 farm2.conf.server.version）");
                break;
            }
            System.out.println("  ⚠️ 该工程 info.properties 缺失、未配置或版本号格式非法（应为 X.Y.Z），请修正后重输");
        }

        String frontend = prompt.ask("③ 前端源码路径",
                firstNonEmpty(derivedFrontend == null ? null : derivedFrontend.toString(),
                        memory.get(LastRunStore.KEY_FRONTEND_PATH)),
                v -> Files.exists(Paths.get(v).resolve("package.json")),
                "该目录下未找到 package.json，请输入前端工程目录（frontend）");

        String newPackage = askNewPackagePath(prev, version);

        boolean skipTests = prompt.askBool("⑤ 后端构建跳过单元测试",
                !"false".equalsIgnoreCase(memory.get(LastRunStore.KEY_SKIP_TESTS)));

        DeployParams params = new DeployParams();
        params.setPrevPackagePath(prev);
        params.setNewVersion(version);
        params.setNewPackagePath(newPackage);
        params.setBackendPath(backend);
        params.setFrontendPath(frontend);
        params.setSkipTests(skipTests);

        System.out.println("\n========== 参数确认 ==========");
        System.out.println(params.toSummary());
        System.out.println("==============================");
        if (!prompt.askBool("确认开始打包", true)) {
            System.out.println("已取消。");
            return null;
        }
        return params;
    }

    /**
     * 新部署包目录：默认原包同级 SPL.v{新版本号}.Install；已存在时经用户确认后删除重建。
     */
    private String askNewPackagePath(String prev, String version) {
        // 默认值优先用本次参数推导（记忆里的上次目录名带旧版本号，直接当默认会误导）
        String derivedDefault = Paths.get(prev).toAbsolutePath().getParent()
                .resolve("SPL.v" + version + ".Install").toString();
        String def = firstNonEmpty(derivedDefault, memory.get(LastRunStore.KEY_NEW_PACKAGE));
        while (true) {
            String target = prompt.ask("④ 新部署包目录", def, null, null);
            Path targetPath = Paths.get(target);
            if (!Files.exists(targetPath)) {
                return target;
            }
            if (prompt.askBool("  目标目录已存在，删除后重建", false)) {
                try {
                    FileCopyUtils.deleteTree(targetPath);
                    return target;
                } catch (IOException e) {
                    log.error("删除已存在目录失败: {}", e.getMessage(), e);
                    System.out.println("  ⚠️ 删除失败: " + e.getMessage() + "，请换个目录名");
                }
            }
            // 用户不删则重问（默认值不变，可直接输入新路径）
        }
    }

    private static String firstNonEmpty(String... candidates) {
        for (String candidate : candidates) {
            if (candidate != null && !candidate.isBlank()) {
                return candidate;
            }
        }
        return null;
    }
}
