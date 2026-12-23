package org.farm2.deploy.service;

import org.farm2.deploy.DeployParams;
import org.farm2.deploy.util.FileCopyUtils;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 部署包文件操作服务：建新包、版本校验、WEB-INF 回迁、配置恢复、升级 SQL 拷贝与合并。
 * 口径沿用 skc AutoDeploy：原部署包全程只读，所有写操作只针对新部署包目录。
 */
public class PackageFilesService {

    private static final Logger log = LoggerFactory.getLogger(PackageFilesService.class);

    /**
     * 幂等守护块的固定会话控制语句：不承载表结构或业务数据变更，不同增量可反复使用同名 stmt。
     * 即使与主 SQL 文本完全相同，也不能作为“该升级已合并过”的依据。
     */
    private static final Pattern REPEATABLE_SESSION_SQL = Pattern.compile(
            "^(?:PREPARE\\s+\\w+\\s+FROM\\s+(?:@\\w+|'[^']*')"
                    + "|EXECUTE\\s+\\w+(?:\\s+USING\\s+.*)?"
                    + "|DEALLOCATE\\s+PREPARE\\s+\\w+);$",
            Pattern.CASE_INSENSITIVE);

    /** 需要从旧包 farm2.properties 迁回新包的配置项（环境相关，与 skc 口径一致） */
    private static final String[] FARM2_PROPERTIES_KEYS = {
            "farm2.conf.auth.jwt.model",
            "farm2.conf.auth.cookie.secure",
            "farm2.conf.llm.msg.show",
            "farm2.conf.web.domain.able.url"
    };

    /** 需要从旧包 index.html #app 元素迁回新包的运行属性（SPL 较 skc 多 xss-filter 一项） */
    private static final String[] INDEX_HTML_ATTRS = {
            "data-config-base-url",
            "data-config-auth-jwt-model",
            "data-config-xss-filter"
    };

    private PackageFilesService() {
    }

    // ------------------------------------------------------------------
    // 第一步：基于原部署包创建新部署包（webs 目录不拷，由前后端构建产物重新填充）
    // ------------------------------------------------------------------

    /**
     * 把原部署包完整拷贝到新目录（跳过顶层 webs 子树）。
     *
     * @return 新部署包路径
     * @throws IOException 原包不存在/目标已存在/拷贝失败
     */
    public static Path createNewPackage(Path prevPackage, Path newPackage) throws IOException {
        if (!Files.isDirectory(prevPackage)) {
            throw new IOException("原部署包目录不存在: " + prevPackage);
        }
        if (Files.exists(newPackage)) {
            throw new IOException("新部署包目录已存在（向导中应已处理）: " + newPackage);
        }
        log.info("创建新部署包: {} -> {}", prevPackage, newPackage);
        FileCopyUtils.copyTree(prevPackage, newPackage,
                relative -> relative.getNameCount() > 0 && "webs".equals(relative.getName(0).toString()));
        return newPackage;
    }

    // ------------------------------------------------------------------
    // 版本号读取：发布版本号的唯一事实源是 info.properties 的 farm2.conf.server.version
    // （向导直接取用，不让人工输入，杜绝两者不一致）
    // ------------------------------------------------------------------

    /**
     * 读取源码发布版本号（归一化去 v 前缀）。
     *
     * @return 版本号（如 1.0.0）；文件缺失/未配置/格式非法返回 null 并记录原因
     */
    public static String readSourceVersion(Path backendSrc) {
        return readVersionFromInfo(
                backendSrc.resolve(Paths.get("farm2-main", "src", "main", "resources", "info.properties")));
    }

    /** 从 info.properties 读取并校验版本号（farm2.conf.server.version，X.Y.Z；失败返回 null） */
    private static String readVersionFromInfo(Path infoFile) {
        if (!Files.exists(infoFile)) {
            //缺失对兜底调用方是正常分支（如老包无 webs 结构），用户级提示由调用方各自负责
            log.debug("未找到 info.properties: {}", infoFile);
            return null;
        }
        try (InputStream in = Files.newInputStream(infoFile)) {
            Properties props = new Properties();
            props.load(in);
            String version = DeployParams.normalizeVersion(props.getProperty("farm2.conf.server.version"));
            if (version == null || version.isEmpty()) {
                log.error("info.properties 中未配置 farm2.conf.server.version");
                return null;
            }
            if (!version.matches("\\d+\\.\\d+\\.\\d+")) {
                log.error("farm2.conf.server.version 格式非法（应为 X.Y.Z）: {}", version);
                return null;
            }
            return version;
        } catch (IOException e) {
            log.error("读取 info.properties 失败: {}", e.getMessage(), e);
            return null;
        }
    }

