package org.farm2.perf.dto.appeal;

import lombok.Data;

/**
 * 申诉处理候选人视图（端点 8 handler-candidates，点码 130 界面消费）。
 * 仅下发启用且持有 perfAppeal.handle 的账号；TYPE=9 接口账号与停用账号在 SQL 侧剔除。
 *
 * @author farm2-perf
 */
@Data
public class HandlerCandidateView {

    /** 处理人登录名（分派请求 resolverKey 入参） */
    private String userKey;

    /** 处理人姓名 */
    private String name;
}
