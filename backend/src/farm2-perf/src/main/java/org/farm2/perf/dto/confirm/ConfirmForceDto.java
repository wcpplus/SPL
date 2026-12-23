package org.farm2.perf.dto.confirm;

import lombok.Data;

import java.util.List;

/**
 * 管理员强制确认入参（F1b D-73）：单/批统一，逐人独立事务部分失败不连坐。
 *
 * @author farm2-perf
 */
@Data
public class ConfirmForceDto {

    /** 考核表 ID 集合（去重保序由服务层兜底） */
    private List<String> ids;
    /** 可选原因（≤512，写入审计 reason） */
    private String reason;
}
