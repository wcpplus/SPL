package org.farm2.perf.dto.publicity;

import lombok.Data;

import java.util.List;

/**
 * 公示名单全量保存请求体（PUT /api/perfpublic/admin/{cycleId}）。
 * 只接受考核表 ID 集合：OBJKEY/OBJNAME/ORGID/ORGNAME 一律服务端从考核表快照解析，
 * 前端无法夹带他人或伪造机构。空表=清空全部名单（合法，按移除逐行审计）；
 * 字段缺失（null）=请求形状错误，服务端拒绝。
 *
 * @author farm2-perf
 */
@Data
public class PerfPublicSaveRequest {
    /** 全量勾选的考核表 ID（去重保序由服务端处理） */
    private List<String> sheetIds;
}
