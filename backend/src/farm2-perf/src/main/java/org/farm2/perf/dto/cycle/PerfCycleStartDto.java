package org.farm2.perf.dto.cycle;

import lombok.Data;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 周期启动入参（P4-F1-4）：向导第四步"启动"按钮提交。
 * 名单以服务端实时重算为准，本 DTO 只携带用户在向导中的调整意图。
 *
 * @author farm2-perf
 */
@Data
public class PerfCycleStartDto {

    /** 考核项目 ID */
    private String projectid;
    /** 周期名（向导预填默认名，可改；1~128 字） */
    private String name;
    /** 考核期间起 yyyyMMdd */
    private String begindate;
    /** 考核期间止 yyyyMMdd */
    private String enddate;

    /** 临时加人 loginname（仅过启用账号闸，不要求在任主岗；仅本期有效） */
    private List<String> addedLogins;
    /** 临时剔除 loginname（必须⊆范围解析结果；仅本期有效） */
    private List<String> removedLogins;
    /** 系数覆盖 loginname→COEF（缺省 1.0000，非负，4 位小数） */
    private Map<String, BigDecimal> coefMap;
    /** 个人说明 loginname→NOTE（写入该人 sheet.NOTE，≤512 字） */
    private Map<String, String> noteMap;
}
