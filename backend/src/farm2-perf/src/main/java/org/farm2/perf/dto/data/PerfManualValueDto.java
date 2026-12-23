package org.farm2.perf.dto.data;

import lombok.Data;

/**
 * 池数据手工录入入参（测试造数通道，池数据查询窗口使用）。
 *
 * <p>定位用注册行 ID（页面下拉值），regKey/主体类型/指标坐标均由服务端按注册行补全，
 * 调用方无法伪造坐标；值统一用字符串承载，数字型由接收中枢按注册快照 parse+setScale，
 * 与 HTTP/Excel/事件三入口走同一套校验。
 *
 * @author farm2-perf
 */
@Data
public class PerfManualValueDto {

    /** 数据注册行 ID（必填，须为启用态） */
    private String registerId;

    /** 主体键：人=loginname、机构=机构 ID；公司型可不传，服务端强制补 NONE */
    private String subjectKey;

    /** 业务发生日 yyyyMMdd（必填，受注册行推送窗口约束） */
    private String occurDate;

    /** 值（数字字符串或选项 value，必填） */
    private String value;
}
