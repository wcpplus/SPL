package org.farm2.perf.constant;

import java.util.Arrays;

/**
 * 数据池来源编码（perf_data_value.SOURCE / perf_data_batch.SOURCE 同源编码）：
 * F6-2 三入口 HTTP/Excel/事件，加池数据查询窗口的手工录入通道（4）。
 *
 * @author farm2-perf
 */
public enum PerfDataSourceEnum {

    /** 外部系统经开放接口推送（WebApiV1PerfController） */
    HTTP("1", "HTTP接口"),
    /** 管理员 Excel 批量导入（PerfDataExcelController） */
    EXCEL("2", "Excel导入"),
    /** 事件总线命中注册身份自动入池（PerfDataInjectHandle，F6-3） */
    EVENT("3", "事件注入"),
    /** 管理员在池数据查询窗口手工录入（测试造数通道，PerfDataManualController） */
    MANUAL("4", "手工录入");

    private final String code;
    private final String label;

    PerfDataSourceEnum(String code, String label) {
        this.code = code;
        this.label = label;
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public static boolean isValidCode(String code) {
        if (code == null) {
            return false;
        }
        return Arrays.stream(values()).anyMatch(e -> e.code.equals(code));
    }

    /** 非法 code 抛 IllegalArgumentException（批次装配白名单校验用） */
    public static PerfDataSourceEnum of(String code) {
        return Arrays.stream(values())
                .filter(e -> e.code.equals(code))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("数据来源非法（仅 1HTTP/2Excel/3事件/4手工）:" + code));
    }
}
