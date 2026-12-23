package org.farm2.perf.dto.process;

import lombok.Data;

import java.math.BigDecimal;

/**
 * check-in（过程沟通）登记/修改入参（F4，D-86/D-90）。
 *
 * <p>纯员工本人自助：服务层硬校 sheet.OBJKEY=登录人；TARGETID 服务端恒置 NONE（v1 只做总体进展），
 * CYCLEID 由 sheet 反查，故入参 deliberately 不含 targetId/cycleId——客户端传了也无处可传。
 * 校验全部在服务层（仓内 DTO 不挂 Bean Validation 的统一纪律）。
 *
 * @author farm2-perf
 */
@Data
public class CheckinSaveDto {

    /** 所属考核表 ID（必填，必须是本人的表） */
    private String sheetId;

    /** 沟通业务日期 yyyyMMdd；空白=服务端取登记当天，传值须为合法日历日且 ∈ 周期区间 */
    private String checkdate;

    /** 进度百分比 0~100；null=显式清空（服务层走专用 SET NULL 语句，通用 update 会跳过 null 列） */
    private BigDecimal progress;

    /** 1 有风险、0 无；空白由服务层归一为 0 */
    private String riskflag;

    /** 沟通内容（trim 后非空且 ≤1024） */
    private String content;
}
