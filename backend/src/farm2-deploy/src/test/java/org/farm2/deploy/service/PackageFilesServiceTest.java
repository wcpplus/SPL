package org.farm2.deploy.service;

import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 部署包文件操作：建新包（webs 剔除）、版本校验、配置恢复。
 */
class PackageFilesServiceTest {

    @TempDir
    Path tempDir;

    // ------------------------------------------------------------------
    // createNewPackage
    // ------------------------------------------------------------------

    @Test
    void createNewPackageCopiesAllButWebs() throws IOException {
        Path prev = Files.createDirectories(tempDir.resolve("SPL.v0.21.0.Install"));
        Files.createDirectories(prev.resolve(Paths.get("webs", "ROOT"))).resolve("index.html");
        Files.writeString(prev.resolve(Paths.get("webs", "ROOT", "index.html")), "<html/>");
        Files.createDirectories(prev.resolve("sql"));
        Files.writeString(prev.resolve(Paths.get("sql", "spl.sql")), "SELECT 1;");
        Files.createDirectories(prev.resolve("docs"));

        Path target = tempDir.resolve("SPL.v1.0.0.Install");
        PackageFilesService.createNewPackage(prev, target);

        assertTrue(Files.exists(target.resolve(Paths.get("sql", "spl.sql"))));
        assertTrue(Files.isDirectory(target.resolve("docs")));
        assertFalse(Files.exists(target.resolve("webs")), "webs 目录不应被拷贝");
        // 原包只读：内容保持原样
        assertTrue(Files.exists(prev.resolve(Paths.get("webs", "ROOT", "index.html"))));
    }

    @Test
    void createNewPackageRejectsExistingTarget() throws IOException {
        Path prev = Files.createDirectories(tempDir.resolve("prev"));
        Path target = Files.createDirectories(tempDir.resolve("target"));
        assertThrows(IOException.class, () -> PackageFilesService.createNewPackage(prev, target));
    }

    @Test
    void createNewPackageRejectsMissingSource() {
        assertThrows(IOException.class,
                () -> PackageFilesService.createNewPackage(tempDir.resolve("nope"), tempDir.resolve("t")));
    }

    // ------------------------------------------------------------------
    // copyWebInf（只回迁 webs/ROOT/WEB-INF；后端 farm2/WEB-INF 随 war 自带不归它管）
    // ------------------------------------------------------------------

    @Test
    void copyWebInfMigratesRootWebInfOnly() throws IOException {
        Path prev = Files.createDirectories(tempDir.resolve("prev"));
        Path prevWebInf = Files.createDirectories(prev.resolve(Paths.get("webs", "ROOT", "WEB-INF")));
        Files.writeString(prevWebInf.resolve("web.xml"), "<web-app/>");
        Files.createDirectories(prev.resolve(Paths.get("webs", "farm2", "WEB-INF")));
        // 新包已有 dist 产物（前端先落位），但无 WEB-INF
        Path newPkg = Files.createDirectories(tempDir.resolve("new"));
        Files.createDirectories(newPkg.resolve(Paths.get("webs", "ROOT")));
        Files.writeString(newPkg.resolve(Paths.get("webs", "ROOT", "index.html")), "<html/>");

        assertTrue(PackageFilesService.copyWebInf(prev, newPkg));
        assertTrue(Files.exists(newPkg.resolve(Paths.get("webs", "ROOT", "WEB-INF", "web.xml"))));
        assertTrue(Files.exists(newPkg.resolve(Paths.get("webs", "ROOT", "index.html"))), "dist 产物不应被影响");
        assertFalse(Files.exists(newPkg.resolve(Paths.get("webs", "farm2"))), "不应触碰 farm2 目录");
    }

    @Test
    void copyWebInfFailsWhenSourceMissing() throws IOException {
        Path prev = Files.createDirectories(tempDir.resolve("prev-missing"));
        Path newPkg = Files.createDirectories(tempDir.resolve("new-missing"));
        assertFalse(PackageFilesService.copyWebInf(prev, newPkg));
    }

    // ------------------------------------------------------------------
    // readSourceVersion
    // ------------------------------------------------------------------

    @Test
    void readSourceVersionNormalizesVPrefix() throws IOException {
        assertEquals("1.0.0", PackageFilesService.readSourceVersion(buildBackendInfo("v1.0.0")));
        assertEquals("1.0.1", PackageFilesService.readSourceVersion(buildBackendInfo("1.0.1")));
    }

