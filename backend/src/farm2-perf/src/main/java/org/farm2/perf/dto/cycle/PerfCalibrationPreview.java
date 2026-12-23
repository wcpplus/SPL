package org.farm2.perf.dto.cycle;

import lombok.Data;
import org.farm2.perf.domain.PerfRversionItem;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 校准草稿全场试算结果；预览时 versionId 为空且不写库。 */
@Data
public class PerfCalibrationPreview {
    private String cycleId;
    private String sheetId;
    private Integer resultRev;
    private String versionId;
    private String confHash;
    private String extHash;
    private Map<String, Object> input = new LinkedHashMap<>();
    private PerfSheetResultSnapshot targetResult;
    private List<PerfRversionItem> impacts = new ArrayList<>();
    private List<String> deletionWarnings = new ArrayList<>();
    private List<String> validationErrors = new ArrayList<>();
    private List<String> warnings = new ArrayList<>();
    /** 正式提交后返回临时 rowKey → 真实 DYNID */
    private Map<String, String> rowKeyMap = new LinkedHashMap<>();
}
