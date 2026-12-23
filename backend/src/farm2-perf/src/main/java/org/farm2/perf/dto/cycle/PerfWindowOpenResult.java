package org.farm2.perf.dto.cycle;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 开窗执行结果（F2a-2，POST /api/perfcycle/advance 返回）。
 * opened=false 表示幂等重入（窗口已开，本次未重复物化）；各计数仅本次开窗有效。
 *
 * @author farm2-perf
 */
@Data
public class PerfWindowOpenResult {
    private String cycleId;
    /** F2c-2 起为主维度：评价人单元 ID */
    private String unitId;
    private String unitName;
    /** 冗余：单元所属评价组（前端折叠展示用） */
    private String groupId;
    private String groupName;
    /** true=本次认领并物化；false=窗口已开过，幂等返回当前态 */
    private boolean opened;
    /** 参与解析的考核表数 */
    private int sheetCount;
    /** 物化评价任务数（含 FAILSAFE=1 的跳过占位行） */
    private int etaskCount;
    /** 跳过单元数（FAILSAFE=1，建 NONE 占位任务+自动台账） */
    private int skipCount;
    /** 转人工台账数（FAILSAFE=3 或回退直属再败） */
    private int manualCount;
    /** 数据提取单元数（7 型，不建任务，初取在 F6） */
    private int extractCount;
    /** 2 执行中→3 待评价推进的考核表数 */
    private int advancedSheets;
    /** 非阻断提示（停用/离职/回退生效等，前端弹窗告知） */
    private List<String> warnings = new ArrayList<>();
}
