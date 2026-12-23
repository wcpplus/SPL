package org.farm2.perf.utils;

import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * 方案包格式说明书（面向 AI 的 Markdown 生成指南）类路径资源持有者。
 * <p>
 * 资源随 farm2-perf 模块打包，与 {@link PerfPackageFormat} 契约同生共死：
 * 格式改版须同步修订 resources/package-guide 下文档，{@code PerfPackageGuideDocumentTest}
 * 会断言关键段名与报错锚点仍在，防止文档与代码漂移。
 *
 * @author farm2-perf
 */
public final class PerfPackageGuideDocument {

    /** 类路径资源位置 */
    public static final String RESOURCE_PATH = "package-guide/perf-package-v1-guide.md";

    /** 浏览器落盘文件名（ASCII，避免 Content-Disposition 编码差异） */
    public static final String DOWNLOAD_FILENAME = "perf-package-v1-guide.md";

    private PerfPackageGuideDocument() {
    }

    /** 读取说明书字节流（资源缺失属部署事故，转非检查异常中断请求） */
    public static byte[] loadBytes() {
        try (InputStream in = new ClassPathResource(RESOURCE_PATH).getInputStream()) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new RuntimeException("方案包格式说明书资源缺失:" + RESOURCE_PATH, e);
        }
    }

    /** 按 UTF-8 读取说明书文本（测试断言用） */
    public static String loadUtf8() {
        return new String(loadBytes(), StandardCharsets.UTF_8);
    }
}
