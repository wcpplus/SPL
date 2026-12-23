package org.farm2.perf.dto.package_dto;

/**
 * 考核方案包格式常量（导出 v1；导入端与在线方案市场共用此契约）。
 * <p>
 * v1 定稿为「纯方案模板」：不携带任何客户环境的组织/人员数据——
 * 考核范围 POSTSCOPE、360 组候选范围 SCOPEJSON、等次分段机构、面谈指定人不导出；
 * 评价单元仅支持本人(1)/直属上级(2)/360 评价组(6) 三型，3/4/5/7 型装配期硬阻断。
 * 独立于归档包 {@code PerfArchiveCatalog.FORMAT_VERSION}，两者演进节奏无关。
 *
 * @author farm2-perf
 */
public final class PerfPackageFormat {

    /** 方案包格式版本（破坏性结构变更才 +1） */
    public static final int PACKAGE_FORMAT_VERSION = 1;

    /** 顶层段名（固定键序，canonical 序列化便于 diff 与市场完整性校验） */
    public static final String MANIFEST = "manifest";
    public static final String PROJECT = "project";
    public static final String PTYPE_PATH = "ptypePath";
    public static final String GROUPS = "groups";
    public static final String RATER_GROUPS = "raterGroups";
    public static final String GITEMS = "gitems";
    public static final String UNITS = "units";
    public static final String REF_LINES = "refLines";
    public static final String RULES = "rules";
    public static final String INDICATORS = "indicators";
    /** 可选段：试算测试数据（导出勾选才携带；导入端 null 安全自动跳过） */
    public static final String TEST_DATA = "testData";
    public static final String DIAGNOSTICS = "diagnostics";

    private PerfPackageFormat() {
    }
}
