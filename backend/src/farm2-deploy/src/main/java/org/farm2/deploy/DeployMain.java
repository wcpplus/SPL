package org.farm2.deploy;

import org.farm2.deploy.service.BackendBuildService;
import org.farm2.deploy.service.DeployWizard;
import org.farm2.deploy.service.FrontendBuildService;
import org.farm2.deploy.service.PackageFilesService;
import org.farm2.deploy.service.PromptService;
import org.farm2.deploy.util.FileCopyUtils;
import org.farm2.deploy.util.LastRunStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.function.Supplier;

/**
 * SPL 发布打包工具主入口（开发环境直接运行本 main 函数）。
 * 流程（口径沿用 skc AutoDeploy）：
 * <pre>
 *  0. 原包版本解析（升级链口径：跨版本打包时 (原包版本, 新版本] 全链增量打入+合并）
 *  1. 以原部署包为底创建新部署包（webs 不拷，原包只读）
 *  2. 后端 mvn clean install，war 爆炸目录落位 webs/farm2
 *  3. 前端 npm run build，dist 落位 webs/ROOT
 *  4. 从原包回迁 webs/ROOT/WEB-INF（dist 不产出；后端 farm2/WEB-INF 随 war 自带无需回迁）
 *  5. 恢复环境配置（jdbc/log 拷贝、farm2.properties 按项合并、index.html 属性迁移）
 *  6. 拷贝 versions/ 下升级链 (原包版本, 新版本] 的增量 SQL 到 docs/updateSql/
 *  7. 升级 SQL 按版本链升序逐条合并进主 sql 文件（重复语句报错）
 * </pre>
 * 新版本号在向导中直接读取 info.properties 的 farm2.conf.server.version（唯一事实源，不人工输入）。
 */
public class DeployMain {

    private static final Logger log = LoggerFactory.getLogger(DeployMain.class);

    public static void main(String[] args) {
        long start = System.currentTimeMillis();
        System.out.println("==========================================");
        System.out.println("  SPL 发布打包工具（farm2-deploy）");
        System.out.println("==========================================\n");

        try {
            PromptService prompt = new PromptService(System.in);
            DeployWizard wizard = new DeployWizard(prompt, LastRunStore.load());
            DeployParams params = wizard.collect();
            if (params == null) {
                return;
            }

            Path prevPackage = Paths.get(params.getPrevPackagePath());
            Path newPackage = Paths.get(params.getNewPackagePath());
            Path backend = Paths.get(params.getBackendPath());
            Path frontend = Paths.get(params.getFrontendPath());

            // 0. 原包版本解析（升级链口径）：可识别则 (原包版本, 新版本] 全链增量打入并合并；
            //    不可识别降级=仅本跳（打印提示不阻断）
            String prevVersion = PackageFilesService.readPackageVersion(prevPackage);
            if (prevVersion == null) {
                System.out.println("ℹ️ 未能从原部署包识别版本（info.properties 与 sql/ 主文件名均未命中），"
                        + "升级 SQL 按本跳口径打入");
            } else if (DeployParams.compareVersion(prevVersion, params.getNewVersion()) < 0
                    && PackageFilesService.findIncrementsToPack(backend, prevVersion, params.getNewVersion()).size() > 1) {
                System.out.println("ℹ️ 检测到跨版本打包：原包 v" + prevVersion + " → 新包 v"
                        + params.getNewVersion() + "，升级链全部增量将一并打入 updateSql 并按序合并进主 sql");
            }

            // 1. 创建新部署包
            if (!step("第1步 创建新部署包（拷贝原包，webs 重建）", () -> {
                try {
                    PackageFilesService.createNewPackage(prevPackage, newPackage);
                    return true;
                } catch (Exception e) {
                    log.error(e.getMessage(), e);
                    return false;
                }
            })) {
                return;
            }

            // 2. 后端构建部署
            if (!step("第2步 后端构建部署（mvn clean install -> webs/farm2）",
                    () -> BackendBuildService.buildAndDeploy(backend, newPackage, params.isSkipTests()))) {
                return;
            }

            // 3. 前端构建部署
            if (!step("第3步 前端构建部署（npm run build -> webs/ROOT）",
                    () -> FrontendBuildService.buildAndDeploy(frontend, newPackage))) {
                return;
            }

            // 4. 回迁 ROOT/WEB-INF（dist 不产出，web.xml 等容器配置靠旧包携带）
            if (!step("第4步 从原包回迁 ROOT/WEB-INF",
                    () -> PackageFilesService.copyWebInf(prevPackage, newPackage))) {
                return;
            }

            // 5. 恢复环境配置
            if (!step("第5步 恢复环境配置（jdbc/log/farm2.properties/index.html）",
                    () -> PackageFilesService.restoreConfigs(prevPackage, newPackage))) {
                return;
            }

            // 6. 拷贝升级 SQL（升级链 (原包版本, 新版本] 全量；无变更属正常，不视为失败）
            int[] sqlCount = new int[1];
            if (!step("第6步 拷贝升级 SQL（versions/ -> docs/updateSql/）", () -> {
                sqlCount[0] = PackageFilesService.copyUpgradeSql(
                        backend, newPackage, params.getNewVersion(), prevVersion);
                return sqlCount[0] >= 0;
            })) {
                return;
            }

            // 7. 合并升级 SQL 到主 sql 文件（按版本链升序；仅当有升级文件时）
            if (sqlCount[0] > 0 && !step("第7步 合并升级 SQL 到主 sql 文件",
                    () -> PackageFilesService.mergeUpgradeSql(newPackage, params.getNewVersion(), prevVersion))) {
                return;
            }

            LastRunStore.save(params);
            long elapsed = (System.currentTimeMillis() - start) / 1000;
            long packageSize = FileCopyUtils.dirSize(newPackage);
            long fileCount = FileCopyUtils.fileCount(newPackage);
            System.out.println("\n==========================================");
            System.out.println("  🎉 打包完成！用时 " + (elapsed / 60) + "分" + (elapsed % 60) + "秒");
            System.out.println("  新部署包: " + newPackage);
            System.out.println("  包大小  : " + FileCopyUtils.formatSize(packageSize)
                    + "（" + fileCount + " 个文件；其中 webs "
                    + FileCopyUtils.formatSize(FileCopyUtils.dirSize(newPackage.resolve("webs"))) + "）");
            System.out.println("  部署与初始化步骤见 docs/ 下《SPL部署与初始化手册》");
            System.out.println("==========================================");
        } catch (Exception e) {
            log.error("打包过程发生未预期错误", e);
            System.err.println("打包过程发生未预期错误: " + e.getMessage());
        }
    }

    /** 执行一个打包步骤：打印步骤头尾，失败返回 false 由调用方终止流程。 */
    private static boolean step(String name, Supplier<Boolean> body) {
        System.out.println("\n==> " + name);
        long start = System.currentTimeMillis();
        boolean ok;
        try {
            ok = body.get();
        } catch (Exception e) {
            log.error("步骤执行异常: {}", e.getMessage(), e);
            ok = false;
        }
        long elapsed = (System.currentTimeMillis() - start) / 1000;
        if (ok) {
            System.out.println("✅ " + name + "（" + elapsed + "秒）");
        } else {
            System.err.println("❌ " + name + " 失败，打包终止（新部署包目录可能不完整，可删除后重跑）");
        }
        return ok;
    }
}
