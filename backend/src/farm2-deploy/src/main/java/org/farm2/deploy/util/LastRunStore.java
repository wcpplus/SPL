package org.farm2.deploy.util;

import org.farm2.deploy.DeployParams;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

/**
 * 上次运行参数的记忆存取（工作目录下 .spl-deploy-last.properties）。
 * 仅作为交互向导的提示默认值，用户永远不需要手工编辑该文件；读写失败一律静默降级。
 */
public class LastRunStore {

    private static final Logger log = LoggerFactory.getLogger(LastRunStore.class);

    public static final String FILE_NAME = ".spl-deploy-last.properties";

    public static final String KEY_PREV_PACKAGE = "prevPackage";
    public static final String KEY_NEW_VERSION = "newVersion";
    public static final String KEY_NEW_PACKAGE = "newPackage";
    public static final String KEY_BACKEND_PATH = "backendPath";
    public static final String KEY_FRONTEND_PATH = "frontendPath";
    public static final String KEY_SKIP_TESTS = "skipTests";

    private LastRunStore() {
    }

    /** 读取上次运行参数；文件不存在或读取失败时返回空 Map。 */
    public static Map<String, String> load() {
        Map<String, String> result = new HashMap<>();
        Path file = storeFile();
        if (!Files.exists(file)) {
            return result;
        }
        try (InputStream in = Files.newInputStream(file)) {
            Properties props = new Properties();
            props.load(in);
            for (String name : props.stringPropertyNames()) {
                result.put(name, props.getProperty(name));
            }
            log.debug("已读取上次运行参数: {}", file);
        } catch (Exception e) {
            log.warn("读取上次运行参数失败（忽略，按首次运行处理）: {}", e.getMessage());
        }
        return result;
    }

    /** 打包成功后回写本次参数，供下次运行做默认值。 */
    public static void save(DeployParams params) {
        try {
            Properties props = new Properties();
            props.setProperty(KEY_PREV_PACKAGE, nullToEmpty(params.getPrevPackagePath()));
            props.setProperty(KEY_NEW_VERSION, nullToEmpty(params.getNewVersion()));
            props.setProperty(KEY_NEW_PACKAGE, nullToEmpty(params.getNewPackagePath()));
            props.setProperty(KEY_BACKEND_PATH, nullToEmpty(params.getBackendPath()));
            props.setProperty(KEY_FRONTEND_PATH, nullToEmpty(params.getFrontendPath()));
            props.setProperty(KEY_SKIP_TESTS, String.valueOf(params.isSkipTests()));
            try (OutputStream out = Files.newOutputStream(storeFile())) {
                props.store(out, "farm2-deploy last run params (auto-generated, do not edit)");
            }
            log.debug("已回写本次运行参数: {}", storeFile());
        } catch (Exception e) {
            log.warn("回写运行参数失败（不影响打包结果）: {}", e.getMessage());
        }
    }

    private static Path storeFile() {
        return Paths.get(System.getProperty("user.dir")).resolve(FILE_NAME);
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
