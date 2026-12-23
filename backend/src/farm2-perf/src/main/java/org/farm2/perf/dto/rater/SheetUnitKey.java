package org.farm2.perf.dto.rater;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 考核表×评分单元成对键（F2b-2 对账专用）：台账与任务的业务身份都是
 * (SHEETID, UNITID) 成对语义，禁止拆成两个独立 IN 形成笛卡尔积误命中。
 *
 * @author farm2-perf
 */
@Data
@NoArgsConstructor
public class SheetUnitKey {

    /** 考核表 ID */
    private String sheetId;

    /** 评分单元 ID */
    private String unitId;

    public SheetUnitKey(String sheetId, String unitId) {
        this.sheetId = sheetId;
        this.unitId = unitId;
    }

    public static SheetUnitKey of(String sheetId, String unitId) {
        return new SheetUnitKey(sheetId, unitId);
    }

    /** 内存索引键（考核表|单元），与台账防重键同形态 */
    public String key() {
        return sheetId + "|" + unitId;
    }
}
