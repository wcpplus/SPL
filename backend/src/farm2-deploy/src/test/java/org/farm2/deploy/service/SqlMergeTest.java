package org.farm2.deploy.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 升级 SQL 合并：语句切分、主 sql 定位、去重拦截、追加写回。
 */
class SqlMergeTest {

    @TempDir
    Path tempDir;

    // ------------------------------------------------------------------
    // extractStatements
    // ------------------------------------------------------------------

    @Test
    void extractStatementsSkipsCommentChunks() {
        String sql = "CREATE TABLE a (id INT);\n-- 这是注释\nINSERT INTO a VALUES (1);\n";
        List<String> statements = PackageFilesService.extractStatements(sql);
        assertEquals(2, statements.size());
        assertEquals("CREATE TABLE a (id INT);", statements.get(0));
        assertEquals("INSERT INTO a VALUES (1);", statements.get(1));
    }

    @Test
    void extractStatementsStripsLeadingCommentLinesButKeepsStatement() {
        // skc 老实现会把"注释行开头、后接真语句"的片段整条丢弃，这里纠正：剥掉头部注释保留语句
        String sql = "-- 给表加字段\nALTER TABLE a ADD COLUMN b INT;";
        List<String> statements = PackageFilesService.extractStatements(sql);
        assertEquals(1, statements.size());
        assertEquals("ALTER TABLE a ADD COLUMN b INT;", statements.get(0));
    }

    @Test
    void extractStatementsHandlesEmptyAndBlank() {
        assertTrue(PackageFilesService.extractStatements("").isEmpty());
        assertTrue(PackageFilesService.extractStatements("\n  \n-- 只有注释\n").isEmpty());
    }

    // ------------------------------------------------------------------
    // findMainSqlFile
    // ------------------------------------------------------------------

    @Test
    void findMainSqlFileSingle() throws IOException {
        Path sqlDir = Files.createDirectories(tempDir.resolve("sql"));
        Path only = Files.writeString(sqlDir.resolve("anything.sql"), "SELECT 1;");
        assertEquals(only, PackageFilesService.findMainSqlFile(tempDir));
    }

    @Test
    void findMainSqlFileMultiplePrefersSplNamed() throws IOException {
        Path sqlDir = Files.createDirectories(tempDir.resolve("sql"));
        Files.writeString(sqlDir.resolve("backup.sql"), "SELECT 1;");
        Path spl = Files.writeString(sqlDir.resolve("spl.sql"), "SELECT 1;");
        assertEquals(spl, PackageFilesService.findMainSqlFile(tempDir));
    }

    @Test
    void findMainSqlFileAmbiguousOrMissing() throws IOException {
        Path sqlDir = Files.createDirectories(tempDir.resolve("sql"));
        assertThrows(IllegalStateException.class, () -> PackageFilesService.findMainSqlFile(tempDir));
        Files.writeString(sqlDir.resolve("a.sql"), "SELECT 1;");
        Files.writeString(sqlDir.resolve("b.sql"), "SELECT 1;");
        assertThrows(IllegalStateException.class, () -> PackageFilesService.findMainSqlFile(tempDir));
    }

    // ------------------------------------------------------------------
    // mergeUpgradeSql
    // ------------------------------------------------------------------

    @Test
    void mergeAppendsNewStatementsWithHeader() throws IOException {
        Path newPackage = buildPackage("CREATE TABLE a (id INT);",
                "INSERT INTO a VALUES (1);\nALTER TABLE a ADD COLUMN b INT;");
        assertTrue(PackageFilesService.mergeUpgradeSql(newPackage, "1.0.0", null));
        String merged = Files.readString(newPackage.resolve("sql").resolve("spl.sql"), StandardCharsets.UTF_8);
        assertTrue(merged.contains("升级SQL v1.0.0"));
        assertTrue(merged.contains("INSERT INTO a VALUES (1);"));
        assertTrue(merged.contains("ALTER TABLE a ADD COLUMN b INT;"));
        // 再跑一次：语句已存在 -> 报错且不重复追加（幂等保护）
        assertFalse(PackageFilesService.mergeUpgradeSql(newPackage, "1.0.0", null));
    }

    @Test
    void mergeRejectsDuplicateWithoutWriting() throws IOException {
        String original = "CREATE TABLE a (id INT);";
        Path newPackage = buildPackage(original, "CREATE TABLE a (id INT);\nINSERT INTO a VALUES (1);");
        assertFalse(PackageFilesService.mergeUpgradeSql(newPackage, "1.0.0", null));
        // 有任何重复即整体不写回
        assertEquals(original, Files.readString(newPackage.resolve("sql").resolve("spl.sql"),
                StandardCharsets.UTF_8).trim());
    }

    @Test
    void mergeSkipsWhenNoMatchedFile() throws IOException {
        Path newPackage = buildPackage("CREATE TABLE a (id INT);", "INSERT INTO a VALUES (1);");
        // 目标版本与升级文件名不符 -> 跳过且视为成功
        assertTrue(PackageFilesService.mergeUpgradeSql(newPackage, "9.9.9", null));
    }

