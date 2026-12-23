package org.farm2.perf.dto.etask;

import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 门户 E1：当前登录人的待评价任务聚合（P6-4 绩效工作台第一刀）。
 *
 * <p>仅 TSTATE=1 待评真人票（RATERKEY=我）；关窗后带重开特许的补评票同为待评态，自然计入。
 * 行为大写列 Map（ETASKID/CYCLENAME/OBJNAME/GROUPTYPE/FILLMODE 等），
 * FILLMODE 由服务层按组型派生，前端据此分流环评窗/共填窗。
 *
 * @author farm2-perf
 */
@Data
public class MyPendingEtaskView {

    /** 待评票数（与 rows.size 一致，独立字段便于契约阅读） */
    private int pendingCount;

    /** 待评明细（已按任务创建时间倒序） */
    private List<Map<String, Object>> rows;
}
