package org.farm2.perf.dto.process;

import lombok.Data;

/**
 * 关键事件登记入参（F4，D-87；只追加，无修改入参）。
 *
 * <p>管理端登记：持 perfKeyevent.add 点码者可写，v1 不校上级链。EVENTKEY 服务端恒置 NONE、
 * CYCLEID 由 sheet 反查，入参不含这两列；EVENTTYPE 必须命中 {@code PerfKeyeventType} 枚举
 * （大写正则+枚举双校验），EVENTDATE 必须落在考核周期区间内。
 *
 * @author farm2-perf
 */
@Data
public class KeyeventSaveDto {

    /** 所属考核表 ID（必填） */
    private String sheetId;

    /** 事件发生日 yyyyMMdd（8 位合法日历日，且 ∈ 周期 BEGINDATE~ENDDATE） */
    private String eventdate;

    /** 极性：1 正向（功）、2 负向（过） */
    private String polarity;

    /** 事件类型码（PerfKeyeventType 五值之一，NONE=普通功过） */
    private String eventtype;

    /** 事件等级 1~9，越大越重；空白由服务层归一为 1 */
    private Integer eventlevel;

    /** 事件内容（trim 后非空且 ≤1024） */
    private String content;
}
