package org.farm2.perf.dto.package_dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 方案导入预检结果（POST /api/perfproject/import/preview）。
 * <p>
 * 只读解析上传包、不写库：硬错误非空时 canImport=false，前端不允许进入确认；
 * warnings 为可恢复项（树路径缺失、悬空引用、事件未登记等），用户确认后照常导入。
 *
 * @author farm2-perf
 */
@Data
public class PerfPackageImportPreviewDto {

    /** false=存在硬错误（坏包/版本过高/结构不自洽/PROKEY 冲突），不可导入 */
    private boolean canImport;
    /** 硬错误清单（阻断，中文文案，与 errorCodes 按下标一一对应） */
    private List<String> errors = new ArrayList<>();
    /** 硬错误机器码清单（与 errors 等长同序，码表见 org.farm2.perf.utils.PerfPackageErrorCode） */
    private List<String> errorCodes = new ArrayList<>();
    /** 可恢复警告（不阻断，导入时按既定策略跳过/解绑） */
    private List<String> warnings = new ArrayList<>();

    private Integer formatVersion;
    private String sourceProkey;
    private String sourceName;
    /** 建议新项目名（源名-导入），用户可改 */
    private String defaultName;
    /** 建议新项目标识（源 PROKEY），冲突时必须改 */
    private String defaultProkey;
    /** PROKEY 与目标库冲突标志（errors 同时给出中文说明） */
    private boolean prokeyConflict;

    private Summary summary = new Summary();

    @Data
    public static class Summary {
        private int groups;
        private int raterGroups;
        private int gitems;
        private int units;
        private int refLines;
        private int rules;
        /** 指标：目标库已存在将复用的数量 */
        private int indicatorsReused;
        /** 指标：目标库不存在将新建的数量 */
        private int indicatorsNew;
        /** 预检阶段预计跳过的悬空引用行/规则数 */
        private int skippedRefs;
        private int skippedRules;
        /** 包内试算测试数据套数（随包导入，导入后统一未启用） */
        private int testDataSets;
    }
}
