package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * P6-4 E4：HR 门户进行中周期列表一行（小驼峰门户契约；由 farm2-perf ActiveCycleRowView 装配）。
 * 刻意不带 CONFJSON 等大字段，只够弹窗展示。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalPerfCycleRowDto {

    /** 周期 ID */
    private String cycleId;
    /** 周期名 */
    private String cycleName;
    /** 所属考核项目名（项目被删为 null，前端显"—"） */
    private String projectName;
    /** 周期态码 2~7（前端按 CSTATE 字典翻译标签/色） */
    private String cstate;
    /** 考核期间起 yyyyMMdd */
    private String beginDate;
    /** 考核期间止 yyyyMMdd */
    private String endDate;
    /** 参与人数（周期有效考核表数） */
    private int memberCount;
    /** P6-9：该周期未完成点评面谈数（含点评人空缺缺口；仅已发布周期可能非 0） */
    private int pendingInterviewCount;
}
