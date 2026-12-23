package org.farm2.perf.service;

import org.farm2.perf.domain.PerfAudit;
import org.farm2.tools.db.DataResult;

import java.util.Map;

/**
 * 统一审计日志（只追加；P1 提前建设的最小服务，P4 运行时复用）
 *
 * @author farm2-perf
 */
public interface PerfAuditServiceInter {

    /**
     * 追加一条审计日志
     *
     * @param objtype 对象类型（TARGET/SCORE/SHEET/GRADE/CYCLE）
     * @param objid   对象ID
     * @param action  动作（EDIT/DISABLE/ENABLE/DELETE/ALIGN_DEL等）
     * @param before  变更前值（变更字段Map，可空）
     * @param after   变更后值（变更字段Map，可空）
     * @param reason  变更原因（可空）
     * @return 日志实体
     */
    public PerfAudit append(String objtype, String objid, String action,
                            Map<String, Object> before, Map<String, Object> after, String reason);

    /** 按对象查审计日志（OPTIME 倒序） */
    public DataResult searchByObj(String objtype, String objid);

    /**
     * 删周期级联清理：删除该周期归属的全部审计行（永久 CYCLEID 直配＋
     * 升级前 CYCLEID 为空记录的对象表/申诉日志反查兜底）。
     * 全系统唯一调用点＝删周期流程，且必须排在对象表删除之前——空 CYCLEID 反查依赖对象行还在；
     * 流程末尾追加的 DELETE 追责行在本次清理之后写入，天然保留。
     *
     * @return 实际删除行数
     */
    public int deleteCycleScopedAudits(String cycleId);
}