    // ------------------------------------------------------------------
    // 第四步：从原部署包回迁 webs/ROOT/WEB-INF
    // 前端 npm dist 不产出该目录，其中的 web.xml 等容器配置必须从旧包携带（skc 同口径）；
    // 后端 webs/farm2/WEB-INF 随 war 爆炸目录自带，无需回迁。
    // ------------------------------------------------------------------

    public static boolean copyWebInf(Path prevPackage, Path newPackage) {
        Path source = prevPackage.resolve(Paths.get("webs", "ROOT", "WEB-INF"));
        Path target = newPackage.resolve(Paths.get("webs", "ROOT", "WEB-INF"));
        if (!Files.isDirectory(source)) {
            log.error("原部署包中未找到 webs/ROOT/WEB-INF 目录: {}", source);
            return false;
        }
        try {
            log.info("回迁 webs/ROOT/WEB-INF: {} -> {}", source, target);
            FileCopyUtils.copyTree(source, target, null);
            return true;
        } catch (IOException e) {
            log.error("回迁 webs/ROOT/WEB-INF 失败: {}", e.getMessage(), e);
            return false;
        }
    }

    // ------------------------------------------------------------------
    // 第六步：从原部署包恢复环境配置（jdbc/log 整体拷贝，farm2.properties 按项合并，index.html 按属性迁移）
    // ------------------------------------------------------------------

    public static boolean restoreConfigs(Path prevPackage, Path newPackage) {
        boolean ok = true;
        ok &= copyConfigFile(prevPackage, newPackage, "jdbc.properties");
        ok &= copyConfigFile(prevPackage, newPackage, "log.properties");
        ok &= mergeFarm2Properties(prevPackage, newPackage);
        ok &= migrateIndexHtmlAttrs(prevPackage, newPackage);
        return ok;
    }

    private static Path classesDir(Path packageRoot) {
        return packageRoot.resolve(Paths.get("webs", "farm2", "WEB-INF", "classes"));
    }

    private static boolean copyConfigFile(Path prevPackage, Path newPackage, String fileName) {
        Path source = classesDir(prevPackage).resolve(fileName);
        Path target = classesDir(newPackage).resolve(fileName);
        if (!Files.exists(source)) {
            log.warn("原部署包未找到 {}（跳过）: {}", fileName, source);
            return true;
        }
        if (!Files.exists(target)) {
            log.warn("新部署包未找到 {}（跳过，后端构建产物可能未落位）: {}", fileName, target);
            return true;
        }
        try {
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
            log.info("已恢复 {}", fileName);
            return true;
        } catch (IOException e) {
            log.error("恢复 {} 失败: {}", fileName, e.getMessage(), e);
            return false;
        }
    }

    /**
     * 按行合并 farm2.properties：仅把白名单配置项的旧值写回新文件（保留新文件注释与顺序），
     * 新文件缺失的项追加到末尾。比 java.util.Properties.store 全量重写更安全。
     */
    static boolean mergeFarm2Properties(Path prevPackage, Path newPackage) {
        Path source = classesDir(prevPackage).resolve("farm2.properties");
        Path target = classesDir(newPackage).resolve("farm2.properties");
        if (!Files.exists(source) || !Files.exists(target)) {
            log.warn("farm2.properties 任一缺失，跳过按项合并");
            return true;
        }
        try {
            Properties oldProps = new Properties();
            try (InputStream in = Files.newInputStream(source)) {
                oldProps.load(in);
            }
            List<String> lines = Files.readAllLines(target, StandardCharsets.UTF_8);
            Set<String> remaining = new HashSet<>();
            for (String key : FARM2_PROPERTIES_KEYS) {
                if (oldProps.containsKey(key)) {
                    remaining.add(key);
                }
            }
            List<String> merged = new ArrayList<>(lines.size() + remaining.size());
            for (String line : lines) {
                String replaced = line;
                for (String key : FARM2_PROPERTIES_KEYS) {
                    if (remaining.contains(key) && line.startsWith(key + "=")) {
                        replaced = key + "=" + oldProps.getProperty(key);
                        remaining.remove(key);
                        log.info("合并配置项 {} = {}", key, oldProps.getProperty(key));
                        break;
                    }
                }
                merged.add(replaced);
            }
            for (String key : remaining) {
                merged.add(key + "=" + oldProps.getProperty(key));
                log.info("追加配置项 {} = {}", key, oldProps.getProperty(key));
            }
            Files.write(target, merged, StandardCharsets.UTF_8);
            return true;
        } catch (IOException e) {
            log.error("合并 farm2.properties 失败: {}", e.getMessage(), e);
            return false;
        }
    }

