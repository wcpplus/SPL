package org.farm2.perf.dto.tdata;

import lombok.Data;

/**
 * F7-S4 试算模拟取数入参（测试抽屉「从数据池取数」）。
 *
 * <p>与生产运行期共用 {@link org.farm2.perf.service.impl.ExtractionValueCollector} 同一份取数口径，
 * 但不落库——只回传折叠结果供试算窗展示，人工确认后才随「存入测试数据」写 DATAJSON。
 *
 * @author farm2-perf
 */
@Data
public class PerfTdataExtractDto {

    /** 7 型数据提取单元 ID（必填） */
    private String unitId;

    /** 被评人登录名（试算花名册 objkey；公司主体取数由注册行 SUBJECTTYPE 决定，与此无关） */
    private String objkey;

    /** 取数区间起（yyyyMMdd，必填；快捷枚举由前端换算，"所有"传宽范围） */
    private String beginDate;

    /** 取数区间止（yyyyMMdd，必填） */
    private String endDate;
}
