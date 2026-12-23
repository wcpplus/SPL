package org.farm2.deploy.service;

import org.farm2.deploy.DeployParams;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 升级链（跨版本打包）：版本比较、原包版本解析、升级链区间检出与拷贝。
 */
class UpgradeChainCheckTest {

    @TempDir
    Path tempDir;

    // ------------------------------------------------------------------
    // compareVersion
    // ------------------------------------------------------------------

    @Test
    void compareVersionOrdersSemver() {
        assertTrue(DeployParams.compareVersion("0.0.4", "0.0.5") < 0);
        assertTrue(DeployParams.compareVersion("v0.0.5", "0.0.5") == 0);
        assertTrue(DeployParams.compareVersion("0.10.0", "0.9.9") > 0);
        //段数不同短者补 0；null 不放大（返回 0）
        assertTrue(DeployParams.compareVersion("1.0", "1.0.0") == 0);
        assertTrue(DeployParams.compareVersion(null, "1.0.0") == 0);
    }

    // ------------------------------------------------------------------
    // readPackageVersion
    // ------------------------------------------------------------------

    @Test
    void readPackageVersionPrefersInfoProperties() throws IOException {
        //首选：包内 webs/farm2/WEB-INF/classes/info.properties（唯一事实源，优先于 sql 文件名）
        Path classes = Files.createDirectories(
                tempDir.resolve(Path.of("webs", "farm2", "WEB-INF", "classes")));
        Files.writeString(classes.resolve("info.properties"), "farm2.conf.server.version=v0.0.4\n");
        assertEquals("0.0.4", PackageFilesService.readPackageVersion(tempDir));
    }

    @Test
    void readPackageVersionFallsBackToMainSqlName() throws IOException {
        //兜底：无 webs 结构（老包）时从 sql/ 主 sql 文件名解析
        Path sqlDir = Files.createDirectories(tempDir.resolve("sql"));
        Files.writeString(sqlDir.resolve("spl_v0.3.0.sql"), "SELECT 1;");
        assertEquals("0.3.0", PackageFilesService.readPackageVersion(tempDir));
    }

    @Test
    void readPackageVersionReturnsNullWhenUnresolvable() throws IOException {
        //文件名无版本号且无助 info.properties
        Path sqlDir = Files.createDirectories(tempDir.resolve("sql"));
        Files.writeString(sqlDir.resolve("spl_trunk.sql"), "SELECT 1;");
        assertNull(PackageFilesService.readPackageVersion(tempDir));
        //sql 目录不存在
        assertNull(PackageFilesService.readPackageVersion(tempDir.resolve("nope")));
    }

    // ------------------------------------------------------------------
    // findIncrementsToPack
    // ------------------------------------------------------------------

    private Path backendWithVersions(String... fileNames) throws IOException {
        Path versionsDir = Files.createDirectories(
                tempDir.resolve(Path.of("farm2-main", "src", "main", "resources", "versions")));
        for (String name : fileNames) {
            Files.writeString(versionsDir.resolve(name), "-- " + name);
        }
        return tempDir;
    }

    private List<String> namesOf(List<Path> paths) {
        return paths.stream().map(p -> p.getFileName().toString()).toList();
    }

    @Test
    void packsWholeChainInVersionOrder() throws IOException {
        Path backend = backendWithVersions(
                "v0.0.1-v0.0.2.sql", "v0.0.2-v0.0.3.sql",
                "v0.0.3-v0.0.4.sql", "v0.0.4-v0.0.5.sql");
        //原包 v0.0.2 → 新包 v0.0.5：(0.0.2, 0.0.5] 全链三份，按目标版本升序
        assertEquals(List.of("v0.0.2-v0.0.3.sql", "v0.0.3-v0.0.4.sql", "v0.0.4-v0.0.5.sql"),
                namesOf(PackageFilesService.findIncrementsToPack(backend, "0.0.2", "0.0.5")));
    }

    @Test
    void packsOnlyCurrentHopWhenAdjacent() throws IOException {
        Path backend = backendWithVersions("v0.0.3-v0.0.4.sql", "v0.0.4-v0.0.5.sql");
        //相邻版本（原包 v0.0.4 → 新包 v0.0.5）：仅本跳
        assertEquals(List.of("v0.0.4-v0.0.5.sql"),
                namesOf(PackageFilesService.findIncrementsToPack(backend, "0.0.4", "0.0.5")));
    }

    @Test
    void packsNothingWhenRebuildingSameVersion() throws IOException {
        Path backend = backendWithVersions("v0.0.4-v0.0.5.sql");
        //同版本重打（原包已是 v0.0.5）：区间为空，不再重复打入/合并
        assertTrue(PackageFilesService.findIncrementsToPack(backend, "0.0.5", "0.0.5").isEmpty());
    }

    @Test
    void fallsBackToCurrentHopWhenPrevUnknown() throws IOException {
        Path backend = backendWithVersions("v0.0.3-v0.0.4.sql", "v0.0.4-v0.0.5.sql");
        //原包版本无法识别：降级=仅目标版本=newVersion 的本跳文件
        assertEquals(List.of("v0.0.4-v0.0.5.sql"),
                namesOf(PackageFilesService.findIncrementsToPack(backend, null, "0.0.5")));
    }

    @Test
    void copyUpgradeSqlCopiesWholeChain() throws IOException {
        Path backend = backendWithVersions("v0.0.3-v0.0.4.sql", "v0.0.4-v0.0.5.sql");
        Path newPackage = Files.createDirectories(tempDir.resolve("SPL.v0.0.5.Install"));
        int copied = PackageFilesService.copyUpgradeSql(backend, newPackage, "0.0.5", "0.0.3");
        assertEquals(2, copied);
        Path updateDir = newPackage.resolve(Path.of("docs", "updateSql"));
        assertTrue(Files.exists(updateDir.resolve("v0.0.3-v0.0.4.sql")));
        assertTrue(Files.exists(updateDir.resolve("v0.0.4-v0.0.5.sql")));
    }
}
