package org.farm2.perf.dto.api;

import lombok.Data;
import org.farm2.perf.dto.package_dto.PerfPackageImportPreviewDto;

import java.util.ArrayList;
import java.util.List;

/**
 * 方案包开放校验接口响应（data 载荷）。
 * <p>
 * 与网页导入预检共用同一套校验链（版本闸/零 ID 闸/结构自洽/指纹/冲突/悬空探测），
 * 但对外只暴露稳定契约字段，不直接返回内部预览 DTO——内部预检 DTO 演进不影响开放接口契约。
 * 方案包自身的问题进 {@link #errors}（canImport=false），不影响本次调用在传输层成功（code=1）。
 *
 * @author farm2-perf
 */
@Data
public class ApiPerfPackageValidateResponse {

    /** false=存在硬错误（坏包/版本过高/结构不自洽/PROKEY 冲突等），不可导入；修正后重新提交即可 */
    private boolean canImport;
    /** 硬错误中文清单（阻断），AI 可直接按文案在方案包中定位修正 */
    private List<String> errors = new ArrayList<>();
    /** 硬错误机器码清单（与 errors 等长、同序、按下标一一对应；码表见 AI 说明书第 9 节，稳定只增不改） */
    private List<String> errorCodes = new ArrayList<>();
    /** 可恢复警告（不阻断，导入时按既定策略跳过/解绑） */
    private List<String> warnings = new ArrayList<>();

    private Integer formatVersion;
    private String sourceProkey;
    private String sourceName;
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
        /** 包内试算测试数据套数（开放接口约定 AI 不输出该段，通常为 0） */
        private int testDataSets;
    }

    /** 内部预检 DTO → 开放接口响应（同字段映射，零业务逻辑） */
    public static ApiPerfPackageValidateResponse from(PerfPackageImportPreviewDto preview) {
        ApiPerfPackageValidateResponse out = new ApiPerfPackageValidateResponse();
        out.setCanImport(preview.isCanImport());
        out.setErrors(new ArrayList<>(preview.getErrors()));
        out.setErrorCodes(new ArrayList<>(preview.getErrorCodes()));
        out.setWarnings(new ArrayList<>(preview.getWarnings()));
        out.setFormatVersion(preview.getFormatVersion());
        out.setSourceProkey(preview.getSourceProkey());
        out.setSourceName(preview.getSourceName());
        out.setProkeyConflict(preview.isProkeyConflict());
        Summary s = new Summary();
        PerfPackageImportPreviewDto.Summary src = preview.getSummary();
        s.setGroups(src.getGroups());
        s.setRaterGroups(src.getRaterGroups());
        s.setGitems(src.getGitems());
        s.setUnits(src.getUnits());
        s.setRefLines(src.getRefLines());
        s.setRules(src.getRules());
        s.setIndicatorsReused(src.getIndicatorsReused());
        s.setIndicatorsNew(src.getIndicatorsNew());
        s.setSkippedRefs(src.getSkippedRefs());
        s.setSkippedRules(src.getSkippedRules());
        s.setTestDataSets(src.getTestDataSets());
        out.setSummary(s);
        return out;
    }
}