    @Test
    void readSourceVersionRejectsMissingOrMalformed() throws IOException {
        assertNull(PackageFilesService.readSourceVersion(tempDir.resolve("nope")));
        assertNull(PackageFilesService.readSourceVersion(buildBackendInfo("not-a-version")));
    }

    private Path buildBackendInfo(String version) throws IOException {
        Path backend = Files.createDirectories(tempDir.resolve("backend-" + version.hashCode()));
        Path resDir = Files.createDirectories(
                backend.resolve(Paths.get("farm2-main", "src", "main", "resources")));
        Files.writeString(resDir.resolve("info.properties"),
                "farm2.conf.server.version=" + version + "\n", StandardCharsets.UTF_8);
        return backend;
    }

    // ------------------------------------------------------------------
    // mergeFarm2Properties
    // ------------------------------------------------------------------

    @Test
    void mergeFarm2PropertiesKeepsCommentsAndOnlyWhitelistedKeys() throws IOException {
        Path prevClasses = Files.createDirectories(
                tempDir.resolve(Paths.get("prev", "webs", "farm2", "WEB-INF", "classes")));
        Files.write(prevClasses.resolve("farm2.properties"), List.of(
                "farm2.conf.auth.jwt.model=cookie",
                "farm2.conf.web.domain.able.url=http://old-server/",
                "unrelated.key=old-value"), StandardCharsets.UTF_8);

        Path newClasses = Files.createDirectories(
                tempDir.resolve(Paths.get("new", "webs", "farm2", "WEB-INF", "classes")));
        Path target = newClasses.resolve("farm2.properties");
        Files.write(target, List.of(
                "# 新版本默认配置（注释必须保留）",
                "farm2.conf.auth.jwt.model=local",
                "farm2.conf.some.new.feature=on",
                "unrelated.key=new-value"), StandardCharsets.UTF_8);

        assertTrue(PackageFilesService.mergeFarm2Properties(tempDir.resolve("prev"), tempDir.resolve("new")));

        List<String> merged = Files.readAllLines(target, StandardCharsets.UTF_8);
        // 白名单项被旧值覆盖
        assertTrue(merged.contains("farm2.conf.auth.jwt.model=cookie"));
        // 旧包有而新包没有的白名单项追加到末尾
        assertTrue(merged.contains("farm2.conf.web.domain.able.url=http://old-server/"));
        // 注释与新文件的项原样保留
        assertTrue(merged.contains("# 新版本默认配置（注释必须保留）"));
        assertTrue(merged.contains("farm2.conf.some.new.feature=on"));
        // 非白名单项不被旧值污染
        assertTrue(merged.contains("unrelated.key=new-value"));
        assertFalse(merged.contains("unrelated.key=old-value"));
    }

    // ------------------------------------------------------------------
    // migrateIndexHtmlAttrs
    // ------------------------------------------------------------------

    @Test
    void migrateIndexHtmlAttrsMigratesThreeRuntimeAttrs() throws IOException {
        Path prevRoot = Files.createDirectories(tempDir.resolve(Paths.get("prev", "webs", "ROOT")));
        Files.writeString(prevRoot.resolve("index.html"),
                "<html><body><div id=\"app\" "
                        + "data-config-base-url=\"http://old:8180/farm2/\" "
                        + "data-config-auth-jwt-model=\"cookie\" "
                        + "data-config-xss-filter=\"false\"></div></body></html>",
                StandardCharsets.UTF_8);

        Path newRoot = Files.createDirectories(tempDir.resolve(Paths.get("new", "webs", "ROOT")));
        Path target = newRoot.resolve("index.html");
        Files.writeString(target,
                "<html><body><div id=\"app\" "
                        + "data-config-base-url=\"http://localhost:8180/farm2/\" "
                        + "data-config-auth-jwt-model=\"cookie\" "
                        + "data-config-xss-filter=\"true\"></div></body></html>",
                StandardCharsets.UTF_8);

        assertTrue(PackageFilesService.migrateIndexHtmlAttrs(tempDir.resolve("prev"), tempDir.resolve("new")));

        var app = Jsoup.parse(target.toFile(), "UTF-8").getElementById("app");
        assertEquals("http://old:8180/farm2/", app.attr("data-config-base-url"));
        // 新旧一致时不改（也无妨）
        assertEquals("cookie", app.attr("data-config-auth-jwt-model"));
        // SPL 较 skc 多迁移的 xss-filter
        assertEquals("false", app.attr("data-config-xss-filter"));
    }
}
