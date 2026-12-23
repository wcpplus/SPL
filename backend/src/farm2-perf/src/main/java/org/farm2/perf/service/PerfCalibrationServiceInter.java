package org.farm2.perf.service;

import org.farm2.perf.dto.appeal.PerfAppealFinishResult;
import org.farm2.perf.dto.cycle.PerfBaselineResult;
import org.farm2.perf.dto.cycle.PerfCalibrationCycleView;
import org.farm2.perf.dto.cycle.PerfCalibrationGuardView;
import org.farm2.perf.dto.cycle.PerfCalibrationPreview;
import org.farm2.perf.dto.cycle.PerfCalibrationRequest;
import org.farm2.perf.dto.cycle.PerfCalibrationSheetView;
import org.farm2.perf.dto.cycle.PerfCalibrationVersionDetail;
import org.farm2.perf.dto.cycle.PerfCalibrationVersionEntry;
import org.farm2.perf.dto.publicity.PerfPublicityFilter;

import java.util.List;

/** P5 评价收口、校准与结果版本服务。R1b 先开放护栏与基线入口。 */
public interface PerfCalibrationServiceInter {
    PerfCalibrationGuardView guard(String cycleId);

    PerfBaselineResult enter(String cycleId);

    /** 完成校准并锁直接校准入口 */
    void complete(String cycleId);

    /**
     * 考核结果工作台（R2c 起合并公示名单）：filter 可空；机构子树/等次/姓名筛选仅收窄候选行，
     * 已选集合与期限信息不受筛选影响。
     */
    PerfCalibrationCycleView sheets(String cycleId, PerfPublicityFilter filter);

    PerfCalibrationSheetView sheet(String sheetId);

    PerfCalibrationPreview preview(PerfCalibrationRequest request);

    /**
     * 无权限/状态闸的纯试算（R3c 申诉预览复用）：只保证周期在结果阶段（5/6/7/8），
     * 不校验 calibtime/RESULTREV/编辑权限，不写任何库。调用方自行完成业务硬校后再调。
     *
     * @param strict    true=被改/删既有行必须带匹配 ETIME 且必填不全直接抛错（提交口径）；false=预览口径
     * @param withTrace true=给目标人开算分留痕（得分树下钻），响应不入库
     */
    PerfCalibrationPreview simulateDraft(PerfCalibrationRequest request, boolean strict, boolean withTrace);

    PerfCalibrationPreview submit(PerfCalibrationRequest request);

    /**
     * 申诉办结落账（R3c 端点 18 委托口）：6 态平行写口、SOURCE=2、零修改也出"维持原值"版本、
     * coefWriter 恒 null、内存全场完整性闸（任一联动人被挤出等次即整笔回滚）。
     * 调用方（申诉服务）必须已完成权限/状态硬校并按 周期→sheet→appeal 持锁，同事务加入。
     *
     * @param appealId 关联申诉单 ID（写入版本 APPEALID）
     * @param reason   办结处理意见（版本 REASON 列仅容 512，超长由实现截断，全文由调用方存工单 RESULT）
     */
    PerfAppealFinishResult applyAppealFinish(PerfCalibrationRequest request, String appealId, String reason);

    /** 当前 sheet 的连续版本历史，只读 */
    List<PerfCalibrationVersionEntry> versions(String sheetId);

    /** 单个版本的四份快照与全场影响明细，只读 */
    PerfCalibrationVersionDetail version(String versionId);

    /** 完成校准与发布共用的全场完整性硬闸 */
    void assertResultComplete(String cycleId);
}
