package org.farm2.perf.dto.appeal;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * 申诉办结落账的内部传输件：校准服务装配公共内核后回传给申诉服务。
 *
 * <p>不是对外视图（不出 Controller），只承载申诉工单收口与 FINISH 事件所需的落账结果；
 * 受影响人登录名供事件逐人发射 objectOwner，事件参数仍只带周期/工单号/时间，不带申诉内容。
 *
 * @author farm2-perf
 */
@Data
@Builder
public class PerfAppealFinishResult {

    /** 新结果版本 ID。 */
    private String versionId;

    /** 主 sheet 内连续版本号。 */
    private Integer versionNo;

    /** 办结后全场结果版本。 */
    private int nextResultRev;

    /** 目标人本次是否存在实际人工输入变更（false=零修改维持原值）。 */
    private boolean changed;

    /** 被动受影响人数（不含目标人，只计实际变化人）。 */
    private int impactCount;

    /** 被动受影响人登录名（去重保序，FINISH 事件逐人 objectOwner 用）。 */
    private List<String> impactedObjkeys;
}