    @Test
    void mergeMultiHopChainInVersionOrder() throws IOException {
        //跨版本打包（原包 v0.0.3 → 新包 v0.0.5）：(0.0.3, 0.0.5] 两跳按版本升序依次合并
        Path newPackage = Files.createDirectories(tempDir.resolve("SPL.v0.0.5.Install"));
        Files.createDirectories(newPackage.resolve("sql"));
        Files.writeString(newPackage.resolve("sql").resolve("spl.sql"),
                "CREATE TABLE a (id INT);", StandardCharsets.UTF_8);
        Path updateDir = Files.createDirectories(newPackage.resolve("docs").resolve("updateSql"));
        //注意写入顺序颠倒：合并顺序由文件名的目标版本决定，与落盘先后无关
        Files.writeString(updateDir.resolve("v0.0.4-v0.0.5.sql"),
                "ALTER TABLE a ADD COLUMN c INT;", StandardCharsets.UTF_8);
        Files.writeString(updateDir.resolve("v0.0.3-v0.0.4.sql"),
                "ALTER TABLE a ADD COLUMN b INT;", StandardCharsets.UTF_8);

        assertTrue(PackageFilesService.mergeUpgradeSql(newPackage, "0.0.5", "0.0.3"));

        String merged = Files.readString(newPackage.resolve("sql").resolve("spl.sql"), StandardCharsets.UTF_8);
        //逐文件块头：每跳一个"升级SQL v目标版本"块（与历史单跳格式一致）
        assertTrue(merged.contains("升级SQL v0.0.4"), merged);
        assertTrue(merged.contains("升级SQL v0.0.5"), merged);
        //块序与块内语句序：v0.0.4 块（含 b 列）在前，v0.0.5 块（含 c 列）在后
        assertTrue(merged.indexOf("升级SQL v0.0.4") < merged.indexOf("ADD COLUMN b"), merged);
        assertTrue(merged.indexOf("ADD COLUMN b") < merged.indexOf("升级SQL v0.0.5"), merged);
        assertTrue(merged.indexOf("升级SQL v0.0.5") < merged.indexOf("ADD COLUMN c"), merged);
    }

    @Test
    void mergeAllowsRepeatedStatementsWithinSameFile() throws IOException {
        //回归：同一增量文件内幂等守护块的样板语句（PREPARE/EXECUTE/DEALLOCATE 三连）合法重复出现，
        //查重只对基线，同文件自重复必须放行（ec54c6c7 曾误纳入批次内查重导致 v0.0.3-v0.0.4.sql 被拦）
        String boilerplate = "PREPARE stmt FROM @sql;\nEXECUTE stmt;\nDEALLOCATE PREPARE stmt;";
        Path newPackage = buildPackage("CREATE TABLE a (id INT);",
                "SET @x := 1;\n" + boilerplate + "\nSET @y := 2;\n" + boilerplate);
        assertTrue(PackageFilesService.mergeUpgradeSql(newPackage, "1.0.0", null));
    }

    @Test
    void mergeAllowsBoilerplateAlreadyPresentInBaseline() throws IOException {
        //回归：v0.1.7 打包时基线已含 v0.0.4 守护块的 PREPARE/EXECUTE/DEALLOCATE，
        //后续增量再次使用同名 stmt 不能被判为重复；且这些语句必须随增量原样追加，不能漏掉。
        String boilerplate = "PREPARE stmt FROM @sql;\nEXECUTE stmt;\nDEALLOCATE PREPARE stmt;";
        Path newPackage = buildPackage("CREATE TABLE a (id INT);\n" + boilerplate,
                boilerplate + "\nALTER TABLE a ADD COLUMN b INT;");

        assertTrue(PackageFilesService.mergeUpgradeSql(newPackage, "1.0.0", null));

        String merged = Files.readString(newPackage.resolve("sql").resolve("spl.sql"), StandardCharsets.UTF_8);
        assertEquals(2, merged.split("PREPARE stmt FROM @sql;", -1).length - 1,
                "增量中的 PREPARE 必须保留并追加");
        assertEquals(2, merged.split("EXECUTE stmt;", -1).length - 1,
                "增量中的 EXECUTE 必须保留并追加");
        assertEquals(2, merged.split("DEALLOCATE PREPARE stmt;", -1).length - 1,
                "增量中的 DEALLOCATE 必须保留并追加");
        assertTrue(merged.contains("ALTER TABLE a ADD COLUMN b INT;"));
    }

    /** 构造新部署包：sql/spl.sql 主文件 + docs/updateSql/v0.21.0-v1.0.0.sql 升级文件。 */
    private Path buildPackage(String mainSql, String upgradeSql) throws IOException {
        Path newPackage = Files.createDirectories(tempDir.resolve("SPL.v1.0.0.Install"));
        Files.createDirectories(newPackage.resolve("sql"));
        Files.writeString(newPackage.resolve("sql").resolve("spl.sql"), mainSql, StandardCharsets.UTF_8);
        Path updateDir = Files.createDirectories(newPackage.resolve("docs").resolve("updateSql"));
        Files.writeString(updateDir.resolve("v0.21.0-v1.0.0.sql"), upgradeSql, StandardCharsets.UTF_8);
        return newPackage;
    }
}
