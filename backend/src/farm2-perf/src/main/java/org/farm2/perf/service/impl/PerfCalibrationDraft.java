package org.farm2.perf.service.impl;

import lombok.Data;
import org.farm2.perf.domain.PerfDynitem;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSharedScore;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.PerfCalibrationRequest;
import org.farm2.perf.engine.model.Scheme;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 一次校准请求的服务端内存草稿与写回计划。 */
@Data
class PerfCalibrationDraft {
    private PerfSheet sheet;
    private Scheme scheme;
    private PerfCalibrationRequest request;
    private BigDecimal beforeCoef;
    private List<PerfScore> beforeScores = new ArrayList<>();
    private List<PerfScore> afterScores = new ArrayList<>();
    private List<PerfSharedScore> beforeShared = new ArrayList<>();
    private List<PerfSharedScore> afterShared = new ArrayList<>();
    private List<PerfDynitem> beforeDynitems = new ArrayList<>();
    private List<PerfDynitem> afterDynitems = new ArrayList<>();
    private List<String> deletionWarnings = new ArrayList<>();
    /**
     * 完整性错误去重收集：票级与动态行本体两条校验防线可能对同一缺失产出逐字相同的文案，
     * 有序集合保证同文案只留一条、顺序仍按首次出现。
     */
    private final Set<String> completenessErrorSet = new LinkedHashSet<>();
    /** 新增 dynitem 临时 ID → 客户端 rowKey */
    private Map<String, String> rowKeyByTempId = new LinkedHashMap<>();
    private boolean changed;

    PerfCalibrationOverride override() {
        return new PerfCalibrationOverride(sheet.getObjkey(), request.getCoef(), afterScores, afterShared,
                afterDynitems);
    }

    /** 对外仍返回 List（契约与序列化形状不变），内容已按文案去重且保序。 */
    public List<String> getCompletenessErrors() {
        return new ArrayList<>(completenessErrorSet);
    }

    /** 统一收集入口：四条写入路径全部经此去重。 */
    public void addCompletenessErrors(Collection<String> errors) {
        if (errors != null) {
            completenessErrorSet.addAll(errors);
        }
    }
}