    /** 迁移 index.html #app 元素上的运行属性（Jsoup 解析，旧值非空才覆盖）。 */
    static boolean migrateIndexHtmlAttrs(Path prevPackage, Path newPackage) {
        Path source = prevPackage.resolve(Paths.get("webs", "ROOT", "index.html"));
        Path target = newPackage.resolve(Paths.get("webs", "ROOT", "index.html"));
        if (!Files.exists(source) || !Files.exists(target)) {
            log.warn("index.html 任一缺失，跳过属性迁移");
            return true;
        }
        try {
            Document oldDoc = Jsoup.parse(source.toFile(), "UTF-8");
            Document newDoc = Jsoup.parse(target.toFile(), "UTF-8");
            Element oldApp = oldDoc.getElementById("app");
            Element newApp = newDoc.getElementById("app");
            if (oldApp == null || newApp == null) {
                log.warn("index.html 中未找到 id=app 元素，跳过属性迁移");
                return true;
            }
            boolean updated = false;
            for (String attr : INDEX_HTML_ATTRS) {
                String oldValue = oldApp.attr(attr);
                if (oldValue != null && !oldValue.isEmpty() && !oldValue.equals(newApp.attr(attr))) {
                    log.info("迁移属性 {}: {} -> {}", attr, newApp.attr(attr), oldValue);
                    newApp.attr(attr, oldValue);
                    updated = true;
                }
            }
            if (updated) {
                Files.writeString(target, newDoc.outerHtml(), StandardCharsets.UTF_8);
            }
            return true;
        } catch (IOException e) {
            log.error("迁移 index.html 属性失败: {}", e.getMessage(), e);
            return false;
        }
    }

    // ------------------------------------------------------------------
    // 第七步：拷贝升级 SQL（拍板口径：跨版本链 (原包版本, 新版本] 全量打入，按版本升序）
    // ------------------------------------------------------------------

    /**
     * 从后端源码 farm2-main/src/main/resources/versions/ 拷贝升级 SQL 到新部署包
     * docs/updateSql/（目标文件已存在则报错，防止重复执行）。
     * 口径：原包版本可识别时打入 (原包版本, 新版本] 全链增量（跨多版本打包一个包装齐）；
     * 不可识别时降级=仅新版本本跳（旧一包一跳口径）。
     *
     * @return 拷贝的文件数；0=本版本无数据库变更；&lt;0=出错
     */
    public static int copyUpgradeSql(Path backendSrc, Path newPackage, String newVersion, String prevVersion) {
        Path versionsDir = backendSrc.resolve(Paths.get("farm2-main", "src", "main", "resources", "versions"));
        if (!Files.isDirectory(versionsDir)) {
            log.warn("未找到升级 SQL 目录（按无数据库变更处理）: {}", versionsDir);
            return 0;
        }
        List<Path> toPack = findIncrementsToPack(backendSrc, prevVersion, newVersion);
        Path targetDir = newPackage.resolve(Paths.get("docs", "updateSql"));
        int copied = 0;
        try {
            for (Path sqlFile : toPack) {
                String fileName = sqlFile.getFileName().toString();
                Path target = targetDir.resolve(fileName);
                if (Files.exists(target)) {
                    log.error("目标升级 SQL 已存在，不能覆盖（防止重复执行）: {}", target);
                    return -1;
                }
                Files.createDirectories(targetDir);
                Files.copy(sqlFile, target, StandardCopyOption.COPY_ATTRIBUTES);
                log.info("拷贝升级 SQL: {}", fileName);
                copied++;
            }
        } catch (IOException e) {
            log.error("拷贝升级 SQL 失败: {}", e.getMessage(), e);
            return -1;
        }
        if (copied == 0) {
            log.info("versions/ 下无待打入的升级 SQL（按无数据库变更处理）");
        } else if (prevVersion != null) {
            log.info("升级链口径：原包 v{} → 新包 v{}，共 {} 份增量打入 docs/updateSql/ 并将按序合并",
                    prevVersion, newVersion, copied);
        }
        return copied;
    }

