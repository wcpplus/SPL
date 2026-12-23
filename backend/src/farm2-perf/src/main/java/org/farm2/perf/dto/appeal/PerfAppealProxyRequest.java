package org.farm2.perf.dto.appeal;

import lombok.Data;

import java.util.List;

/**
 * 受理台代登记申诉请求（P5-R3a 端点 2，界面 R3b 交付）。
 * SOURCE 恒为 2，CUSERKEY 落真实代录人；不延长受理期，DEADLINE 仍复制周期 APPEALEND。
 *
 * @author farm2-perf
 */
@Data
public class PerfAppealProxyRequest {

    /** 被代登记人的考核表 ID（必填，资格校验与本人提单同尺） */
    private String sheetId;

    /** 申诉理由（必填，4000 字封顶） */
    private String reason;

    /** 证据附件文件 ID 清单（可空） */
    private List<String> evidenceFileIds;

    /** 联系渠道：PHONE/OFFLINE/EMAIL/OTHER（必填，SELF 不允许用于代登记） */
    private String contactway;

    /** 代登记原因（必填，512 字封顶） */
    private String proxyreason;

    /**
     * 线下告知情况（选填，R3b 拍板：代登记时一次填完，不设事后补录口；最多 10 条）。
     * 落 perf_appeal.NOTIFYJSON，未填时代理单在总台列表挂「未记录线下告知」提示。
     */
    private List<NotifyRecord> notifyRecords;
}
