package org.farm2.deploy;

/**
 * 打包参数（全部由命令行交互向导收集，不存在配置文件）。
 */
public class DeployParams {

    /** 原部署包路径（上一版本部署包目录，只读） */
    private String prevPackagePath;
    /** 新版本号（已归一化，不含 v 前缀，如 1.0.0） */
    private String newVersion;
    /** 新部署包目录（默认为原包同级 SPL.v{新版本号}.Install） */
    private String newPackagePath;
    /** 后端源码路径（Maven 根工程，含 farm2-main/pom.xml） */
    private String backendPath;
    /** 前端源码路径（含 package.json） */
    private String frontendPath;
    /** 后端构建是否跳过单元测试 */
    private boolean skipTests = true;

    public String getPrevPackagePath() {
        return prevPackagePath;
    }

    public void setPrevPackagePath(String prevPackagePath) {
        this.prevPackagePath = prevPackagePath;
    }

    public String getNewVersion() {
        return newVersion;
    }

    public void setNewVersion(String newVersion) {
        this.newVersion = newVersion;
    }

    public String getNewPackagePath() {
        return newPackagePath;
    }

    public void setNewPackagePath(String newPackagePath) {
        this.newPackagePath = newPackagePath;
    }

    public String getBackendPath() {
        return backendPath;
    }

    public void setBackendPath(String backendPath) {
        this.backendPath = backendPath;
    }

    public String getFrontendPath() {
        return frontendPath;
    }

    public void setFrontendPath(String frontendPath) {
        this.frontendPath = frontendPath;
    }

    public boolean isSkipTests() {
        return skipTests;
    }

    public void setSkipTests(boolean skipTests) {
        this.skipTests = skipTests;
    }

    /** 版本号归一化：去掉开头的 v/V 前缀。 */
    public static String normalizeVersion(String version) {
        if (version == null) {
            return null;
        }
        String v = version.trim();
        if (v.startsWith("v") || v.startsWith("V")) {
            v = v.substring(1);
        }
        return v;
    }

    /**
     * 版本号比较（X.Y.Z 逐段数值比；段数不同短者补 0；非数字段按 0 兜底）。
     * 返回负数/0/正数（a 小于/等于/大于 b）；任一为 null 时返回 0（无法判定不放大）。
     */
    public static int compareVersion(String a, String b) {
        a = normalizeVersion(a);
        b = normalizeVersion(b);
        if (a == null || b == null) {
            return 0;
        }
        String[] pa = a.split("\\.");
        String[] pb = b.split("\\.");
        int len = Math.max(pa.length, pb.length);
        for (int i = 0; i < len; i++) {
            int va = i < pa.length ? parseSegment(pa[i]) : 0;
            int vb = i < pb.length ? parseSegment(pb[i]) : 0;
            if (va != vb) {
                return Integer.compare(va, vb);
            }
        }
        return 0;
    }

    private static int parseSegment(String segment) {
        try {
            return Integer.parseInt(segment.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public String toSummary() {
        StringBuilder sb = new StringBuilder();
        sb.append("  原部署包路径: ").append(prevPackagePath).append('\n');
        sb.append("  新版本号    : v").append(newVersion).append('\n');
        sb.append("  新部署包目录: ").append(newPackagePath).append('\n');
        sb.append("  后端源码路径: ").append(backendPath).append('\n');
        sb.append("  前端源码路径: ").append(frontendPath).append('\n');
        sb.append("  跳过单元测试: ").append(skipTests ? "是" : "否");
        return sb.toString();
    }
}
