package org.farm2.perf.dto.data;

import lombok.Data;

/**
 * F6-2 推送单行输入（四通道统一形态，含手工录入）。
 *
 * <p>定位只认 {@link #regKey}（注册行对外唯一标识，形态 P-i011-value），
 * 主体类型/坐标均由注册行决定，调用方无需也无法传坐标三元组。
 * {@link #value} 统一用字符串承载：数字型由接收服务按注册快照 parse BigDecimal+setScale，
 * 选项型原样入 OPTVAL——与事件入口 A11「TEXT 传输、服务端 parse」口径一致，全量程不丢精度。
 *
 * @author farm2-perf
 */
@Data
public class PerfPushLine {

    /** 批次内行号，可空；省略时由接收服务按 items 数组序从 1 编号（uk 幂等键段） */
    private Integer lineNo;
    /** 注册 key（注册行 REGKEY，唯一），HTTP/Excel 统一单字段定位 */
    private String regKey;
    /** 主体键：loginname/机构 ID；公司级固定 NONE（可空，服务端补） */
    private String subjectKey;
    /** 业务发生日 yyyyMMdd */
    private String occurDate;
    /** 值（数字字符串或选项 value） */
    private String value;
}