    /**
     * 判断升级 SQL 文件名是否匹配目标版本。
     * 命名规范（skc 口径）：v旧版本-v新版本.sql，取后一个版本号与目标比较。
     */
    public static boolean isMatchingUpgradeSqlFile(String fileName, String targetVersion) {
        if (fileName == null || !fileName.endsWith(".sql")) {
            return false;
        }
        String nameWithoutExt = fileName.substring(0, fileName.length() - ".sql".length());
        String[] parts = nameWithoutExt.split("-");
        if (parts.length != 2 || targetVersion == null) {
            return false;
        }
        return DeployParams.normalizeVersion(parts[1]).equals(DeployParams.normalizeVersion(targetVersion));
    }

    // ------------------------------------------------------------------
    // 原包版本解析与升级链区间（跨版本打包：(原包版本, 新版本] 全链打入/合并）
    // ------------------------------------------------------------------

    /**
     * 解析部署包版本：首选包内 webs/farm2/WEB-INF/classes/info.properties
     * （farm2.conf.server.version，与源码树同一唯一事实源）；
     * 兜底=sql/ 主 sql 文件名中的 vX.Y.Z（老包 webs 结构缺失时用，如 spl_v0.3.0.sql → 0.3.0）。
     * 两路均无法识别返回 null——调用方按"无法判定"处理，不阻断打包。
     */
    public static String readPackageVersion(Path pack) {
        String version = readVersionFromInfo(
                pack.resolve(Paths.get("webs", "farm2", "WEB-INF", "classes", "info.properties")));
        if (version != null) {
            return version;
        }
        final Path mainSql;
        try {
            mainSql = findMainSqlFile(pack);
        } catch (IllegalStateException e) {
            return null;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("v(\\d+\\.\\d+\\.\\d+)")
                .matcher(mainSql.getFileName().toString());
        return m.find() ? m.group(1) : null;
    }

    /**
     * 待打入升级链（拍板口径）：versions/ 下目标版本落在 (prevVersion, newVersion] 的增量文件，
     * 按目标版本升序返回（=打入 updateSql 与合并进主 sql 的执行顺序）。
     * prevVersion 为 null（原包版本无法识别）时降级=仅目标版本=newVersion 的本跳文件。
     */
    public static List<Path> findIncrementsToPack(Path backendSrc, String prevVersion, String newVersion) {
        if (newVersion == null) {
            return List.of();
        }
        Path versionsDir = backendSrc.resolve(Paths.get("farm2-main", "src", "main", "resources", "versions"));
        if (!Files.isDirectory(versionsDir)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(versionsDir)) {
            return files.filter(Files::isRegularFile)
                    .filter(f -> isIncrementInRange(f.getFileName().toString(), prevVersion, newVersion))
                    .sorted((x, y) -> DeployParams.compareVersion(
                            upgradeTargetVersion(x.getFileName().toString()),
                            upgradeTargetVersion(y.getFileName().toString())))
                    .toList();
        } catch (IOException e) {
            log.error("扫描升级 SQL 目录失败（按无待打入增量处理）: {}", e.getMessage(), e);
            return List.of();
        }
    }

    /** 增量是否落在升级链区间：prevVersion 非空=(prev, new] 开闭区间；为空=仅本跳（target=new） */
    private static boolean isIncrementInRange(String fileName, String prevVersion, String newVersion) {
        if (prevVersion == null) {
            return isMatchingUpgradeSqlFile(fileName, newVersion);
        }
        String target = upgradeTargetVersion(fileName);
        return target != null
                && DeployParams.compareVersion(target, prevVersion) > 0
                && DeployParams.compareVersion(target, newVersion) <= 0;
    }

    /** 解析升级 SQL 文件名的目标版本（v旧-v新.sql 的后一段，归一化；不合法返回 null） */
    private static String upgradeTargetVersion(String fileName) {
        if (fileName == null || !fileName.endsWith(".sql")) {
            return null;
        }
        String[] parts = fileName.substring(0, fileName.length() - ".sql".length()).split("-");
        return parts.length == 2 ? DeployParams.normalizeVersion(parts[1]) : null;
    }

    // ------------------------------------------------------------------
    // 第八步：把升级 SQL 逐条合并进新部署包主 sql 文件（重复语句报错，防重复执行）
    // ------------------------------------------------------------------

    /**
     * 合并 docs/updateSql/ 下升级链区间 (prevVersion, newVersion] 的升级 SQL 到主 sql 文件末尾
     * （按目标版本升序逐份追加；prevVersion=null 降级=仅新版本本跳）。
     * 任一业务语句在主 sql 中已存在则整体报错不写回（防重复执行）；
     * PREPARE/EXECUTE/DEALLOCATE PREPARE 等可合法重复的会话控制语句不参与判重，但仍会原样追加。
     */
    public static boolean mergeUpgradeSql(Path newPackage, String newVersion, String prevVersion) {
        Path updateSqlDir = newPackage.resolve(Paths.get("docs", "updateSql"));
        if (!Files.isDirectory(updateSqlDir)) {
            log.warn("未找到 docs/updateSql 目录，跳过合并");
            return true;
        }
        Path mainSql;
        try {
            mainSql = findMainSqlFile(newPackage);
        } catch (IllegalStateException e) {
            log.error(e.getMessage());
            return false;
        }
        try {
            String existingContent = Files.readString(mainSql, StandardCharsets.UTF_8);
            Set<String> existingStatements = new HashSet<>(extractStatements(existingContent));
            log.info("主 sql 文件 {} 现有 {} 条语句", mainSql.getFileName(), existingStatements.size());

            List<Path> matchedFiles;
            try (Stream<Path> files = Files.list(updateSqlDir)) {
                matchedFiles = files.filter(Files::isRegularFile)
                        .filter(f -> isIncrementInRange(f.getFileName().toString(), prevVersion, newVersion))
                        .sorted((x, y) -> DeployParams.compareVersion(
                                upgradeTargetVersion(x.getFileName().toString()),
                                upgradeTargetVersion(y.getFileName().toString())))
                        .toList();
            }
            if (matchedFiles.isEmpty()) {
                log.warn("docs/updateSql 下无待合并的升级 SQL，跳过合并");
                return true;
            }

            //先全量查重（只对基线；任何业务语句重复整体不写回），再逐文件追加。
            //查重不能纳入本批次已收集语句：同一增量文件内幂等守护块的样板语句
            //（如 PREPARE/EXECUTE/DEALLOCATE 三连）会合法重复出现，按文本精确比对属误伤；
            //这些样板语句即使已存在于基线，也只是历史守护块留下的同名会话命令，同样放行。
            Map<Path, List<String>> perFileNew = new LinkedHashMap<>();
            List<String> duplicates = new ArrayList<>();
            for (Path sqlFile : matchedFiles) {
                List<String> fileStatements = new ArrayList<>();
                for (String statement : extractStatements(Files.readString(sqlFile, StandardCharsets.UTF_8))) {
                    if (existingStatements.contains(statement) && !isRepeatableSessionSql(statement)) {
                        duplicates.add(sqlFile.getFileName() + ": " + abbreviate(statement));
                    } else {
                        //注意：会话控制语句即使与基线重复，也必须保留并追加，不能丢弃
                        fileStatements.add(statement);
                    }
                }
                perFileNew.put(sqlFile, fileStatements);
            }
            if (!duplicates.isEmpty()) {
                log.error("发现 {} 条语句已在主 sql 中存在，合并终止（防重复执行）:", duplicates.size());
                duplicates.forEach(d -> log.error("  重复: {}", d));
                return false;
            }
            int totalNew = perFileNew.values().stream().mapToInt(List::size).sum();
            if (totalNew == 0) {
                log.info("升级 SQL 中没有需要追加的新语句");
                return true;
            }
            //逐文件写块头（与历史单跳合并格式一致：每跳一个"升级SQL v目标版本"块，版本记录与内容同块可见）
            String mergeTime = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
            StringBuilder appended = new StringBuilder(existingContent);
            for (Map.Entry<Path, List<String>> entry : perFileNew.entrySet()) {
                if (entry.getValue().isEmpty()) {
                    continue;
                }
                appended.append("\n\n-- ================================================================\n");
                appended.append("-- 升级SQL v")
                        .append(upgradeTargetVersion(entry.getKey().getFileName().toString()))
                        .append("（farm2-deploy 自动合并于 ").append(mergeTime).append("）\n");
                appended.append("-- ================================================================\n\n");
                for (String statement : entry.getValue()) {
                    appended.append(statement).append("\n");
                }
            }
            Files.writeString(mainSql, appended.toString(), StandardCharsets.UTF_8);
            log.info("已向 {} 追加 {} 条语句（{} 份增量）", mainSql.getFileName(), totalNew, perFileNew.size());
            return true;
        } catch (IOException e) {
            log.error("合并升级 SQL 失败: {}", e.getMessage(), e);
            return false;
        }
    }

    /**
     * 定位新部署包的主 sql 文件：sql/ 目录下唯一 .sql 即为主文件；
     * 多个时优先文件名含 spl 的（SPL 口径），无法确定则报错列出候选。
     */
    static Path findMainSqlFile(Path newPackage) {
        Path sqlDir = newPackage.resolve("sql");
        if (!Files.isDirectory(sqlDir)) {
            throw new IllegalStateException("新部署包中未找到 sql 目录: " + sqlDir);
        }
        List<Path> sqlFiles;
        try (Stream<Path> files = Files.list(sqlDir)) {
            sqlFiles = files.filter(Files::isRegularFile)
                    .filter(f -> f.getFileName().toString().endsWith(".sql"))
                    .toList();
        } catch (IOException e) {
            throw new IllegalStateException("读取 sql 目录失败: " + e.getMessage(), e);
        }
        if (sqlFiles.isEmpty()) {
            throw new IllegalStateException("sql 目录下没有任何 .sql 文件: " + sqlDir);
        }
        if (sqlFiles.size() == 1) {
            return sqlFiles.get(0);
        }
        List<Path> splNamed = sqlFiles.stream()
                .filter(f -> f.getFileName().toString().toLowerCase().contains("spl"))
                .toList();
        if (splNamed.size() == 1) {
            return splNamed.get(0);
        }
        throw new IllegalStateException("sql 目录下有多个 .sql 文件且无法确定主文件，请人工处理: " + sqlFiles);
    }

    /**
     * 按分号切分 SQL 语句；剔除纯注释/空白片段，剥掉语句头部的注释行。
     * 注意：不支持 DELIMITER/存储过程等分号内嵌语法（skc 同口径），增量文件请保持纯 DDL/DML。
     */
    static List<String> extractStatements(String content) {
        List<String> statements = new ArrayList<>();
        for (String chunk : content.split(";")) {
            StringBuilder body = new StringBuilder();
            for (String line : chunk.split("\n")) {
                String trimmed = line.trim();
                if (body.length() == 0 && (trimmed.isEmpty()
                        || trimmed.startsWith("--") || trimmed.startsWith("/*") || trimmed.startsWith("*"))) {
                    continue;
                }
                body.append(line).append("\n");
            }
            String statement = body.toString().trim();
            if (!statement.isEmpty()) {
                statements.add(statement + ";");
            }
        }
        return statements;
    }

    /** 是否为可跨升级文件重复出现、不参与基线判重的会话控制语句。 */
    private static boolean isRepeatableSessionSql(String statement) {
        return REPEATABLE_SESSION_SQL.matcher(statement).matches();
    }

    private static String abbreviate(String statement) {
        String oneLine = statement.replaceAll("\\s+", " ").trim();
        return oneLine.length() > 120 ? oneLine.substring(0, 120) + "..." : oneLine;
    }
}
