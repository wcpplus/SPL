package org.farm2.perf.dto.api;

import lombok.Data;

/**
 * F6-2 开放接口推送单行（/api/v1/perf/values/push 的 items 元素）。
 *
 * <p>定位只认 regKey（注册行对外唯一标识，形态 P-i011-value），主体类型/坐标由注册行决定。
 * 值统一字符串承载（数字由服务端按注册快照 parse+setScale，选项原样校验），
 * 与内部 {@link org.farm2.perf.dto.data.PerfPushLine} 同构。
 *
 * @author farm2-perf
 */
@Data
public class ApiPerfPushItem {

    /** 批次内行号，可空；省略时按 items 数组序从 1 编号 */
    private Integer lineNo;
    /** 注册 key（注册行 REGKEY，唯一） */
    private String regKey;
    /** 主体键：loginname/机构 ID；公司级可空（服务端补 NONE） */
    private String subjectKey;
    /** 业务发生日 yyyyMMdd */
    private String occurDate;
    /** 值（数字字符串或选项 value） */
    private String value;
}
